# Уведомления

rurefox — независимая сборка Firefox для личного пользования. Проект не
связан с Mozilla и не одобрен ею. «Firefox» — товарный знак Mozilla
Foundation. Если сборку когда-нибудь решат раздавать, её нужно будет
переименовать и сменить иконки.

Код в этом репозитории взят из <https://github.com/mozilla-firefox/firefox>.
Firefox, его сторонние компоненты и изменения rurefox в них остаются под
своими лицензиями, в основном MPL 2.0.

## Ruthenium

Из проекта [Ruthenium for Android](https://github.com/rutheniumteam/ruthenium-android)
(BSD-3-Clause, Copyright (c) 2026, Ruthenium contributors, полный текст в
`rurefox/third_party/ruthenium/LICENSE`) взяты:

- `rurefox/certificates/russian_trusted_root_ca.pem`
- `rurefox/certificates/ministry-ca-lock.json`
- идея закреплять корень по отпечатку DER SHA-256, список официальных
  адресов загрузки и набор проверок сертификата в `rurefox/scripts/ministry_ca.py`

Сам Ruthenium собран на Chromium, поэтому его патчи к Chromium здесь не
используются.

## Сертификат Минцифры

Russian Trusted Root CA — открытый корневой сертификат, который Минцифры
публикует на <https://gu-st.ru>. Проект не связан с Минцифры.

## Dark Reader

`mobile/android/fenix/app/src/main/assets/extensions/darkreader/` — сборка
[Dark Reader](https://github.com/darkreader/darkreader) 4.9.135 с патчем
`rurefox/darkreader/rufox.patch`. Copyright (c) Dark Reader Ltd., лицензия
MIT, текст в `LICENSE` рядом со сборкой.

