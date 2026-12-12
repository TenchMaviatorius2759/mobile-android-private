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

const manifest = JSON.parse(readFileSync(path.resolve(
  __dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/darkreader/manifest.json",
), "utf-8"));

test("the built-in extension can reach GeckoView's background native message delegate", () => {
  assert.ok(manifest.permissions.includes("nativeMessaging"));
  assert.ok(manifest.permissions.includes("geckoViewAddons"));
  assert.equal(manifest.permissions.includes("nativeMessagingFromContent"), false);
});

function startRufoxBridge() {
  const timers = [];
  let port;
  let refreshes = 0;
  const remembered = {disabledFor: ["stale.example"], enabledFor: ["example.com"]};
  const pageSettings = {
    enabledByDefault: true,
    enableForPDF: true,
    customThemes: [],
    presets: [],
    theme: { engine: "dynamic" },
    detectDarkTheme: false,
    ...remembered,
  };
  const ctx = {
    URL,
    setTimeout: (callback, ms) => timers.push({callback, ms}),
    _a: {isExtensionSwitchedOn: () => true, getTabInfo: () => ({})},
    Extension: {},
    UserStorage: {settings: pageSettings},
    MessageTypeBGtoCS: {CLEAN_UP: "clean", ADD_DYNAMIC_THEME: "paint"},
    ThemeEngine: {dynamicTheme: "dynamic"},
    ConfigManager: {},
    TabManager: {sendMessage: async () => { refreshes++; }},
    getDynamicThemeFixesFor: () => [],
    isURLInList: matches,
    isInListOptimized: matches,
    isPDF: (url) => url.endsWith(".pdf"),
    isLocalFile: () => false,
    logInfo: () => {},
    logWarn: () => {},
    chrome: {runtime: {connectNative(name) {
      assert.equal(name, "rufox");
      port = {
        onMessage: {addListener: (listener) => { port.receive = listener; }},
        onDisconnect: {addListener: (listener) => { port.disconnect = listener; }},
        postMessage(message) {
          assert.equal(message.type, "getSiteExceptions");
          assert.equal(typeof port.receive, "function", "listener registered before snapshot request");
        },
      };
      return port;
    }}},
  };
  const getTabMessageStart = background.indexOf("    Extension.getTabMessage = (");
  const bridgeEnd = background.indexOf("    // Rufox: settings are loaded", getTabMessageStart);
  const urlEnabledStart = background.indexOf("    function isURLEnabled(");
  const urlEnabledEnd = background.indexOf("    function isLocalFile(", urlEnabledStart);
  vm.runInNewContext(`
    ${background.slice(urlEnabledStart, urlEnabledEnd)}
    ${background.slice(getTabMessageStart, bridgeEnd)}
    connectRufoxBridge();
  `, ctx);
  return {
    apply(hosts) { port.receive({disabledFor: hosts}); },
    loseConnection() { port.disconnect(); },
    reconnect() { timers.find(({ms}) => ms === 3000).callback(); },
    refreshes() { return refreshes; },
    nextMessage(url) { return ctx.Extension.getTabMessage(url, url, true, false).type; },
    frameMessage(url, frameUrl) { return ctx.Extension.getTabMessage(url, frameUrl, false, false).type; },
  };
}

test("Dark Reader must wait for current exclusions instead of relying on its old settings", () => {
  const bridge = startRufoxBridge();
  const url = "https://stale.example/page";
  assert.equal(bridge.nextMessage(url), "clean");
  bridge.apply({invalid: "payload"});
  assert.equal(bridge.nextMessage(url), "clean");
  bridge.apply([]);
  assert.equal(bridge.nextMessage(url), "paint");
  assert.equal(bridge.refreshes(), 1);
});

test("adding and removing an exception updates open pages, including subdomains and frames", () => {
  const bridge = startRufoxBridge();
  const url = "https://example.com/page";
  const pdf = "https://example.com/file.pdf";
  bridge.apply([]);
  assert.equal(bridge.nextMessage(url), "paint");
  bridge.apply(["example.com", "xn--e1afmkfd.xn--p1ai"]);
  assert.equal(bridge.nextMessage(url), "clean");
  assert.equal(bridge.nextMessage(pdf), "clean");
  assert.equal(bridge.nextMessage("https://deep.sub.example.com./page"), "clean");
  assert.equal(bridge.nextMessage("https://пример.рф/page"), "clean");
  assert.equal(bridge.frameMessage(url, "https://third-party.net/frame"), "clean");
  assert.equal(bridge.nextMessage("https://notexample.com/page"), "paint");
  bridge.apply([]);
  assert.equal(bridge.nextMessage(url), "paint");
  assert.equal(bridge.refreshes(), 3);
});

test("if the native port disconnects, recoloring waits for a new snapshot", () => {
  const bridge = startRufoxBridge();
  const url = "https://example.com/page";
  bridge.apply([]);
  assert.equal(bridge.nextMessage(url), "paint");
  bridge.loseConnection();
  assert.equal(bridge.nextMessage(url), "clean");
  bridge.apply([]);
  assert.equal(bridge.nextMessage(url), "clean");
  bridge.reconnect();
  bridge.apply(["example.com"]);
  assert.equal(bridge.nextMessage(url), "clean");
  assert.equal(bridge.nextMessage("https://other.example/page"), "paint");
});
