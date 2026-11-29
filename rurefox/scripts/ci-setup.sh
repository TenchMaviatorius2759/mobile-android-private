#!/usr/bin/env bash
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
#
# Подготовить раннер GitHub Actions: освободить диск и выключить телеметрию mach.

set -euo pipefail

df -h /
sudo rm -rf /usr/share/dotnet /usr/local/lib/android /opt/ghc /usr/local/.ghcup \
  /opt/hostedtoolcache/CodeQL /usr/local/share/boost /usr/share/swift || true
sudo docker image prune --all --force >/dev/null 2>&1 || true
df -h /

mkdir -p "$HOME/.mozbuild"
cat > "$HOME/.mozbuild/machrc" <<'MACHRC'
[build]
telemetry = false

[mach_telemetry]
is_set_up = true
MACHRC
