(function () {
    "use strict";

    if (
        location.host === "teams.live.com" ||
        location.host === "teams.microsoft.com"
    ) {
        (() => {
            const descriptor = Object.getOwnPropertyDescriptor(
                CSSStyleSheet.prototype,
                "cssRules"
            );
            Object.defineProperty(CSSStyleSheet.prototype, "cssRules", {
                ...descriptor,
                get: function () {
                    var _a, _b;
                    if (
                        (_b =
                            (_a = this.ownerNode) === null || _a === void 0
                                ? void 0
                                : _a.classList) === null || _b === void 0
                            ? void 0
                            : _b.contains("darkreader")
                    ) {
                        return [];
                    }
                    return descriptor.get.call(this);
                }
            });
        })();
    }
})();
