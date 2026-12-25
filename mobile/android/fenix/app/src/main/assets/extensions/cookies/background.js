"use strict";

const APP = "rufox";
const DEFAULT_STORE = "firefox-default";
const CONTAINER_STORE_PREFIX = "geckoview-context-";
const CONTAINER_ID_RE = /^rufox-[a-z0-9-]{1,40}$/;
const CONTAINER_STORE_RE = /^geckoview-context-rufox-[a-z0-9-]{1,40}$/;
const MAX_REMOVE = 500;
const MAX_SET = 500;
const MAX_CONTAINERS = 30;
const MAX_COOKIE_BYTES = 8192;
const SAME_SITE = new Set(["no_restriction", "lax", "strict", "unspecified"]);
const DOMAIN = /^\.?[a-z0-9.-]+$/i;
const TOP_LEVEL_SITE = /^https?:\/\/[a-z0-9.-]+(:\d{1,5})?$/i;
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
  const cookies = await browser.cookies.getAll({ storeId: DEFAULT_STORE, partitionKey: {} });
  return cookies.map(toCookieJson);
}

async function listAllCookies(contextIds) {
  const all = await listCookies();
  if (!Array.isArray(contextIds)) {
    return all;
  }
  const seen = new Set();
  for (const rawId of contextIds.slice(0, MAX_CONTAINERS)) {
    if (!isString(rawId, 64) || !CONTAINER_ID_RE.test(rawId) || seen.has(rawId)) {
      continue;
    }
    seen.add(rawId);
    const storeId = CONTAINER_STORE_PREFIX + rawId;
    try {
      const containerCookies = await browser.cookies.getAll({ storeId, partitionKey: {} });
      for (const c of containerCookies) {
        all.push(toCookieJson(c));
      }
    } catch {
      continue;
    }
  }
  return all;
}

function toCookieJson(c) {
  return {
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
  };
}

function siteHost(domain) {
  if (!isString(domain, 253)) {
    return null;
  }
  const host = domain.toLowerCase().replace(/^\./, "").replace(/\.$/, "");
  if (host.startsWith(".") || host.endsWith(".") || host.includes("..")) {
    return null;
  }
  if (DOMAIN.test(host)) {
    return host;
  }
  if (!/^(?:\[[a-f0-9:.]+\]|[a-f0-9:.]+)$/.test(host) || !host.includes(":")) {
    return null;
  }
  try {
    return new URL(`http://${host.startsWith("[") ? host : `[${host}]`}`).hostname;
  } catch {
    return null;
  }
}

async function listUnpartitionedSite(domain) {
  const host = siteHost(domain);
  if (!host) {
    throw new Error("Invalid cookie site");
  }
  const cookies = await browser.cookies.getAll({
    domain: host,
    storeId: DEFAULT_STORE,
    firstPartyDomain: "",
  });
  return cookies.filter(cookie => {
    const cookieHost = siteHost(cookie.domain);
    return cookie.storeId === DEFAULT_STORE &&
      !cookie.firstPartyDomain &&
      !cookie.partitionKey &&
      (cookieHost === host || (cookieHost && cookieHost.endsWith(`.${host}`)));
  }).map(toCookieJson);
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

async function setCookie(c, now) {
  if (
    !c ||
    !isString(c.name, 4096) ||
    !isString(c.value, MAX_COOKIE_BYTES) ||
    c.name.length + c.value.length > MAX_COOKIE_BYTES ||
    !isString(c.domain, 253) ||
    !DOMAIN.test(c.domain) ||
    !isString(c.path, 4096) ||
    !c.path.startsWith("/")
  ) {
    return false;
  }
  const expires = typeof c.expirationDate === "number" && isFinite(c.expirationDate) ? c.expirationDate : 0;
  if (!c.session && expires > 0 && expires <= now) {
    return false;
  }
  const host = c.domain.replace(/^\./, "");
  const details = {
    url: `${c.secure ? "https" : "http"}://${host}${c.path}`,
    name: c.name,
    value: c.value,
    path: c.path,
    secure: c.secure === true,
    httpOnly: c.httpOnly === true,
  };
  if (isString(c.storeId, 64) && CONTAINER_STORE_RE.test(c.storeId)) {
    details.storeId = c.storeId;
  }
  if (!c.hostOnly) {
    details.domain = c.domain;
  }
  if (SAME_SITE.has(c.sameSite)) {
    details.sameSite = c.sameSite;
  }
  if (!c.session && expires > 0) {
    details.expirationDate = expires;
  }
  if (isString(c.firstPartyDomain, 253) && c.firstPartyDomain) {
    details.firstPartyDomain = c.firstPartyDomain;
  }
  if (isString(c.partitionTopLevelSite, 300) && TOP_LEVEL_SITE.test(c.partitionTopLevelSite)) {
    details.partitionKey = { topLevelSite: c.partitionTopLevelSite };
  }
  try {
    return (await browser.cookies.set(details)) !== null;
  } catch (e) {
    return false;
  }
}

async function onMessage(message) {
  if (!message || typeof message.id !== "number") {
    return;
  }
  try {
    if (message.cmd === "list") {
      reply(message.id, { ok: true, cookies: await listCookies() });
    } else if (message.cmd === "listAll") {
      reply(message.id, { ok: true, cookies: await listAllCookies(message.contextIds) });
    } else if (message.cmd === "listUnpartitionedSite") {
      reply(message.id, { ok: true, cookies: await listUnpartitionedSite(message.domain) });
    } else if (message.cmd === "remove" && Array.isArray(message.cookies)) {
      let removed = 0;
      for (const c of message.cookies.slice(0, MAX_REMOVE)) {
        if (await removeCookie(c)) {
          removed++;
        }
      }
      reply(message.id, { ok: true, removed });
    } else if (message.cmd === "set" && Array.isArray(message.cookies)) {
      const now = Date.now() / 1000;
      let written = 0;
      for (const c of message.cookies.slice(0, MAX_SET)) {
        if (await setCookie(c, now)) {
          written++;
        }
      }
      reply(message.id, { ok: true, written });
    } else {
      reply(message.id, { ok: false, error: "unknown command" });
    }
  } catch (e) {
    reply(message.id, { ok: false, error: String(e) });
  }
}

connect();
