/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

const {strict: assert} = require("node:assert");
const {readFileSync} = require("node:fs");
const path = require("node:path");
const {test} = require("node:test");
const {runInNewContext} = require("node:vm");

const bundle = path.resolve(__dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/darkreader");
const background = readFileSync(path.join(bundle, "background/index.js"), "utf8");
const cover = readFileSync(path.join(bundle, "inject/rufox-prepaint.js"), "utf8");
const inject = readFileSync(path.join(bundle, "inject/index.js"), "utf8");
const bridge = background.slice(
    background.indexOf("    let rufoxPrepaintRegistration"),
    background.indexOf("    // Rufox: the app answers"),
);

function registrations(register) {
    const calls = [];
    const scope = {
        browser: {contentScripts: {
            async register(options) {
                calls.push(options);
                if (register) await register(options);
                return {async unregister() { calls.push("unregister"); }};
            }
        }},
        logWarn: () => calls.push("warn"),
        TabManager: {sendMessage: async () => {}},
    };
    const api = runInNewContext(
        'let rufoxExcludedHosts = null;\n' + bridge + '\n' +
        '({updateRufoxExceptions, done: () => rufoxPrepaintQueue})',
        scope,
    );
    return {...api, calls};
}

test("prepaint only starts with the native setting and a fresh exclusion set", async () => {
    const h = registrations();
    h.updateRufoxExceptions(null);
    h.updateRufoxExceptions(new Set(["example.com"]));
    await h.done();
    assert.equal(h.calls.length, 0);

    h.updateRufoxExceptions(new Set(["example.com"]), true);
    await h.done();
    const [options] = h.calls;
    assert.equal(options.allFrames, false);
    assert.equal(options.runAt, "document_start");
    assert.equal(options.cssOrigin, "user");
    assert.deepEqual(Array.from(options.matches), ["http://*/*", "https://*/*"]);
    assert.deepEqual(Array.from(options.excludeMatches), ["*://*.example.com/*", "*://*.example.com./*"]);

    h.updateRufoxExceptions(new Set(["example.com"]), true);
    await h.done();
    assert.equal(h.calls.length, 1, "sending the same snapshot must not churn the registration");
    h.updateRufoxExceptions(null);
    await h.done();
    assert.equal(h.calls.at(-1), "unregister");
});

test("a superseded pending registration is removed before the latest one is installed", async () => {
    let finish;
    const h = registrations(() => h.calls.length === 1 ? new Promise((resolve) => { finish = resolve; }) : null);
    h.updateRufoxExceptions(new Set(), true);
    await Promise.resolve();
    await Promise.resolve();
    h.updateRufoxExceptions(new Set(["excluded.test"]), true);
    finish();
    await h.done();
    assert.equal(h.calls[1], "unregister");
    assert.deepEqual(Array.from(h.calls[2].excludeMatches), ["*://*.excluded.test/*", "*://*.excluded.test./*"]);
});

function page({ready = false, contentType = "text/html"} = {}) {
    const attributes = new Set();
    const timers = new Map();
    const listeners = new Map();
    const scope = {
        rufoxThemeReady: ready,
        document: {
            contentType,
            documentElement: {
                setAttribute: (name) => attributes.add(name),
                removeAttribute: (name) => attributes.delete(name),
            },
            readyState: "loading",
        },
        setTimeout: (callback, ms) => {
            assert.equal(ms, 1200);
            timers.set(1, callback);
            return 1;
        },
        clearTimeout: (id) => timers.delete(id),
        addEventListener: (name, callback) => listeners.set(name, callback),
        removeEventListener: (name) => listeners.delete(name),
    };
    runInNewContext(cover, scope);
    const finish = inject.match(/    function finishRufoxPrepaint\(\) \{[\s\S]*?\n    }/)[0];
    const themingFinished = runInNewContext(finish + "\nfinishRufoxPrepaint", scope);
    return {attributes, timers, listeners, themingFinished};
}

test("a document is covered at the start and uncovered as soon as the renderer is ready", () => {
    const h = page();
    assert.ok(h.attributes.has("data-rufox-dark-reader-prepaint"));
    h.themingFinished();
    assert.equal(h.attributes.size, 0);
    assert.equal(h.timers.size, 0);
    assert.equal(h.listeners.size, 0);
});

test("a stalled or replaced document cannot stay covered", () => {
    const stalled = page();
    stalled.timers.get(1)();
    assert.equal(stalled.attributes.size, 0);
    const navigated = page();
    navigated.listeners.get("pagehide")();
    assert.equal(navigated.attributes.size, 0);
    assert.equal(navigated.timers.size, 0);
});

test("a fast response or a non-HTML document is never covered", () => {
    for (const h of [page({ready: true}), page({contentType: "application/pdf"})]) {
        assert.equal(h.attributes.size, 0);
        assert.equal(h.timers.size, 0);
    }
});
