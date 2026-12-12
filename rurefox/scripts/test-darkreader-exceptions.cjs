/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const assert = require("node:assert/strict");
const vm = require("node:vm");

const background = readFileSync(path.resolve(
  __dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/darkreader/background/index.js",
), "utf-8");
const first = background.indexOf("    function isURLInList(");
const last = background.indexOf("    const wikiPDFPathRegexp", first);
const matches = vm.runInNewContext(`${background.slice(first, last)}\nisURLInList`, {
  URL,
  cachedFactory: (factory) => factory,
});

test("Dark Reader skips the exact domain and nested subdomains with or without a terminal dot", () => {
  const hosts = ["example.com", "*.example.com"];
  for (const host of ["example.com", "example.com.", "www.example.com", "deep.sub.example.com."]) {
    assert.equal(matches(`https://${host}/page`, hosts), true, host);
  }
  assert.equal(matches("https://example.com.other.net/", hosts), false);
  assert.equal(matches("https://notexample.com/", hosts), false);
});
