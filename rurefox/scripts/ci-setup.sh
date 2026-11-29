#!/usr/bin/env bash
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
#
# Подготовить раннер GitHub Actions: освободить диск, добавить swap,
# ограничить память Gradle и выключить телеметрию mach.

set -euo pipefail

df -h /
sudo rm -rf /usr/share/dotnet /usr/local/lib/android /opt/ghc /usr/local/.ghcup \
  /opt/hostedtoolcache/CodeQL /usr/local/share/boost /usr/share/swift || true
sudo docker image prune --all --force >/dev/null 2>&1 || true
df -h /

# У бесплатного раннера ~7,7 ГБ памяти, а gradle.properties в дереве просит -Xmx7g.
sudo swapoff -a || true
sudo rm -f /mnt/swapfile /swapfile
sudo fallocate -l 12G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile >/dev/null
sudo swapon /swapfile
free -h

mkdir -p "$HOME/.gradle"
cat > "$HOME/.gradle/gradle.properties" <<'GRADLE'
org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1536m -XX:+UseParallelGC -XX:ReservedCodeCacheSize=256m
org.gradle.workers.max=2
kotlin.daemon.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=1g
GRADLE

mkdir -p "$HOME/.mozbuild"
cat > "$HOME/.mozbuild/machrc" <<'MACHRC'
[build]
telemetry = false

[mach_telemetry]
is_set_up = true
MACHRC
