# rurefox

Личная сборка Firefox для Android: корень Минцифры для российских сайтов,
экспорт закладок в HTML, вкладки и группы в стиле Chrome, свайпы между
разделами, без телеметрии и рекламы.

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

Имена пакетов по типам сборки:

| Сборка | Пакет |
|---|---|
| release | `org.rurefox.minc` |
| beta | `org.rurefox.minc.beta` |
| nightly | `org.rurefox.minc.nightly` |
| debug | `org.rurefox.minc.debug` |

Название и иконка пока как у Firefox. На главном экране будут два
одинаковых значка, если стоит и обычный Firefox.

## Сертификат Минцифры

Russian Trusted Root CA встроен в браузер, ставить его в систему Android не
нужно. Подтверждать он может только сайты в `.ru`, `.рф` и `.su`.

- **Как добавлен.** Как сторонний якорь доверия, рядом с корпоративными
  корнями (`security/certverifier/RurefoxTrustAnchors.h`, вызов в
  `CertVerifier.cpp`), а не во встроенный список NSS. Для таких корней
  Firefox не требует Certificate Transparency. Сертификаты российского УЦ в
  CT-журналы не пишутся, и со встроенным корнем сайты бы не открылись.
- **Чем ограничен.** В таблице навязанных ограничений имён NSS уже есть
  французский ANSSI (`.fr` и заморские зоны) и турецкий TUBITAK (`.tr`).
  Туда добавлена запись для корня Минцифры: разрешены поддомены `.ru`,
  `.xn--p1ai` и `.su`.
- **IP-адреса исключены.** У Ruthenium в бэклоге записано, что ограничение
  по DNS-именам не касается IP-адресов. Здесь эта дыра закрыта: все IPv4 и
  IPv6 адреса явно исключены.
- **Смешанные сертификаты отклоняются.** Сертификат для `bank.ru`, в котором
  есть ещё и `example.com`, не принимается. `bank.ru.example.com` тоже не
  пройдёт: это имя из `.com`.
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
смешанный SAN, `bank.ru.example.com`, IPv4 и IPv6 отклоняются. Полной
сборки Gecko с этими изменениями пока не было.

## Сборка

```sh
git clone https://github.com/TenchMaviatorius2759/mobile-android
cd mobile-android
./mach bootstrap     # выбрать сборку GeckoView/Firefox for Android
./mach build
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
