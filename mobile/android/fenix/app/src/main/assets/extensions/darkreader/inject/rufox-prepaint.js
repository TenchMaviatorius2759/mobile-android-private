(() => {
    "use strict";

    const readyAttribute = "data-rufox-dark-reader-ready";
    const timeoutMs = 850;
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
        const root = document.documentElement;
        if (root) {
            if (
                root.hasAttribute("dark") ||
                root.classList.contains("dark") ||
                root.classList.contains("dark-theme") ||
                root.classList.contains("theme-dark") ||
                root.dataset.colorMode === "dark" ||
                root.dataset.bsTheme === "dark" ||
                (root.dataset.theme && root.dataset.theme.toLowerCase().includes("dark"))
            ) {
                return true;
            }
        }
        const meta = document.querySelector('meta[name="color-scheme"]');
        if (meta && /\bdark\b/i.test(meta.content || "")) {
            return true;
        }
        return false;
    }

    if (
        globalThis.rufoxThemeReady ||
        document.documentElement?.hasAttribute(readyAttribute) ||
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
