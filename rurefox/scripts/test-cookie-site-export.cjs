/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */
"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const script = fs.readFileSync(path.resolve(
  __dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/cookies/background.js"
), "utf8");

function cookie(domain, value, extra = {}) {
  return { domain, name: "fixture", value, path: "/", storeId: "firefox-default", ...extra };
}

function bridge(getAll) {
  let receive;
  const replies = [];
  const port = {
    onMessage: { addListener: listener => { receive = listener; } },
    onDisconnect: { addListener: () => {} },
    postMessage: reply => replies.push(reply),
  };
  vm.runInNewContext(script, {
    URL,
    browser: { cookies: { getAll }, runtime: { connectNative: () => port } },
  });
  return async (domain) => {
    receive({ id: 1, cmd: "listUnpartitionedSite", domain });
    await new Promise(setImmediate);
    assert.equal(replies.length, 1);
    return JSON.parse(JSON.stringify(replies.pop()));
  };
}

test("site export uses exact regular-store query, with no origin-attribute wildcard", async () => {
  const request = bridge(details => {
    assert.deepEqual({ ...details }, {
      domain: "example.com",
      storeId: "firefox-default",
      firstPartyDomain: "",
    });
    return [cookie(".example.com", "base"), cookie("a.example.com", "child")];
  });
  const reply = await request("EXAMPLE.COM.");
  assert.equal(reply.ok, true);
  assert.deepEqual(reply.cookies.map(c => c.value), ["base", "child"]);
});

test("site export rejects other sites, stores, and partitions defensively", async () => {
  const request = bridge(() => [
    cookie("example.com", "include"),
    cookie("badexample.com", "suffix"),
    cookie("example.com.evil", "prefix"),
    cookie("com", "broader-domain"),
    cookie("example.com", "private", { storeId: "firefox-private" }),
    cookie("example.com", "container", { storeId: "firefox-container-2" }),
    cookie("example.com", "unknown-store", { storeId: "" }),
    cookie("example.com", "partitioned", { partitionKey: { topLevelSite: "https://example.com" } }),
    cookie("example.com", "first-party-isolation", { firstPartyDomain: "example.com" }),
  ]);
  assert.deepEqual((await request("example.com")).cookies.map(c => c.value), ["include"]);
});

test("invalid or empty site never executes a cookie query", async () => {
  let queries = 0;
  const request = bridge(() => { queries++; return []; });
  for (const invalid of ["", "https://example.com", "example.com/path", "example..com", "user@example.com"]) {
    assert.equal((await request(invalid)).ok, false);
  }
  assert.equal(queries, 0);
});

test("an IPv6 site normalizes brackets and never widens scope", async () => {
  const request = bridge(details => {
    assert.equal(details.domain, "[::1]");
    return [cookie("::1", "include"), cookie("[::2]", "exclude")];
  });
  assert.deepEqual((await request("[0:0:0:0:0:0:0:1]")).cookies.map(c => c.value), ["include"]);
});
