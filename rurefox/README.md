# rurefox

Rufox — личная сборка Firefox для Android: сертификаты Минцифры для
российских сайтов, своя домашняя страница с ярлыками и обоями,
импорт и экспорт закладок в HTML, вкладки в стиле Chrome со свайпом между
инкогнито, обычными и контейнерами, группы вкладок (в том числе в инкогнито),
менеджер cookie с шифрованным экспортом и автоочисткой, тёмная тема сайтов,
многопоточные загрузки, перевод Google и Яндекса на странице, редактор меню,
просмотр исходного кода и экран `about:config` с описаниями. Без телеметрии,
рекламы, отчётов о сбоях, аккаунта Mozilla и библиотек Google.

Это приватный репозиторий с кодом
[mozilla-firefox/firefox](https://github.com/mozilla-firefox/firefox),
официального дерева Firefox, но без истории Mozilla: первый коммит — это
Firefox 161.0 целиком, дальше наши правки. Код Android лежит в
`mobile/android/`, Fenix (сам браузер) в `mobile/android/fenix/`. В этой
папке собрано только то, чего нет у Mozilla: сертификат, скрипты и план.

## Ветки

- `main` — рабочая ветка: снимок Firefox и наши коммиты поверх
- `upstream-snapshots` — только снимки Firefox, по коммиту на версию,
  без наших правок

Переход на новую версию Firefox:

```sh
rurefox/scripts/update-firefox.sh FIREFOX-ANDROID_162_0_RELEASE
```

Скрипт скачивает новый тег (около 1 ГБ), добавляет его снимком в
`upstream-snapshots` и переносит наши коммиты из `main` поверх. Если
правка Mozilla задела те же строки, `git rebase` остановится на конфликте:
его нужно разрешить и выполнить `git rebase --continue`. Потом
`git push --force-with-lease origin main upstream-snapshots`.

То же самое раз в неделю делает workflow «Обновление Firefox»
(`.github/workflows/rurefox-upstream.yml`), его можно запустить и вручную
из вкладки Actions. Он не трогает `main`: результат ложится в ветки
`upstream/<версия>` и `upstream/<версия>-snapshot`, по ним собирается APK,
а в issue приходит отчёт `rurefox/scripts/scan-upstream.py` — что Mozilla
добавила из телеметрии, трекеров, библиотек сбора данных и разрешений — и
команда, которой новая версия принимается в `main`. При конфликте ветки не
будет, а в issue перечислены файлы, которые нужно свести вручную.

Известный конфликт: манифесты `src/beta` и `src/release` в
`mobile/android/fenix/app/`. Mozilla правит в них атрибуты `sharedUserId`,
а мы их убрали. Оставляйте нашу версию (во время rebase это `--theirs`):

```sh
git checkout --theirs mobile/android/fenix/app/src/{beta,release}/AndroidManifest.xml
git add mobile/android/fenix/app/src/{beta,release}/AndroidManifest.xml
git rebase --continue
```

Проверено на переходе 161.0 → 162.0b3: сертификат переносится без
конфликтов, этот конфликт в манифестах был единственным.

## Что уже сделано

| Коммит | Что меняет |
|---|---|
| Доверять корню Минцифры только для .ru, .рф и .su | `security/certverifier/`, `security/nss/lib/certdb/genname.c` |
| Пакет org.rurefox.minc | `mobile/android/fenix/app/build.gradle`, манифесты beta и release |
| Инструменты rurefox | эта папка |
| Убрать Adjust, Sentry и рекламный идентификатор Google | `fenix/app/build.gradle`, `Analytics.kt`, `ActivationPing.kt`, манифест |
| Glean и Nimbus больше не ходят в сеть | `GleanHelper.kt`, `NimbusSetup.kt` |
| Телеметрия и спонсорский контент выключены по умолчанию | `utils/Settings.kt` |
| Сборка и релиз на GitHub Actions | `.github/workflows/rurefox-*.yml`, `mozconfig/` |
| Rufox: имя приложения и иконка с гербом | `fenix/app/src/release/res/`, `rurefox/branding/` |
| Убрать аккаунт Mozilla, синхронизацию и лишние пункты настроек | меню, `SettingsFragment.kt`, `RufoxRemovedPreferences.kt` |
| Экспорт закладок в HTML | `fenix/bookmarks/export/`, `BookmarkFragment.kt` |
| Вкладки как в Chrome: две страницы, свайп, панель внизу | `fenix/tabstray/` |
| Контейнеры для вкладок | `fenix/containers/`, `WindowFeature.kt` |
| Экран about:config в настройках | `fenix/settings/rufox/` |
| Gecko больше ничего не отправляет сам | `mobile/android/app/geckoview-prefs.js` |
| Исходный код страницы в меню | `fenix/browser/menu/ViewSourceMenuItemProvider.kt` |
| Выбор провайдера перевода | `fenix/translations/` |
| Тёмная тема для сайтов | `fenix/darkmode/`, `assets/extensions/darkreader/`, `rurefox/darkreader/` |
| Progressive blur в полосе плавающей панели вкладок | `tabstray/ui/tabstray/RufoxProgressiveBlur.kt`, `toolbar/RufoxToolbarFade.kt` |
| Многопоточная загрузка больших файлов | `feature/downloads/SegmentedDownload.kt` в android-components |
| Сертификаты Минцифры: выпускающие УЦ, закреплённая цепочка, настройки | `security/certverifier/RurefoxMinistryPolicy.cpp`, `fenix/settings/rufox/RufoxMinistryCerts*.kt` |
| Низ страницы больше не прячется под панелью, меню счётчика вкладок не зависает | `utils/Settings.kt`, `BrowserToolbarMiddleware.kt` |
| Свайп закрывает вкладки и группы, инкогнито само уходит в обычный режим | `tabstray/`, `browser/browsingmode/RufoxPrivateModeExit.kt` |
| Красный splash с гербом, у всех ярлыков иконка Rufox | `res/values/colors.xml`, `styles.xml`, `AndroidManifest.xml` |
| Без отчётов о сбоях и фонового запуска, меньше памяти, быстрее страницы | манифест, `Analytics.kt`, `perf/RufoxBackgroundPolicy.kt`, `geckoview-prefs.js` |
| Контейнеры в настройках и значок на вкладке | `fenix/settings/rufox/RufoxContainersFragment.kt`, `containers/RufoxContainerStripe.kt` |
| Своя домашняя страница: ярлыки, избранное, свои обои, свои настройки | `fenix/home/rufox/` |
| Менеджер cookie | `fenix/settings/rufox/RufoxCookies*.kt`, `assets/extensions/cookies/` |
| Панель после «Новая инкогнито» снова откликается | `home/HomeFragment.kt`, `home/toolbar/BrowserToolbarMiddleware.kt` |
| Подмена User-Agent убрана | `HomeActivity.kt` (стирает старые значения) |
| Поиск на главной размывает обои; тёмная тема сайтов в «Персонализации» | `home/rufox/`, `customization_preferences.xml` |
| Секретные настройки без слежки, по-русски | `secret_settings_preferences.xml`, `SecretSettingsFragment.kt` |
| Новый экран «О Rufox» | `settings/about/RufoxAbout.kt` |
| Без библиотек Google | `fenix/app/build.gradle`, `RufoxNoPushService.kt`, `RufoxNoIntegrityClient.kt` |
| Перевод на странице | `translations/RufoxTranslationProviders.kt`, `assets/extensions/translate/` |
| Автоочистка сайтов и шифрованный экспорт cookie (в т.ч. для одного сайта) | `settings/rufox/RufoxSiteCleaner.kt`, `RufoxCookieTransfer.kt` |
| Новое меню («Для этого сайта», редактор плиток), контекстное меню и просмотрщик сертификатов | `components/menu/`, `RufoxMenuMotion.kt`, `RufoxMenuTilesEditor.kt` |
| Отдельная страница контейнеров, детали сайтов, исключение контейнеров из счётчиков | `tabstray/ui/tabpage/ContainerTabsPage.kt`, `containers/RufoxContainerDetails.kt` |
| Группы в инкогнито (в памяти), автоименование по домену, автоудаление пустых групп | `tabgroups/PrivateTabGroups.kt`, `RufoxTabGroupName.kt`, `TabGroupOperationsDao.kt` |
| Защита от светлой вспышки первого кадра Dark Reader и исключения через GeckoView | `darkmode/RufoxDarkMode.kt`, `assets/extensions/darkreader/` |
| Локальный журнал отладки (с обрезкой URL до домена) | `debuglog/RufoxDebugLog.kt` |

Имена пакетов по типам сборки:

| Сборка | Пакет |
|---|---|
| release | `org.rurefox.minc` |
| beta | `org.rurefox.minc.beta` |
| nightly | `org.rurefox.minc.nightly` |
| debug | `org.rurefox.minc.debug` |

На главном экране приложение называется Rufox, иконка — герб на красном
фоне, так что с обычным Firefox не спутать.

## Сертификат Минцифры

Russian Trusted Root CA и два выпускающих УЦ Минцифры (Sub CA 2022 и
2024) встроены в браузер, ставить их в систему Android не нужно. Настройки:
«Приватность и защита → Сертификаты Минцифры».

- **Как добавлены.** Как сторонние якоря доверия, рядом с корпоративными
  корнями (`security/certverifier/RurefoxTrustAnchors.h`, вызов в
  `CertVerifier.cpp`), а не во встроенный список NSS. Для таких корней
  Firefox не требует Certificate Transparency. Сертификаты российского УЦ в
  CT-журналы не пишутся, и со встроенным корнем сайты бы не открылись.
  Выпускающие УЦ нужны потому, что многие банки отдают только сертификат
  сайта, а Firefox недостающие промежуточные по AIA не скачивает.
- **Только точная цепочка.** Сайт → один из двух выпускающих УЦ → корень
  (`RurefoxMinistryPolicy.cpp`). Корень не подтверждает сайты напрямую,
  незнакомый выпускающий УЦ отклоняется, выпускающий УЦ сам по себе якорем
  не считается.
- **Для каких сайтов.** По умолчанию зоны `.ru`, `.рф` и `.su`. Каждую
  можно выключить и добавить до 100 своих доменов. Список хранится в pref
  `security.rurefox.ministry_ca.permitted` и превращается в ограничения
  имён для корня, поэтому `bank.ru.example.com` и сертификат с
  `bank.ru` и `example.com` сразу не проходят.
- **IP-адреса исключены.** У Ruthenium в бэклоге записано, что ограничение
  по DNS-именам не касается IP-адресов. Здесь эта дыра закрыта: все IPv4 и
  IPv6 адреса явно исключены.
- **Остальные проверки на месте.** Срок действия, подпись и совпадение
  имени хоста проверяются как обычно. Отзыв проверяется по тем же правилам,
  что и для корпоративных корней.

Отпечаток корня (SHA-256 от DER):
`d26d2d0231b7c39f92cc738512ba54103519e4405d68b5bd703e9788ca8ecf31`.

Скрипт `scripts/ministry_ca.py` (нужны Python 3.9+ и пакет `cryptography`):

```sh
python3 rurefox/scripts/ministry_ca.py verify       # PEM совпадает с lock, сам сертификат в порядке
python3 rurefox/scripts/ministry_ca.py check-tree   # в коде Gecko ровно этот сертификат
python3 rurefox/scripts/ministry_ca.py fetch        # скачать заново с gu-st.ru
python3 rurefox/scripts/ministry_ca.py update-tree  # переписать байты в коде после смены корня
```

Как проверено: сертификат проходит `verify` (имя, самоподпись, RSA-4096,
CA:TRUE, keyCertSign), C-литералы побайтно совпадают с DER, а ограничения
проверены на тестовом УЦ. Сайты в `.ru`, `.рф` и `.su` принимаются; `.com`,
смешанный SAN, `bank.ru.example.com`, IPv4 и IPv6 отклоняются. Выпускающие
УЦ сверяются с lock-файлом по SHA-256 и проверяются подписью корня.
Закреплённая цепочка и настраиваемый список зон компилируются только в
полной сборке, первая будет в релизе 161.0-2.

## Релиз

Релиз собирает GitHub Actions (`.github/workflows/rurefox-release.yml`):
полная сборка Gecko с сертификатом, затем Fenix, подпись и страница в
Releases с APK для arm64-v8a.

1. Один раз добавьте секреты в Settings → Secrets and variables → Actions:
   `RUREFOX_KEYSTORE` (keystore в base64) и `RUREFOX_KEYSTORE_PASSWORD`.
   Ключ должен быть всегда один и тот же: Android ставит обновление
   только поверх приложения с той же подписью. Храните копию keystore
   вне GitHub, секрет оттуда прочитать нельзя.
2. Впишите номер в `rurefox/RELEASE_VERSION` (например `161.0-2`) и
   отправьте `main` в ветку `release`: `git push origin main:release`.
   Workflow сам создаст тег `v161.0-2` и страницу релиза. Подойдёт и
   обычный тег `v*`. Можно запустить вручную: Actions → «Релиз» →
   Run workflow, но тогда APK будет только во вложениях запуска.

На бесплатном раннере (2 ядра) полная сборка идёт часами и может не
уложиться в лимит 6 часов. Кэш компиляции сохраняется и при неудаче,
поэтому достаточно нажать Re-run jobs, второй запуск идёт быстрее.

Каждый push в `main` запускает быструю проверку
(`.github/workflows/rurefox-check.yml`): Fenix собирается поверх готового
Gecko от Mozilla за полчаса. Её APK без сертификата Минцифры и подходит
только чтобы посмотреть интерфейс.

## Сборка у себя

```sh
git clone https://github.com/TenchMaviatorius2759/mobile-android-private
cd mobile-android-private
./mach bootstrap     # выбрать сборку GeckoView/Firefox for Android
export MOZCONFIG=$PWD/rurefox/mozconfig/release-arm64
./mach build
./mach gradle fenix:assembleRelease
```

Сертификат меняет C++ код Gecko, поэтому artifact build (скачивание
готовых бинарников Gecko) не подойдёт: нужна полная сборка. Это часы и
десятки гигабайт на диске. Настройка `mozconfig` для Android описана в
документации Mozilla на firefox-source-docs.mozilla.org, раздел про
GeckoView и Fenix.

## Лицензии

Firefox и изменения в нём распространяются под MPL 2.0. Сертификат,
lock-файл и адреса загрузки взяты из
[Ruthenium](https://github.com/rutheniumteam/ruthenium-android)
(BSD-3-Clause, `third_party/ruthenium/LICENSE`), см. [NOTICE.md](NOTICE.md).
