(() => {
    "use strict";

    const readyAttribute = "data-rufox-dark-reader-ready";
    const timeoutMs = 1800;
    let timer;
    let rootWatcher;
    let headWatcher;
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
        headWatcher?.disconnect();
        headWatcher = null;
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
                root.classList.contains("dark-mode") ||
                root.classList.contains("night-mode") ||
                root.dataset.colorMode === "dark" ||
                root.dataset.colorScheme === "dark" ||
                root.dataset.bsTheme === "dark" ||
                (root.dataset.theme && root.dataset.theme.toLowerCase().includes("dark"))
            ) {
                return true;
            }
        }
        const meta = document.querySelector('meta[name="color-scheme"]');
        if (meta) {
            const content = (meta.content || "").trim().toLowerCase();
            const tokens = content ? content.split(/\s+/) : [];
            if (
                content === "dark" ||
                content === "only dark" ||
                (matchMedia("(prefers-color-scheme: dark)").matches && tokens.includes("dark"))
            ) {
                return true;
            }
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

    let observedRoot = null;
    let observedHead = null;
    function attachWatchers() {
        if (!headWatcher) {
            return;
        }
        if (document.documentElement && observedRoot !== document.documentElement) {
            observedRoot = document.documentElement;
            headWatcher.observe(observedRoot, {
                childList: true,
                attributes: true,
                attributeFilter: ["dark", "class", "data-theme", "data-color-mode", "data-color-scheme", "data-bs-theme"],
            });
        }
        if (document.head && observedHead !== document.head) {
            observedHead = document.head;
            headWatcher.observe(observedHead, {childList: true});
        }
    }

    headWatcher = new MutationObserver(() => {
        attachWatchers();
        if (hasKnownNativeDark()) {
            finish();
        }
    });
    if (!document.documentElement) {
        headWatcher.observe(document, {childList: true});
    }
    attachWatchers();
})();
