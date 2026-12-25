#!/usr/bin/env python3
# This Source Code Form is subject to the terms of the Mozilla Public
# License, v. 2.0. If a copy of the MPL was not distributed with this
# file, You can obtain one at http://mozilla.org/MPL/2.0/.
"""Проверить, что вырезанное в Rufox не вернулось после обновления Firefox.

Запускается в CI и из update-firefox.sh. Проверяет два вида вещей:
  1. наши правки на месте (аккаунт Mozilla, синхронизация, телеметрия, реклама,
     Firefox Labs, управление ИИ, «Оценить в Google Play», раздел вкладок);
  2. в главном экране настроек не появились новые пункты, которых не было в
     Firefox 161. Новый пункт не ошибка сам по себе, но его надо посмотреть
     глазами и либо внести в KNOWN_SETTINGS, либо спрятать.

Код выхода 0, если всё в порядке, иначе 1 со списком проблем.
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

TREE = Path(__file__).resolve().parents[2]
FENIX = "mobile/android/fenix/app"
SRC = f"{FENIX}/src/main/java/org/mozilla/fenix"

# (файл, регулярное выражение, должно ли совпадать, что это значит)
INVARIANTS: list[tuple[str, str, bool, str]] = [
    # Телеметрия, трекеры и реклама
    (f"{FENIX}/build.gradle", r"buildConfigField 'boolean', 'TELEMETRY', 'false'", True,
     "TELEMETRY выключен во всех типах сборки"),
    (f"{FENIX}/build.gradle", r"buildConfigField 'boolean', 'CRASH_REPORTING', 'false'", True,
     "CRASH_REPORTING выключен"),
    (f"{FENIX}/build.gradle", r"buildConfigField 'boolean', '(TELEMETRY|CRASH_REPORTING)', 'true'", False,
     "нигде не включаются TELEMETRY и CRASH_REPORTING"),
    (f"{FENIX}/build.gradle", r"rootDir\}/\.(sentry_token|adjust_token|nimbus|mls_token|gps_integrity_token)", False,
     "токены не читаются из файлов"),
    (f"{FENIX}/build.gradle", r"libs\.adjust|libs\.sentry|lib-crash-sentry|libs\.play\.services\.ads\.id", False,
     "нет Adjust, Sentry и рекламного идентификатора Google"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r"com\.adjust", False,
     "в манифесте нет ресивера и разрешения Adjust"),
    (f"{SRC}/components/GleanHelper.kt", r"uploadEnabled = false,", True,
     "Glean запускается без отправки"),
    (f"{SRC}/components/GleanHelper.kt", r'NO_UPLOAD_ENDPOINT = "https://127\.0\.0\.1"', True,
     "сервер Glean — localhost"),
    (f"{SRC}/components/GleanHelper.kt", r"supportsOhttp = true", False,
     "Glean без OHTTP"),
    (f"{SRC}/experiments/NimbusSetup.kt", r"val serverSettings: NimbusServerSettings\? = null", True,
     "Nimbus не скачивает эксперименты"),
    (f"{SRC}/components/Analytics.kt", r"SentryService|AdjustMetricsService", False,
     "в Analytics нет Sentry и Adjust"),
    (f"{SRC}/components/Analytics.kt", r"enabled = false,\s*\n\s*nonFatalCrashIntent", True,
     "CrashReporter выключен"),
    (f"{SRC}/utils/Settings.kt",
     r"pref_key_telemetry\),\s*\n\s*default = false", True, "сбор данных выключен по умолчанию"),
    (f"{SRC}/utils/Settings.kt",
     r"pref_key_enable_contile\),\s*\n\s*default = false", True, "спонсорские плитки выключены"),
    (f"{SRC}/utils/Settings.kt",
     r"pref_key_pocket_sponsored_stories\),\s*\n\s*defaultValue = \{ false \}", True,
     "спонсорские истории выключены"),

    # Аккаунт Mozilla и синхронизация
    (f"{SRC}/settings/SettingsFragment.kt", r"hideRufoxRemovedPreferences\(\)\n    \}", True,
     "SettingsFragment прячет убранные пункты в конце setupPreferences"),
    (f"{SRC}/settings/account/AccountUiView.kt", r"preferenceSignIn\.isVisible = true", False,
     "пункт входа в аккаунт никогда не показывается"),
    (f"{SRC}/settings/SyncPreferenceView.kt", r"syncPreference\.isVisible = false", True,
     "переключатели синхронизации паролей и карт скрыты"),
    (f"{SRC}/components/menu/configuration/HomeMenuConfiguration.kt", r"listOf\([^)]*MozillaAccount", False,
     "в меню главной нет пункта аккаунта"),
    (f"{SRC}/components/menu/configuration/BrowserMenuConfiguration.kt", r"\bMozillaAccount\b", False,
     "в меню браузера нет пункта аккаунта"),
    (f"{SRC}/components/menu/compose/MainMenu.kt", r"\n\s+MozillaAccountMenuItem\(", False,
     "старое меню не показывает пункт аккаунта"),
    (f"{SRC}/onboarding/view/OnboardingMapper.kt", r"OnboardingCardType\.SYNC_SIGN_IN -> false", True,
     "в онбординге нет страницы входа"),
    (f"{SRC}/bookmarks/BookmarksScreen.kt", r"showSignIn = true", False,
     "в закладках нет кнопки «Войти»"),
    (f"{FENIX}/src/main/res/layout/fragment_share.xml",
     r'android:id="@\+id/devicesShareGroup"[^/]*android:visibility="gone"', True,
     "в «Поделиться» нет отправки на устройства"),
    (f"{SRC}/components/SettingsSearchProviders.kt",
     r"DataChoicesSearchProvider|AIControlsSearchProvider|FirefoxLabsSettingsSearchProvider", False,
     "поиск по настройкам не находит убранные экраны"),
    (f"{SRC}/components/Components.kt", r"RUFOX_REMOVED_PREFERENCES\.forEach", True,
     "убранные пункты исключены из поиска по настройкам"),
    (f"{SRC}/components/share/ShareSheetLauncher.kt", r"SEND_TO_DEVICES ->\s*\n?\s*sendToDevicesAction", False,
     "в системном окне «Поделиться» нет отправки на устройства"),

    # Экспорт закладок
    (f"{SRC}/bookmarks/export/BookmarksHtmlExporter.kt", r"script-src 'none'", True,
     "экспортированный файл закладок запрещает скрипты"),
    (f"{SRC}/bookmarks/BookmarksMiddleware.kt", r"ExportBookmarksClicked -> exportBookmarks\(\)", True,
     "пункт «Экспорт закладок» обрабатывается"),
    (f"{SRC}/bookmarks/BookmarkFragment.kt", r"exportBookmarks = \{", True,
     "фрагмент закладок передаёт экспорт в middleware"),
    (f"{SRC}/bookmarks/BookmarksScreen.kt", r"R\.string\.rufox_bookmarks_export_menu", True,
     "в меню закладок есть «Экспорт закладок»"),

    # Вкладки в стиле Chrome
    (f"{SRC}/tabstray/redux/state/Page.kt", r"RUFOX_PAGES = listOf\(PrivateTabs, NormalTabs, Containers\)", True,
     "в разделе вкладок «Инкогнито», «Обычные» и «Контейнеры» в этом порядке"),
    (f"{SRC}/tabstray/redux/reducer/TabsTrayReducer.kt", r"PageSelected -> state\.copy\(selectedPage = action\.page\.toVisiblePage\(\)\)",
     True, "переход на скрытые страницы ведёт к обычным вкладкам"),
    (f"{SRC}/tabstray/ui/tabstray/TabsTray.kt", r"userScrollEnabled = state\.mode is TabsTrayState\.Mode\.Normal", True,
     "страницы переключаются свайпом"),
    (f"{SRC}/tabstray/ui/tabstray/TabsTray.kt", r"snapshotFlow \{ pagerState\.settledPage \}", True,
     "свайп меняет выбранную страницу"),
    (f"{SRC}/tabstray/ui/fab/TabManagerFloatingToolbar.kt", r"RufoxTabPageSwitcher\(", True,
     "переключатель страниц внизу"),
    (f"{SRC}/tabstray/ui/banner/TabsTrayBanner.kt", r"RufoxTabsHeader\(", True,
     "сверху заголовок, вкладки начинаются ниже"),
    (f"{SRC}/tabstray/ui/banner/TabsTrayBanner.kt", r"\n\s+TabPageBanner\(", False,
     "верхний ряд страниц не показывается"),
    (f"{SRC}/tabstray/ui/tabpage/TabLayout.kt", r"includeCloseOption = true", False,
     "у группы нет «Закрыть»: закрытую группу без страницы групп не открыть"),
    (f"{SRC}/tabgroups/TabGroupCard.kt", r"gesturesEnabled = swipingEnabled", True,
     "группу можно удалить свайпом по самой карточке"),
    (f"{SRC}/HomeActivity.kt", r"RufoxPrivateModeExit\(", True,
     "после последней вкладки инкогнито браузер возвращается в обычный режим"),

    # Исправления багов Firefox
    (f"{SRC}/utils/Settings.kt", r"pref_key_dynamic_toolbar\),\s*\n\s*default = false,", True,
     "нижняя панель по умолчанию не перекрывает конец страницы"),
    (f"{SRC}/components/toolbar/BrowserToolbarMiddleware.kt", r"openNewTabAfterMenuCloses\(Private\)", True,
     "меню счётчика вкладок закрывается до перехода в инкогнито"),

    # Сбои, фоновый запуск, память, скорость
    (f"{FENIX}/src/main/AndroidManifest.xml", r'lib\.crash\.service\.SendCrashReportService"\s*\n\s*tools:node="remove"', True,
     "сервис отправки отчётов о сбоях удалён"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r'lib\.crash\.service\.SendCrashTelemetryService"\s*\n\s*tools:node="remove"', True,
     "сервис телеметрии сбоев удалён"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r'glean\.debug\.GleanDebugActivity"\s*\n\s*tools:node="remove"', True,
     "отладочная активити Glean удалена"),
    (f"{SRC}/components/Analytics.kt", r"MozillaSocorroService\(|GleanCrashReporterService\(", False,
     "отчёты о сбоях никуда не отправляются"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r'push\.FirebasePushService"', False,
     "нет Firebase push, будящего приложение"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r'QAMessageNotificationWorkerReceiver|QANimbusToolingReceiver', False,
     "нет экспортированных QA-приёмников"),
    (f"{SRC}/FenixApplication.kt", r"RufoxBackgroundPolicy\(", True,
     "в фоне нет периодических задач, вкладки выгружаются"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("network\.http\.pacing\.requests\.enabled", false\);', True,
     "ускоренная загрузка страниц"),

    # Splash и иконка
    (f"{FENIX}/src/main/res/values/styles.xml", r"windowSplashScreenAnimatedIcon\">@drawable/rufox_splash_logo", True,
     "splash с гербом"),
    (f"{FENIX}/src/main/res/values/colors.xml", r'fx_mobile_splashscreen_background">#C8102E', True,
     "красный фон splash"),
    (f"{FENIX}/src/main/AndroidManifest.xml", r'android:icon="@mipmap/ic_launcher_(?!round)', False,
     "у всех ярлыков только иконка Rufox"),
    (f"{FENIX}/src/main/res/xml/customization_preferences.xml",
     r'category_app_icon"\s*\n\s*app:isPreferenceVisible="false"', True, "выбор иконки скрыт"),

    # Размытие
    (f"{SRC}/tabstray/ui/tabstray/TabsTray.kt", r"RufoxProgressiveBlurBox\(", True,
     "под нижней панелью раздела вкладок progressive blur"),
    (f"{SRC}/components/toolbar/BrowserToolbarComposable.kt", r"rufoxFadeAbove\(", True,
     "над нижней панелью браузера плавный переход"),

    # Сертификаты Минцифры
    ("security/certverifier/CertVerifier.cpp", r"InitRurefoxMinistryPolicy\(\);", True,
     "политика Минцифры читает зоны и домены из настроек"),
    ("security/certverifier/NSSCertDBTrustDomain.cpp", r"rv = CheckRurefoxMinistryChain\(certArray\);", True,
     "цепочка Минцифры закреплена: сайт → выпускающий УЦ → корень"),
    ("security/certverifier/NSSCertDBTrustDomain.cpp", r"GetRurefoxMinistryNameConstraints\(rurefoxConstraints\)", True,
     "ограничения имён для корня Минцифры берутся из настроек"),
    ("security/certverifier/moz.build", r'"RurefoxMinistryPolicy\.cpp"', True,
     "RurefoxMinistryPolicy.cpp собирается"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("security\.rurefox\.ministry_ca\.permitted", "ru,xn--p1ai,su"\);', True,
     "по умолчанию доверие для .ru, .рф и .su"),

    # Многопоточная загрузка
    ("mobile/android/android-components/components/feature/downloads/src/main/java/mozilla/components/feature/"
     "downloads/AbstractFetchDownloadService.kt", r"copyInSegments\(currentDownloadJobState", True,
     "большие файлы качаются в несколько потоков"),

    # Контейнеры
    (f"{SRC}/browser/BrowserFragment.kt", r"withRufoxContainerCandidate\(context\)", True,
     "в меню ссылки есть «Открыть в контейнере»"),
    ("mobile/android/android-components/components/feature/tabs/src/main/java/mozilla/components/feature/tabs/"
     "WindowFeature.kt", r"contextId = state\.contextId", True,
     "окна, открытые сайтом, остаются в контейнере"),
    (f"{SRC}/tabstray/ui/tabitems/TabGridTabItem.kt", r"RufoxContainerStripe\(tabId = tab\.id\)", True,
     "карточка вкладки в контейнере помечена цветом"),
    (f"{SRC}/tabstray/ui/tabitems/TabGridTabItem.kt", r"RufoxContainerBadge\(container = container\)", True,
     "на карточке вкладки в контейнере есть значок с иконкой"),
    (f"{SRC}/tabstray/ui/tabitems/TabListTabItem.kt", r"RufoxContainerLabel\(", True,
     "в списке вкладок у контейнера значок и название"),
    (f"{SRC}/settings/SettingsFragment.kt", r"actionSettingsFragmentToRufoxContainersFragment\(\)", True,
     "в «Приватность и защита» есть пункт «Контейнеры»"),
    (f"{SRC}/settings/rufox/RufoxContainersFragment.kt", r"clearDataForSessionContext\(container\.contextId\)", True,
     "данные контейнера можно очистить"),
    (f"{SRC}/settings/rufox/RufoxContainersFragment.kt", r'url\.startsWith\("https://", ignoreCase = true\)', True,
     "новая вкладка контейнера открывает как адрес только http(s), остальное ищется"),

    # Журнал отладки
    (f"{SRC}/debuglog/RufoxDebugLog.kt", r'prefs\.getBoolean\(PREFS_KEY_ENABLED, false\)', True,
     "журнал отладки по умолчанию выключен"),
    (f"{SRC}/debuglog/RufoxDebugLog.kt", r"fun redact\(", True,
     "адреса в журнале отладки обрезаются до сайта"),
    (f"{SRC}/FenixApplication.kt", r"RufoxDebugLog\.init\(", True,
     "журнал отладки подключён при старте"),
    (f"{SRC}/settings/SettingsFragment.kt", r"actionSettingsFragmentToRufoxDebugLogFragment\(\)", True,
     "в «Дополнительно» есть «Журнал отладки»"),

    # Перевод на странице
    (f"{SRC}/translations/RufoxTranslationProviders.kt", r"translate-pa\.googleapis\.com/v1/translateHtml", True,
     "Google переводит текст на самой странице, как в TWP"),
    (f"{SRC}/utils/Settings.kt", r'pref_key_rufox_translation_provider\),\s*default = "google"', True,
     "по умолчанию переводит Google"),
    (f"{SRC}/translations/RufoxTranslationProviders.kt", r"translate\.yandex\.net/api/v1/tr\.json/translate", True,
     "Яндекс тоже переводит на самой странице"),
    ("mobile/android/fenix/app/src/main/assets/extensions/translate/manifest.json", r'"geckoViewAddons"', True,
     "переводчику разрешено говорить с приложением (без geckoViewAddons connectNative молчит)"),
    ("mobile/android/fenix/app/src/main/assets/extensions/cookies/manifest.json", r'"geckoViewAddons"', True,
     "менеджеру cookie разрешено говорить с приложением"),

    # Настройки, меню и вкладки (пакет 7)
    (f"{SRC}/utils/Settings.kt", r"val aiControlsFeatureFlagEnabled: Boolean\s*get\(\) = false", True,
     "«Управление ИИ» не показывается никогда"),
    (f"{SRC}/utils/Settings.kt", r"val shakeToSummarizeFeatureFlagEnabled: Boolean\s*get\(\) = false", True,
     "пересказ страниц через сервер Mozilla выключен навсегда"),
    (f"{SRC}/utils/Settings.kt", r"val listenToPageFeatureFlagEnabled: Boolean\s*get\(\) = false", True,
     "прослушивание страниц (функция ИИ) выключено навсегда"),
    (f"{SRC}/settings/SettingsFragment.kt", r"actionSettingsFragmentToRufoxGeneralSettingsFragment\(\)", True,
     "в настройках есть «Общие» с языком и переводчиком"),
    (f"{SRC}/settings/CustomizationFragment.kt", r"actionCustomizationFragmentToTabsSettingsFragment\(\)", True,
     "«Вкладки» и «Домашняя страница» лежат в «Персонализации»"),
    (f"{SRC}/HomeActivity.kt", r"registerFragmentLifecycleCallbacks\(RufoxPreferenceStyle, true\)", True,
     "экраны настроек оформлены карточками M3E"),
    (f"{SRC}/components/menu/configuration/BrowserMenuConfiguration.kt", r"MenuSectionConfiguration\(GROUP_4_ID, Grid, tiles\)", True,
     "плитки меню выбирает пользователь"),
    (f"{SRC}/components/menu/compose/customize/CustomizeMenuFragment.kt", r"RufoxMenuEditorContent\(", True,
     "в «Настройке меню» есть редактор плиток"),
    (f"{SRC}/components/menu/compose/customize/RufoxMenuEditor.kt", r"RufoxMenuTilesEditor\(", True,
     "редактор меню показывает плитки"),
    (f"{SRC}/components/menu/MenuFragment.kt", r"RufoxMenuSiteCard\(", True,
     "в меню есть карточка сайта с копированием ссылки"),
    (f"{SRC}/components/menu/configuration/BrowserMenuConfiguration.kt", r'"dark" to SiteDarkMode', True,
     "переключатель тёмной темы можно вернуть через редактор меню"),
    (f"{SRC}/utils/Settings.kt", r'pref_key_tab_groups_strip\),\s*default = \{ true \}', True,
     "вкладки группы видны иконками, как в Chrome"),
    (f"{SRC}/tabgroups/strip/redux/TabGroupsStripMiddleware.kt", r"CloseTabClicked -> closeTab\(action\.tabId\)", True,
     "в полосе группы крестик закрывает текущую вкладку вместо пустой стрелки"),
    ("mobile/android/fenix/app/proguard-rules.pro", r"extends com\.google\.protobuf\.GeneratedMessageLite", True,
     "R8 не вырезает поля protobuf: настройка меню сохраняется"),
    ("mobile/android/fenix/app/src/main/assets/extensions/translate/content.js", r"function enableSwipe\(", True,
     "окно переводчика внизу и смахивается"),
    (f"{SRC}/components/toolbar/BrowserToolbarMiddleware.kt", r"ToolbarActionConfig\(ToolbarAction\.RufoxTranslate\)", True,
     "в адресной строке кнопка «Перевод» вместо режима чтения"),
    (f"{SRC}/components/toolbar/BrowserToolbarMiddleware.kt", r"ToolbarActionConfig\(ToolbarAction\.ReaderMode\)|ToolbarAction\.ReaderMode\s*$", False,
     "кнопки режима чтения в адресной строке нет"),
    (f"{SRC}/translations/RufoxTranslationProviders.kt", r"translate\.google\.com/translate|addTab\(", False,
     "перевод больше не открывает вкладку переводчика"),
    ("mobile/android/fenix/app/src/main/assets/extensions/translate/content.js", r"innerHTML|insertAdjacentHTML|outerHTML", False,
     "перевод вставляется только как текст, не как разметка"),
    (f"{SRC}/translations/RufoxTranslationProviders.kt", r"cookiePolicy = Request\.CookiePolicy\.OMIT", True,
     "запросы к переводчикам идут без cookie"),

    # Библиотеки Google
    ("mobile/android/fenix/app/build.gradle",
     r"lib-push-firebase|lib-installation-blockstore|lib-integrity-googleplay|libs\.installreferrer|libs\.play\.review", False,
     "в сборке нет Firebase, Block Store, Play Integrity, Install Referrer и Play Review"),
    ("mobile/android/android-components/components/feature/ipprotection/build.gradle", r"lib-integrity-googleplay", False,
     "IP-защита не тянет Play Integrity"),

    # О Rufox
    (f"{SRC}/settings/about/AboutFragment.kt", r"RufoxAboutScreen\(", True,
     "экран «О Rufox» в новом оформлении"),
    (f"{SRC}/settings/about/RufoxAbout.kt", r"SUPPORT|PRIVACY_NOTICE|WHATS_NEW", False,
     "на экране «О Rufox» нет ссылок на сайты Mozilla"),

    # Секретные настройки
    ("mobile/android/fenix/app/src/main/res/xml/secret_settings_preferences.xml",
     r"pref_key_(custom_glean_server_url|nimbus_use_preview|enable_address_sync|microsurvey_feature_enabled|enable_uninstall_survey|enable_fxsuggest|enable_sync_decoupling|terms_accepted)", False,
     "в секретных настройках нет пунктов слежки, синхронизации и аналитики"),

    # Cookie
    (f"{SRC}/settings/SettingsFragment.kt", r"actionSettingsFragmentToRufoxCookiesFragment\(\)", True,
     "в «Приватность и защита» есть менеджер cookie"),
    ("mobile/android/fenix/app/src/main/assets/extensions/cookies/manifest.json", r'"content_scripts"', False,
     "расширение менеджера cookie не встраивается в страницы"),
    ("mobile/android/fenix/app/src/main/assets/extensions/cookies/background.js", r"!/\^\\\.\?\[a-z0-9\.-\]\+\$/i\.test", True,
     "расширение проверяет домен cookie перед удалением"),
    (f"{SRC}/settings/rufox/RufoxCookiesFragment.kt", r"manager\.stop\(\)", True,
     "расширение менеджера cookie удаляется при выходе с экрана"),

    # User-Agent убран в пятой пачке
    (f"{SRC}/HomeActivity.kt", r'clearBrowserUserPref\("general\.useragent\.override"', True,
     "подмена User-Agent убрана, старое значение стирается при запуске"),

    (f"{SRC}/home/HomeFragment.kt", r"savedInstanceState != null && requireComponents\.appStore\.state\.searchState\.isSearchActive", True,
     "после пересоздания экрана зависший поиск сбрасывается, панель откликается"),
    (f"{SRC}/home/toolbar/BrowserToolbarMiddleware.kt", r"delay\(MENU_CLOSE_DELAY_MS\)\s*RufoxWindowFocus\.awaitFocus\(uiContext, MENU_FOCUS_TIMEOUT_MS\)\s*browsingModeManager\.mode = browsingMode\s*\}\s*return", True,
     "«Новая инкогнито» из меню счётчика на главной переключает режим, когда меню отдало фокус"),
    (f"{SRC}/components/toolbar/BrowserToolbarMiddleware.kt", r"RufoxWindowFocus\.awaitFocus\(uiContext, MENU_FOCUS_TIMEOUT_MS\)", True,
     "«Новая инкогнито» на странице сайта ждёт, пока меню отдаст фокус"),
    (f"{SRC}/HomeActivity.kt", r"RufoxWindowFocus\.nudgeIfUnfocused\(this, \"нажатие\"\)", True,
     "окно без фокуса после пересоздания возвращает фокус при нажатии"),
    (f"{SRC}/HomeActivity.kt", r"RufoxWindowFocus\.nudgeIfUnfocused\(this, \"после пересоздания\"\)", True,
     "после пересоздания окно проверяет, что получило фокус"),
    (f"{SRC}/FenixApplication.kt", r"if \(isMainProcess\(\)\) \{\s*RufoxDebugLog\.init\(", True,
     "журнал отладки пишется только из основного процесса"),

    # Домашняя страница
    (f"{SRC}/home/HomeFragment.kt", r"RufoxHome\(\s*interactor = sessionControlInteractor", True,
     "в обычном режиме открывается домашняя страница Rufox"),
    (f"{SRC}/home/HomeFragment.kt", r"RufoxHomeBackground\(searchActive = isSearchActive\) \{ WallpaperBackground\(currentWallpaper\) \}", True,
     "свои обои рисуются вместо стандартных"),
    ("mobile/android/fenix/app/src/main/res/navigation/nav_graph.xml",
     r'android:name="org\.mozilla\.fenix\.home\.rufox\.RufoxHomeSettingsFragment"', True,
     "«Главная страница» в настройках — параметры главной Rufox"),
    (f"{SRC}/home/rufox/RufoxShortcuts.kt", r"takeIf \{ isWebUrl\(it\)", True,
     "ярлык открывает только http и https"),
    (f"{SRC}/home/rufox/RufoxHomePrefs.kt", r"bitmap\.compress\(Bitmap\.CompressFormat\.JPEG", True,
     "обои пересохраняются, метаданные исходного файла не остаются"),
    (f"{SRC}/home/rufox/RufoxHome.kt", r"WindowInsets\.isImeVisible", True,
     "при открытой клавиатуре главная размывается"),
    (f"{SRC}/home/HomeFragment.kt", r"LocalRufoxSearchOverWallpaper provides true", True,
     "при поиске главная не закрывается серым фоном, она размыта под подсказками"),
    (f"{SRC}/browser/BaseBrowserFragment.kt", r"RufoxPageBackdrop\.capture\(", True,
     "при поиске со страницы сайта под подсказками размытый снимок страницы"),
    (f"{SRC}/session/PrivateNotificationService.kt", r"R\.drawable\.rufox_ic_incognito_24", True,
     "в уведомлении инкогнито своя иконка"),
    (f"{SRC}/tabstray/ui/tabstray/TabsTray.kt", r"blurHeight = blurHeight", True,
     "размытие в разделе вкладок только под плавающей панелью"),
    ("mobile/android/fenix/app/src/main/res/xml/customization_preferences.xml", r"pref_key_rufox_dark_mode", True,
     "«Тёмная тема сайтов» в разделе «Персонализация»"),
    (f"{SRC}/home/rufox/RufoxHome.kt", r"bing\.com", False,
     "главная не обращается к Bing"),
    (f"{SRC}/home/rufox/RufoxHomePrefs.kt", r"forgetBing\(context\)", True,
     "фото Bing из третьей версии удаляется с устройства"),

    # Слежка в настройках Gecko
    ("mobile/android/app/geckoview-prefs.js", r'pref\("toolkit\.telemetry\.enabled", false\);', True,
     "телеметрия Gecko выключена"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("network\.connectivity-service\.enabled", false\);', True,
     "нет проверок связи через firefox-portal-detection.com"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("extensions\.getAddons\.cache\.enabled", true\)', False,
     "список дополнений не уходит в AMO каждый день"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("extensions\.systemAddon\.update\.enabled", true\)', False,
     "нет пинга системных дополнений в aus5"),
    ("mobile/android/app/geckoview-prefs.js", r'pref\("browser\.safebrowsing\.downloads\.remote\.enabled", false\);',
     True, "сведения о загрузках не уходят в Google"),

    # Исходный код страницы
    (f"{SRC}/components/menu/configuration/BrowserMenuConfiguration.kt", r'"source" to ViewSource', True,
     "в меню есть «Исходный код страницы»"),

    # Провайдеры перевода
    (f"{SRC}/translations/settings/TranslationSettings.kt", r"ProviderSection\(state\.provider,\s*onSelectProvider\)", True,
     "в настройках перевода можно выбрать провайдера"),
    (f"{SRC}/components/menu/MenuItemProvidersFactory.kt", r"RufoxExternalTranslation\.from\(", True,
     "пункт «Перевести» учитывает выбранного провайдера"),

    # Тёмная тема сайтов
    (f"{SRC}/components/Core.kt", r"rufoxDarkMode\.apply\(it\)", True,
     "встроенный Dark Reader ставится или снимается по настройке"),
    (f"{FENIX}/src/main/assets/extensions/darkreader/manifest.json", r'"id": "darkreader@rufox"', True,
     "встроенный Dark Reader со своим id"),
    (f"{FENIX}/src/main/assets/extensions/darkreader/background/index.js", r"connectNative", True,
     "Dark Reader собран с мостом Rufox"),
    (f"{FENIX}/src/main/assets/extensions/darkreader/background/index.js", r"setUninstallURL", False,
     "Dark Reader не открывает страницы при установке и удалении"),

    # about:config
    (f"{SRC}/settings/SettingsFragment.kt", r"actionSettingsFragmentToRufoxGeckoPrefsFragment\(\)", True,
     "пункт about:config открывает экран параметров"),
]

REMOVED_FILE = f"{SRC}/settings/RufoxRemovedPreferences.kt"
REMOVED_KEYS = {
    "pref_key_sign_in", "pref_key_account_category", "pref_key_account", "pref_key_account_auth_error",
    "pref_key_sync_debug", "pref_key_ai_controls", "pref_key_data_choices", "pref_key_firefox_labs",
    "pref_key_remote_improvements", "pref_key_rate", "pref_key_email_masks",
    "pref_key_ip_protection_settings", "pref_key_page_summaries",
    "pref_key_passwords", "pref_key_credit_cards",
}

# Убранные пункты с других экранов настроек (не preferences.xml).
OTHER_SCREEN_REMOVED_KEYS = {"pref_key_app_icon"}

# Пункты главного экрана настроек Firefox 161, которые остаются в Rufox.
KNOWN_SETTINGS = {
    "pref_key_search_settings", "pref_key_tabs", "pref_key_home", "pref_key_customize",
    "pref_key_accessibility", "pref_key_language",
    "pref_key_translation", "pref_key_import_bookmarks",
    "pref_key_make_default_browser", "pref_key_privacy_security_category", "pref_key_private_browsing",
    "pref_key_https_only_settings", "pref_key_doh_settings", "pref_key_tracking_protection_settings",
    "pref_key_site_permissions", "pref_key_delete_browsing_data",
    "pref_key_delete_browsing_data_on_quit_preference", "pref_key_notifications", "pref_key_advanced",
    "pref_key_addons", "pref_key_install_local_addon", "pref_key_override_amo_collection",
    "pref_key_link_sharing", "pref_key_open_links_in_apps", "pref_key_downloads", "pref_key_leakcanary",
    "pref_key_remote_debugging", "pref_key_enable_gecko_logs", "pref_key_local_network_access",
    "pref_key_about", "pref_key_debug_settings", "pref_key_nimbus_experiments", "pref_key_start_profiler",
}
# Пункты, которые Rufox добавляет сам.
RUFOX_SETTINGS: set[str] = {"pref_key_rufox_gecko_prefs", "pref_key_rufox_dark_mode", "pref_key_rufox_ministry_certs",
                         "pref_key_rufox_containers",
                         "pref_key_rufox_cookies",
                         "pref_key_rufox_data_transfer",
                         "pref_key_rufox_debug_log",
                         "pref_key_rufox_general"}


def main() -> int:
    problems: list[str] = []

    for rel, pattern, must_match, meaning in INVARIANTS:
        path = TREE / rel
        if not path.exists():
            problems.append(f"{rel}: файла больше нет, проверьте «{meaning}»")
            continue
        found = re.search(pattern, path.read_text(encoding="utf-8")) is not None
        if found != must_match:
            problems.append(f"{rel}: нарушено «{meaning}»")

    removed_src = (TREE / REMOVED_FILE).read_text(encoding="utf-8")
    listed = set(re.findall(r"R\.string\.(pref_key_\w+)", removed_src))
    if listed != REMOVED_KEYS | OTHER_SCREEN_REMOVED_KEYS:
        problems.append(f"{REMOVED_FILE}: список убранных пунктов разошёлся со скриптом: "
                        f"{sorted(listed ^ (REMOVED_KEYS | OTHER_SCREEN_REMOVED_KEYS))}")

    prefs = (TREE / f"{FENIX}/src/main/res/xml/preferences.xml").read_text(encoding="utf-8")
    keys = set(re.findall(r'android:key="@string/(pref_key_\w+)"', prefs))
    for key in sorted(REMOVED_KEYS - keys):
        problems.append(f"preferences.xml: пропал пункт {key}; проверьте, не переехал ли он под другим ключом")
    new = keys - KNOWN_SETTINGS - REMOVED_KEYS - RUFOX_SETTINGS
    for key in sorted(new):
        problems.append(f"preferences.xml: новый пункт настроек {key}. Если он про аккаунт, синхронизацию, "
                        "сбор данных, эксперименты или ИИ — добавьте его в RufoxRemovedPreferences.kt, "
                        "иначе — в KNOWN_SETTINGS этого скрипта")

    for name in ("russian_trusted_root_ca", "russian_trusted_sub_ca", "russian_trusted_sub_ca_2024"):
        bundled = TREE / f"{FENIX}/src/main/res/raw/rufox_{name}.pem"
        source = TREE / f"rurefox/certificates/{name}.pem"
        if not bundled.exists() or bundled.read_bytes() != source.read_bytes():
            problems.append(f"{bundled.relative_to(TREE)} не совпадает с rurefox/certificates/{name}.pem")

    gv_prefs = (TREE / "mobile/android/app/geckoview-prefs.js").read_text(encoding="utf-8")
    checks_src = (TREE / f"{SRC}/settings/rufox/RufoxGeckoPrefsCatalog.kt").read_text(encoding="utf-8")
    for name, value in re.findall(r'RufoxTrackingCheck\("([^"]+)", ([^)]+)\)', checks_src):
        expected = f'pref("{name}", {value});'
        if expected not in gv_prefs and f'pref("{name}", {value}); //' not in gv_prefs:
            problems.append(f"geckoview-prefs.js: нет {expected}, а экран «Проверка слежки» его ждёт")

    if problems:
        print("Проверка вырезанных функций Rufox не прошла:")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print(f"OK: {len(INVARIANTS)} правок на месте, новых пунктов настроек нет")
    return 0


if __name__ == "__main__":
    sys.exit(main())
