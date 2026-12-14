/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

(() => {
    "use strict";

    const coverAttribute = "data-rufox-dark-reader-prepaint";
    const timeoutMs = 1200;
    let timer;
    let rootWatcher;
    function finish() {
        clearTimeout(timer);
        removeEventListener("pagehide", finish);
        rootWatcher?.disconnect();
        document.documentElement?.removeAttribute(coverAttribute);
        globalThis.rufoxPrepaint = null;
    }

    if (
        globalThis.rufoxThemeReady ||
        document.readyState === "complete" ||
        document.contentType !== "text/html"
    ) {
        finish();
        return;
    }
    function coverRoot() {
        const root = document.documentElement;
        if (root) {
            rootWatcher?.disconnect();
            root.setAttribute(coverAttribute, "");
        }
    }

    globalThis.rufoxPrepaint = {finish};
    addEventListener("pagehide", finish, {once: true});
    timer = setTimeout(finish, timeoutMs);
    if (document.documentElement) {
        coverRoot();
    } else {
        rootWatcher = new MutationObserver(coverRoot);
        rootWatcher.observe(document, {childList: true});
    }
})();
