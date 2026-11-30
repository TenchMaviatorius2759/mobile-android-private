#!/usr/bin/env bash
# Rebuild the bundled Dark Reader from source with the Rufox patch.
# Usage: rurefox/darkreader/build.sh [tag]   (default: the version below)
set -euo pipefail

TAG="${1:-v4.9.135}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
DEST="$ROOT/mobile/android/fenix/app/src/main/assets/extensions/darkreader"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

git clone --depth 1 --branch "$TAG" https://github.com/darkreader/darkreader "$WORK/src"
cd "$WORK/src"
git apply "$ROOT/rurefox/darkreader/rufox.patch"
PUPPETEER_SKIP_DOWNLOAD=1 npm ci --ignore-scripts --no-audit --no-fund
npm run build:firefox

OUT="$WORK/src/build/release/firefox"
rm -rf "$DEST"
mkdir -p "$DEST/_locales"
cp -r "$OUT/background" "$OUT/inject" "$OUT/config" "$OUT/icons" "$OUT/manifest.json" "$DEST/"
cp -r "$OUT/_locales/en" "$OUT/_locales/ru" "$DEST/_locales/"
cp "$WORK/src/LICENSE" "$DEST/LICENSE"

python3 - "$DEST/manifest.json" <<'PY'
import json, sys
path = sys.argv[1]
m = json.load(open(path))
m.pop("commands", None)
m.pop("optional_permissions", None)
m["browser_action"].pop("default_popup", None)  # the popup UI is not shipped
m["browser_specific_settings"] = {"gecko": {"id": "darkreader@rufox", "strict_min_version": "128.0"}}
m["permissions"] = [p for p in m["permissions"] if p not in ("contextMenus", "theme")] + ["nativeMessaging"]
m["name"] = "Dark Reader (Rufox)"
json.dump(m, open(path, "w"), indent=4, ensure_ascii=False)
PY
echo "Dark Reader $TAG -> $DEST"
