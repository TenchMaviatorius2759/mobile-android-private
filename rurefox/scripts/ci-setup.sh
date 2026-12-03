#!/usr/bin/env bash
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
#
# Подготовить раннер GitHub Actions: освободить диск, вынести тяжёлое на второй
# диск /mnt, добавить swap, ограничить память Gradle и выключить телеметрию mach.
# Пути пишутся в $GITHUB_ENV, следующие шаги их видят.

set -euo pipefail

sudo swapoff -a || true
sudo rm -f /mnt/swapfile /swapfile
sudo rm -rf /usr/share/dotnet /usr/local/lib/android /opt/ghc /usr/local/.ghcup \
  /opt/hostedtoolcache /usr/local/share/boost /usr/share/swift \
  /usr/local/lib/node_modules /usr/local/share/powershell /usr/local/share/chromium \
  /usr/local/julia* /usr/share/miniconda /usr/lib/google-cloud-sdk /opt/az /opt/microsoft \
  /opt/google /usr/lib/firefox /usr/local/aws-cli /usr/local/aws-sam-cli /usr/local/share/vcpkg \
  /usr/share/az_* /usr/lib/mono /usr/local/lib/heroku /usr/share/kotlinc /opt/pipx \
  /usr/local/share/edge_driver /usr/local/share/gecko_driver /usr/local/share/chromedriver-linux64 || true
sudo docker system prune --all --force >/dev/null 2>&1 || true
sudo apt-get clean >/dev/null 2>&1 || true

# Если /mnt — отдельный диск, тяжёлое кладём туда. На части раннеров это тот же диск.
if [ -d /mnt ] && [ "$(stat -c %d /mnt)" != "$(stat -c %d /)" ]; then
  work=/mnt/rurefox
else
  work="$HOME/rurefox-work"
fi
sudo mkdir -p "$work"
sudo chown "$(id -u):$(id -g)" "$work"

# Пик памяти при сборке Rust-части Gecko (style, gkrust) больше 13 ГБ.
# zram сжимает память и намного быстрее swap на диске, но есть не на всех ядрах.
setup_zram() {
  sudo modprobe zram 2>/dev/null || return 1
  [ -e /sys/block/zram0/disksize ] || return 1
  # На части образов zram0 уже настроен: его надо сбросить, иначе размер не задать.
  echo 1 | sudo tee /sys/block/zram0/reset >/dev/null 2>&1 || true
  echo zstd | sudo tee /sys/block/zram0/comp_algorithm >/dev/null 2>&1 || true
  echo 8G | sudo tee /sys/block/zram0/disksize >/dev/null || return 1
  sudo mkswap /dev/zram0 >/dev/null || return 1
  sudo swapon -p 100 /dev/zram0 || return 1
  sudo sysctl -q vm.swappiness=100
}
setup_zram || echo "zram недоступен, только swap на диске"
sudo fallocate -l 10G "$work/swapfile"
sudo chmod 600 "$work/swapfile"
sudo mkswap "$work/swapfile" >/dev/null
sudo swapon -p 10 "$work/swapfile"
swapon --show

export MOZBUILD_STATE_PATH="$work/mozbuild"
export GRADLE_USER_HOME="$work/gradle"
mkdir -p "$MOZBUILD_STATE_PATH" "$GRADLE_USER_HOME" "$work/sccache"
{
  echo "MOZBUILD_STATE_PATH=$MOZBUILD_STATE_PATH"
  echo "GRADLE_USER_HOME=$GRADLE_USER_HOME"
  echo "SCCACHE_DIR=$work/sccache"
  echo "RUREFOX_OBJDIR=$work/obj"
} >> "${GITHUB_ENV:-/dev/null}"

# gradle.properties в дереве просит -Xmx7g. У приватных репозиториев раннер с ~7,7 ГБ памяти,
# у публичных — с 16 ГБ, и на нём R8 уже не помещается в 4 ГБ кучи.
mem_gb=$(awk '/MemTotal/ { printf "%d", $2 / 1024 / 1024 }' /proc/meminfo)
if [ "$mem_gb" -ge 15 ]; then
  gradle_heap=8g; kotlin_heap=4g; workers=4
else
  gradle_heap=4g; kotlin_heap=3g; workers=2
fi
cat > "$GRADLE_USER_HOME/gradle.properties" <<GRADLE
org.gradle.jvmargs=-Xmx$gradle_heap -XX:MaxMetaspaceSize=1536m -XX:+UseParallelGC -XX:ReservedCodeCacheSize=256m
org.gradle.workers.max=$workers
kotlin.daemon.jvmargs=-Xmx$kotlin_heap -XX:MaxMetaspaceSize=1g
GRADLE
echo "Память раннера: $mem_gb ГБ, Gradle -Xmx$gradle_heap, Kotlin -Xmx$kotlin_heap"

cat > "$MOZBUILD_STATE_PATH/machrc" <<'MACHRC'
[build]
telemetry = false

[mach_telemetry]
is_set_up = true
MACHRC

df -h / "$work"
free -h
