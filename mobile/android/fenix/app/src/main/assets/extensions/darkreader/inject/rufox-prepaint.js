(() => {
    "use strict";

    const readyAttribute = "data-rufox-dark-reader-ready";
    const timeoutMs = 1200;
    let timer;
    let rootWatcher;
    let finished = false;

    function markReady() {
        const root = document.documentElement;
        if (root) {
            rootWatcher?.disconnect();
            rootWatcher = null;
            root.setAttribute(readyAttribute, "");
        } else if (!rootWatcher) {
            rootWatcher = new MutationObserver(() => {
                if (document.documentElement) {
                    markReady();
                }
            });
            rootWatcher.observe(document, {childList: true});
        }
    }

    function finish() {
        if (finished) {
            return;
        }
        finished = true;
        clearTimeout(timer);
        removeEventListener("pagehide", finish);
        markReady();
        globalThis.rufoxPrepaint = null;
    }

    function hasKnownNativeDark() {
        try {
            if (sessionStorage.getItem("__darkreader__wasEnabledForHost") === "false") {
                return true;
            }
        } catch {}
        const meta = document.querySelector('meta[name="color-scheme"]');
        if (meta && /\bdark\b/i.test(meta.content || "")) {
            return true;
        }
        return false;
    }

    if (
        globalThis.rufoxThemeReady ||
        document.readyState === "complete" ||
        document.contentType !== "text/html" ||
        hasKnownNativeDark()
    ) {
        finish();
        return;
    }

    globalThis.rufoxPrepaint = {finish};
    addEventListener("pagehide", finish, {once: true});
    timer = setTimeout(finish, timeoutMs);
})();
