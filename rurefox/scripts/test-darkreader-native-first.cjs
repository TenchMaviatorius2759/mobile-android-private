/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

const {strict: assert} = require("node:assert");
const {readFileSync} = require("node:fs");
const {resolve} = require("node:path");
const {test} = require("node:test");
const {runInNewContext} = require("node:vm");

const path = resolve(__dirname, "../../mobile/android/fenix/app/src/main/assets/extensions/darkreader/inject/index.js");
const source = readFileSync(path, "utf8");
const gate = source.match(/    const NATIVE_THEME_CHECK_TIMEOUT_MS = [\s\S]+?(?=    function applyAfterNativeThemeCheck)/)[0];

function setup({dark = false, systemDark = true, ready = false, links = []} = {}) {
    const calls = [];
    const timers = new Map();
    class HTMLHtmlElement {}
    const document = Object.assign(new EventTarget(), {
        readyState: ready ? "interactive" : "loading",
        documentElement: new HTMLHtmlElement(),
        querySelectorAll: () => links,
    });
    let count = 0;
    const api = runInNewContext(gate + "\n({beforeGeneratedTheme, stopNativeThemeCheck})", {
        document,
        HTMLHtmlElement,
        isSystemDarkModeEnabled: () => systemDark,
        runCheck: (callback) => {
            calls.push("inspect");
            callback(dark);
        },
        matchMedia: (media) => ({matches: media !== "print"}),
        setTimeout: (callback, delay) => {
            assert.equal(delay, 400);
            timers.set(++count, callback);
            return count;
        },
        clearTimeout: (id) => timers.delete(id),
    });
    return {
        start: (hints) => api.beforeGeneratedTheme(hints, () => calls.push("reader"), () => calls.push("native")),
        stop: api.stopNativeThemeCheck,
        ready: () => document.dispatchEvent(new Event("DOMContentLoaded")),
        expire: () => Array.from(timers.values()).forEach((fn) => fn()),
        calls,
    };
}

function sheet(media = "") {
    return Object.assign(new EventTarget(), {
        href: "https://example.org/theme.css",
        relList: {contains: () => false},
        media,
    });
}

test("a native dark page is inspected before any generated styles", () => {
    const h = setup({dark: true});
    h.start();
    assert.deepEqual(h.calls, []);
    h.ready();
    h.expire();
    assert.deepEqual(h.calls, ["inspect", "native"]);
});

test("a light page uses the fallback without waiting for the window load event", () => {
    const h = setup({ready: true});
    h.start();
    assert.deepEqual(h.calls, ["inspect", "reader"]);
});

test("slow active CSS may provide the native theme; print CSS does not block it", () => {
    const main = sheet();
    const h = setup({dark: true, links: [sheet("print"), main]});
    h.start();
    h.ready();
    assert.deepEqual(h.calls, []);
    main.dispatchEvent(new Event("load"));
    h.expire();
    assert.deepEqual(h.calls, ["inspect", "native"]);
});

test("a failed stylesheet releases the check", () => {
    const main = sheet();
    const h = setup({ready: true, links: [main]});
    h.start();
    main.dispatchEvent(new Event("error"));
    assert.deepEqual(h.calls, ["inspect", "reader"]);
});

test("a stalled page cannot postpone the fallback indefinitely or run it twice", () => {
    const main = sheet();
    const h = setup({links: [main]});
    h.start();
    h.ready();
    h.expire();
    main.dispatchEvent(new Event("load"));
    assert.deepEqual(h.calls, ["inspect", "reader"]);
});

test("disabling the feature cancels its pending callbacks", () => {
    const main = sheet();
    const h = setup({links: [main]});
    h.start();
    h.ready();
    h.stop();
    main.dispatchEvent(new Event("load"));
    h.expire();
    assert.deepEqual(h.calls, []);
});

test("known site hints take precedence when applicable", () => {
    const native = setup();
    native.start([{systemTheme: true}]);
    assert.deepEqual(native.calls, []);
    native.ready();
    assert.deepEqual(native.calls, ["native"]);
    const light = setup();
    light.start([{noDarkTheme: true}]);
    assert.deepEqual(light.calls, ["reader"]);
    const prefersLight = setup({systemDark: false, ready: true});
    prefersLight.start([{systemTheme: true}]);
    assert.deepEqual(prefersLight.calls, ["inspect", "reader"]);
});
