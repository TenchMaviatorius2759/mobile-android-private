/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

"use strict";

// Talks only to the Rufox app over native messaging: no content scripts, no
// network. The app asks for the cookie list or for single cookies to be removed;
// whole sites and "remove all" go through GeckoView's StorageController instead.

const APP = "rufox";
const MAX_REMOVE = 500;
let port = null;
let retryMs = 1000;

function connect() {
  port = browser.runtime.connectNative(APP);
  port.onMessage.addListener(message => {
    retryMs = 1000;
    onMessage(message);
  });
  port.onDisconnect.addListener(() => {
    port = null;
    setTimeout(connect, retryMs);
    retryMs = Math.min(retryMs * 2, 60000);
  });
}

function reply(id, payload) {
  if (port) {
    port.postMessage(Object.assign({ id }, payload));
  }
}

async function listCookies() {
  // partitionKey: {} also returns cookies that Total Cookie Protection keeps
  // in per-site jars.
  const cookies = await browser.cookies.getAll({ partitionKey: {} });
  return cookies.map(c => ({
    name: c.name,
    value: c.value,
    domain: c.domain,
    path: c.path,
    secure: c.secure,
    httpOnly: c.httpOnly,
    sameSite: c.sameSite,
    session: c.session,
    expirationDate: c.expirationDate || 0,
    storeId: c.storeId,
    firstPartyDomain: c.firstPartyDomain || "",
    partitionTopLevelSite: (c.partitionKey && c.partitionKey.topLevelSite) || "",
  }));
}

function isString(value, max) {
  return typeof value === "string" && value.length <= max;
}

async function removeCookie(c) {
  if (
    !c ||
    !isString(c.name, 4096) ||
    !isString(c.domain, 253) ||
    !isString(c.path, 4096) ||
    !c.path.startsWith("/") ||
    !/^\.?[a-z0-9.-]+$/i.test(c.domain)
  ) {
    return false;
  }
  const host = c.domain.replace(/^\./, "");
  const details = {
    name: c.name,
    url: `${c.secure ? "https" : "http"}://${host}${c.path}`,
  };
  if (isString(c.storeId, 64) && c.storeId) {
    details.storeId = c.storeId;
  }
  if (isString(c.firstPartyDomain, 253) && c.firstPartyDomain) {
    details.firstPartyDomain = c.firstPartyDomain;
  }
  if (isString(c.partitionTopLevelSite, 300) && c.partitionTopLevelSite) {
    details.partitionKey = { topLevelSite: c.partitionTopLevelSite };
  }
  const removed = await browser.cookies.remove(details);
  return removed !== null;
}

async function onMessage(message) {
  if (!message || typeof message.id !== "number") {
    return;
  }
  try {
    if (message.cmd === "list") {
      reply(message.id, { ok: true, cookies: await listCookies() });
    } else if (message.cmd === "remove" && Array.isArray(message.cookies)) {
      let removed = 0;
      for (const c of message.cookies.slice(0, MAX_REMOVE)) {
        if (await removeCookie(c)) {
          removed++;
        }
      }
      reply(message.id, { ok: true, removed });
    } else {
      reply(message.id, { ok: false, error: "unknown command" });
    }
  } catch (e) {
    reply(message.id, { ok: false, error: String(e) });
  }
}

connect();
