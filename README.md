<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="mobile/android/fenix/app/src/release/res/drawable-xxxhdpi/ic_logo_wordmark_private.webp">
    <source media="(prefers-color-scheme: light)" srcset="mobile/android/fenix/app/src/release/res/drawable-xxxhdpi/ic_logo_wordmark_normal.webp">
    <img alt="Rufox" src="mobile/android/fenix/app/src/release/res/drawable-xxxhdpi/ic_logo_wordmark_normal.webp" height="84">
  </picture>
</p>

**Rufox** — личная сборка Firefox для Android (`arm64-v8a`) на базе [mozilla-firefox/firefox](https://github.com/mozilla-firefox/firefox) (`161.0`). Ставится рядом с обычным Firefox под отдельным идентификатором пакета `org.rurefox.minc`, без телеметрии Mozilla и библиотек Google, со встроенными сертификатами Минцифры и переработанным интерфейсом.

## Возможности и отличия от Firefox

### Приватность и очистка
- Удалены Adjust, Sentry, Firebase, Play Integrity, Block Store, Play In-App Review и рекламный идентификатор Google.
- Выключены Glean, Nimbus, телеметрия, спонсорский контент, отчёты о сбоях, фоновый запуск и проверки связи Gecko.
- Вырезаны аккаунт Mozilla, синхронизация, Firefox Labs, маски почты, VPN и облачные функции ИИ.
- Remote Settings (OneCRL, CRLite, промежуточные УЦ) и Safe Browsing сохранены для проверки сертификатов и защиты от фишинга.
- Встроен экран «Проверка слежки» внутри `about:config` и отключаемый локальный журнал отладки (обрезает URL до домена).

### Сертификаты Минцифры
- В Gecko встроены `Russian Trusted Root CA` и оба выпускающих УЦ (`Russian Trusted Sub CA` 2022 и 2024) как сторонний якорь доверия — установка сертификатов в систему Android не требуется.
- Проверяется только закреплённая цепочка `сайт → Sub CA → корень`, IPv4 и IPv6 исключены.
- По умолчанию действуют зоны `.ru`, `.рф` и `.su`; в «Приватность и защита → Сертификаты Минцифры» можно отключать зоны по отдельности и добавить до 100 своих доменов.

### Вкладки, группы и контейнеры
- Менеджер вкладок в стиле Chrome: три страницы («Инкогнито», «Обычные», «Контейнеры»), свайп между ними, плавающая нижняя панель с progressive blur и закрытие вкладок/групп свайпом.
- Группы вкладок работают в обычном и в приватном режиме (в инкогнито хранятся только в памяти): создание перетаскиванием, автогруппировка ссылок, автоименование по домену (`m.youtube.com` → `YouTube`, `github.com` → `GitHub`), автоудаление пустых групп и компактная полоса вкладок группы у адресной строки.
- Изолированные контейнеры (аналог Multi-Account Containers на десктопе) со своими cookie, хранилищем и кэшем, отдельной страницей в менеджере вкладок, настройками открытых сайтов и цветной маркировкой; контейнерные вкладки не попадают в счётчик обычных вкладок.

### Cookie, тёмная тема и интерфейс
- **Менеджер cookie и автоочистка:** просмотр, поиск и удаление cookie по сайтам; импорт и экспорт в JSON (Cookie-Editor), `cookies.txt` (Netscape) и шифрованный формат с паролем (AES-256-GCM / PBKDF2), включая выгрузку для одного сайта; автоочистка данных сайтов после закрытия вкладок с белым списком.
- **Тёмная тема сайтов:** нативный тёмный режим и встроенный Dark Reader с защитой от светлой вспышки первого кадра и исключениями по сайтам прямо из меню.
- **Домашняя страница и меню:** свои ярлыки, избранное из закладок, обои из галереи с предпросмотром затемнения, размытие фона при поиске; переработанное меню инструментов с карточкой сайта, плавными панелями и редактором плиток; обновлённое контекстное меню и просмотрщик сертификатов.
- **Встроенные инструменты:** перевод страниц прямо на странице (Google, Яндекс или локальный Firefox), импорт и экспорт закладок в HTML (`NETSCAPE-Bookmark-file-1`), просмотр исходного кода (`view-source:`), экран `about:config` в настройках (21 параметр с описаниями) и многопоточная загрузка файлов от 8 МБ (до 6 потоков).

## Сборка и релизы

| Сборка | Пакет | Где собирается |
|---|---|---|
| Release (`arm64-v8a`, с сертификатами Минцифры) | `org.rurefox.minc` | [rurefox-release.yml](.github/workflows/rurefox-release.yml) |
| Проверка Fenix (UI/Kotlin, без C++ сертификатов) | `org.rurefox.minc` | [rurefox-check.yml](.github/workflows/rurefox-check.yml) |
| Обновление базы Firefox | — | [rurefox-upstream.yml](.github/workflows/rurefox-upstream.yml) |

- **Быстрая проверка** запускается автоматически на каждый push в `main` (артефакт `fenix-check-unsigned` собирается поверх готового Gecko Mozilla без сертификатов Минцифры).
- **Полный подписанный релиз** запускается push'ем в ветку `release`, тегом `v*` или вручную во вкладке Actions → «Релиз».
- **Локальная сборка** (нужна полная сборка Gecko, artifact mode не включает C++-патчи сертификатов):

```sh
./mach bootstrap
export MOZCONFIG=$PWD/rurefox/mozconfig/release-arm64
./mach build
./mach gradle fenix:assembleRelease
```

## Документация

- [rurefox/README.md](rurefox/README.md) — устройство веток, обновление на новые версии Firefox, скрипт проверки сертификатов и инструкция по релизу.
- [rurefox/docs/ROADMAP.md](rurefox/docs/ROADMAP.md) — статус задач и планы.
- [rurefox/DARK_MODE.md](rurefox/DARK_MODE.md) — устройство тёмной темы сайтов.
- [rurefox/branding/README.md](rurefox/branding/README.md) — генерация иконок и логотипа.

## Лицензия

Код Firefox и правки Rufox распространяются под [MPL 2.0](LICENSE). Lock-файл и адреса загрузки сертификата Минцифры взяты из проекта Ruthenium (BSD-3-Clause), подробности в [rurefox/NOTICE.md](rurefox/NOTICE.md).
