#!/usr/bin/env bash
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
#
# Перейти на новую версию Firefox.
# Использование: rurefox/scripts/update-firefox.sh FIREFOX-ANDROID_162_0_RELEASE
#
# В репозитории нет истории Mozilla, поэтому новая версия добавляется
# снимком: коммит с деревом нового тега поверх ветки upstream-snapshots.
# Потом наши коммиты из main переносятся на этот снимок через git rebase.

set -euo pipefail

UPSTREAM="https://github.com/mozilla-firefox/firefox"
SNAPSHOTS="upstream-snapshots"

tag="${1:?укажите тег, например FIREFOX-ANDROID_162_0_RELEASE}"
if [[ ! "$tag" =~ ^FIREFOX-ANDROID_[0-9a-z_]+_RELEASE$ ]]; then
  echo "Ошибка: ожидался тег вида FIREFOX-ANDROID_162_0_RELEASE, получено $tag" >&2
  exit 1
fi

cd "$(git rev-parse --show-toplevel)"

if [[ "$(git symbolic-ref --short HEAD)" != "main" ]]; then
  echo "Ошибка: переключитесь на ветку main" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo "Ошибка: есть незакоммиченные изменения" >&2
  exit 1
fi

old="$(git rev-parse --verify "$SNAPSHOTS^{commit}")"
if ! git merge-base --is-ancestor "$old" main; then
  echo "Ошибка: main не начинается со снимка $SNAPSHOTS" >&2
  exit 1
fi

echo "Скачиваю $tag (около 1 ГБ)"
git fetch --no-tags --depth 1 "$UPSTREAM" "refs/tags/$tag:refs/rurefox-import/$tag"
upstream_commit="$(git rev-parse "refs/rurefox-import/$tag^{commit}")"
tree="$(git rev-parse "$upstream_commit^{tree}")"

if [[ "$tree" == "$(git rev-parse "$old^{tree}")" ]]; then
  echo "Снимок $tag совпадает с текущим, обновлять нечего"
  git update-ref -d "refs/rurefox-import/$tag"
  exit 0
fi

version="${tag#FIREFOX-ANDROID_}"
version="${version%_RELEASE}"
version="${version//_/.}"

new="$(git commit-tree "$tree" -p "$old" -F - <<EOF
Firefox для Android $version

Код Firefox ровно как в теге $tag репозитория
$UPSTREAM (коммит ${upstream_commit:0:12}).
EOF
)"
git update-ref "refs/heads/$SNAPSHOTS" "$new" "$old"
git update-ref -d "refs/rurefox-import/$tag"

resolve_162_manifest_conflict() {
  # Только известный конфликт Firefox 162.0: не принимать другие изменения вслепую.
  [[ "$tag" == FIREFOX-ANDROID_162_0_RELEASE ]] || return 1
  local beta=mobile/android/fenix/app/src/beta/AndroidManifest.xml
  local release=mobile/android/fenix/app/src/release/AndroidManifest.xml
  local conflicts
  conflicts="$(git diff --name-only --diff-filter=U)" || return 1
  [[ "$conflicts" == "$beta"
  echo >&2
  echo "Конфликт: Mozilla поменяла те же строки, что и мы." >&2
  echo "Разрешите конфликт, затем git add <файл> и git rebase --continue." >&2
  echo "Отменить всё: git rebase --abort && git branch -f $SNAPSHOTS $old" >&2
  exit 1
fi

echo "$upstream_commit" > rurefox/UPSTREAM_COMMIT
git commit --quiet -m "Firefox $version: обновить UPSTREAM_COMMIT" rurefox/UPSTREAM_COMMIT

echo "Что Mozilla добавила с точки зрения слежки:"
if ! python3 rurefox/scripts/scan-upstream.py "$old" "$new"; then
  echo "Внимание: новые библиотеки сбора данных или разрешения, разберите их до релиза." >&2
fi

python3 rurefox/scripts/ministry_ca.py check-tree
if ! python3 rurefox/scripts/check-removed-features.py; then
  echo >&2
  echo "Mozilla изменила код, который Rufox вырезает. Поправьте перечисленное выше и закоммитьте." >&2
  exit 1
fi
echo
echo "Готово. Отправить на GitHub:"
echo "  git push --force-with-lease origin main $SNAPSHOTS"
\n'"$release" ]] || return 1

  # stage 1 — Mozilla 161; stage 2 — Mozilla 162; stage 3 — патч Rufox.
  [[ "$(git rev-parse --verify ":1:$beta")" == 974157cb5b1adda759eb56865ab75606f34f77cb &&
     "$(git rev-parse --verify ":2:$beta")" == 79a6d8f1c3b8b23e80b2a633197f9db46aa6a2a6 &&
     "$(git rev-parse --verify ":1:$release")" == 9bd6cd2853909e011e0aa82ebf35072f0fa8fc23 &&
     "$(git rev-parse --verify ":2:$release")" == 2c5ce502d0221c8f4113ee8eee39c2f7aa912bc7 &&
     "$(git rev-parse --verify ":3:$beta")" == fc5f4e782c2cd11df108bdc6de98eba7a098f8fe &&
     "$(git rev-parse --verify ":3:$release")" == fc5f4e782c2cd11df108bdc6de98eba7a098f8fe ]] || return 1

  echo "Firefox 162.0: сохраняю манифесты Rufox без sharedUserId"
  git checkout --theirs -- "$beta" "$release" || return 1
  git add -- "$beta" "$release" || return 1
  git diff --cached --check || return 1
  GIT_EDITOR=true git rebase --continue
}

echo "Переношу наши коммиты на Firefox $version"
if ! git rebase --onto "$new" "$old" main && ! resolve_162_manifest_conflict; then
  echo >&2
  echo "Конфликт: Mozilla поменяла те же строки, что и мы." >&2
  echo "Разрешите конфликт, затем git add <файл> и git rebase --continue." >&2
  echo "Отменить всё: git rebase --abort && git branch -f $SNAPSHOTS $old" >&2
  exit 1
fi

echo "$upstream_commit" > rurefox/UPSTREAM_COMMIT
git commit --quiet -m "Firefox $version: обновить UPSTREAM_COMMIT" rurefox/UPSTREAM_COMMIT

echo "Что Mozilla добавила с точки зрения слежки:"
if ! python3 rurefox/scripts/scan-upstream.py "$old" "$new"; then
  echo "Внимание: новые библиотеки сбора данных или разрешения, разберите их до релиза." >&2
fi

python3 rurefox/scripts/ministry_ca.py check-tree
if ! python3 rurefox/scripts/check-removed-features.py; then
  echo >&2
  echo "Mozilla изменила код, который Rufox вырезает. Поправьте перечисленное выше и закоммитьте." >&2
  exit 1
fi
echo
echo "Готово. Отправить на GitHub:"
echo "  git push --force-with-lease origin main $SNAPSHOTS"
