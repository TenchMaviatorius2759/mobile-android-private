package org.mozilla.fenix.translations

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.StringRes
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.action.TranslationsAction
import mozilla.components.browser.state.selector.findTabOrCustomTab
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.SessionState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.translate.LanguageSetting
import mozilla.components.concept.engine.translate.TranslationOperation
import mozilla.components.concept.engine.translate.initialFromLanguage
import mozilla.components.concept.engine.translate.initialToLanguage
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.concept.engine.webextension.WebExtension
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.MutableHeaders
import mozilla.components.concept.fetch.Request
import mozilla.components.support.base.log.logger.Logger
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.utils.Settings

enum class RufoxTranslationProvider(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val shortTitle: Int,
    @param:StringRes val description: Int,
    val maxTexts: Int,
    val maxChars: Int,
) {
    GOOGLE(
        "google",
        R.string.rufox_translation_provider_google,
        R.string.rufox_translate_provider_short_google,
        R.string.rufox_translation_provider_google_desc,
        maxTexts = 25,
        maxChars = 3000,
    ),
    YANDEX(
        "yandex",
        R.string.rufox_translation_provider_yandex,
        R.string.rufox_translate_provider_short_yandex,
        R.string.rufox_translation_provider_yandex_desc,
        maxTexts = 20,
        maxChars = 4000,
    ),
    FIREFOX(
        "firefox",
        R.string.rufox_translation_provider_firefox,
        R.string.rufox_translate_provider_short_firefox,
        R.string.rufox_translation_provider_firefox_desc,
        0,
        0,
    );

    companion object {
        fun fromId(id: String?): RufoxTranslationProvider =
            entries.firstOrNull { it.id == id } ?: GOOGLE
    }
}

enum class RufoxExternalTranslationPhase {
    TRANSLATING,
    TRANSLATED,
    ERROR,
}

data class RufoxExternalPageStatus(
    val url: String,
    val phase: RufoxExternalTranslationPhase,
    val provider: RufoxTranslationProvider,
    val targetLanguage: String,
    val error: String? = null,
)

internal class RufoxTranslationService(private val client: Client) {
    private var apiKey: String? = null
    private var apiKeyTime = 0L

    fun translate(
        provider: RufoxTranslationProvider,
        texts: List<String>,
        target: String,
    ): List<String> =
        when (provider) {
            RufoxTranslationProvider.GOOGLE -> google(texts, target)
            RufoxTranslationProvider.YANDEX -> yandex(texts, target)
            RufoxTranslationProvider.FIREFOX -> error("Firefox translates on the device")
        }

    private fun google(texts: List<String>, target: String): List<String> {
        val pieces = JSONArray(texts.map { "<pre>" + escapeHtml(it) + "</pre>" })
        val body =
            JSONArray().put(JSONArray().put(pieces).put("auto").put(target)).put("te").toString()
        val response =
            post(
                GOOGLE_TRANSLATE_URL,
                body,
                MutableHeaders(
                    "Content-Type" to "application/json+protobuf",
                    "X-goog-api-key" to googleKey(),
                    "User-Agent" to USER_AGENT,
                ),
            )
        return parseGoogle(JSONArray(response), texts.size)
    }

    private fun yandex(texts: List<String>, target: String): List<String> {
        val sid = UUID.randomUUID().toString().replace("-", "") + "-0-0"
        val url =
            "$YANDEX_TRANSLATE_URL?lang=${URLEncoder.encode(target, UTF_8)}&srv=android&sid=$sid&format=plain"
        val body = texts.joinToString("&") { "text=" + URLEncoder.encode(it, UTF_8) }
        val response =
            post(
                url,
                body,
                MutableHeaders(
                    "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                    "User-Agent" to YANDEX_USER_AGENT,
                ),
            )
        return parseYandex(JSONObject(response), texts.size)
    }

    @Synchronized
    private fun googleKey(): String {
        val now = SystemClock.elapsedRealtime()
        apiKey
            ?.takeIf { now - apiKeyTime < KEY_TTL_MS }
            ?.let {
                return it
            }
        val found = runCatching {
            val script = get(GOOGLE_KEY_SCRIPT_URL)
            KEY_PATTERN.find(script)?.groupValues?.get(1)
        }
            .getOrNull()
        val key = found ?: String(FALLBACK_KEY, Charsets.US_ASCII)
        apiKey = key
        apiKeyTime = now
        return key
    }

    private fun get(url: String): String {
        val request =
            Request(
                url = url,
                headers = MutableHeaders("User-Agent" to USER_AGENT),
                connectTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                readTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                cookiePolicy = Request.CookiePolicy.OMIT,
                private = true,
            )
        client.fetch(request).use { response ->
            check(response.status == HTTP_OK) { "HTTP ${response.status}" }
            return response.body.useStream { readLimited(it) }
        }
    }

    private fun post(url: String, body: String, headers: MutableHeaders): String {
        val request =
            Request(
                url = url,
                method = Request.Method.POST,
                headers = headers,
                body = Request.Body.fromString(body),
                connectTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                readTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                cookiePolicy = Request.CookiePolicy.OMIT,
                useCaches = false,
                private = true,
            )
        client.fetch(request).use { response ->
            if (response.status == HTTP_TOO_MANY_REQUESTS)
                error("too many requests, try again later")
            if (response.status == HTTP_FORBIDDEN) apiKey = null
            val text = response.body.useStream { readLimited(it) }
            check(response.status == HTTP_OK) { "HTTP ${response.status}" }
            return text
        }
    }

    private fun readLimited(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            check(out.size() + read <= MAX_RESPONSE_BYTES) { "response too large" }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val HTTP_OK = 200
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val TIMEOUT_S = 20L
        private const val BUFFER_SIZE = 16 * 1024
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val KEY_TTL_MS = 20 * 60 * 1000L
        private const val GOOGLE_TRANSLATE_URL =
            "https://translate-pa.googleapis.com/v1/translateHtml"
        private const val YANDEX_TRANSLATE_URL =
            "https://translate.yandex.net/api/v1/tr.json/translate"
        private const val YANDEX_USER_AGENT = "ru.yandex.translate/24.10.1 (Android 14)"
        private const val UTF_8 = "UTF-8"
        private const val GOOGLE_KEY_SCRIPT_URL =
            "https://translate.googleapis.com/_/translate_http/_/js/k=translate_http.tr.en_US.YusFYy3P_ro.O/" +
                "am=AAg/d=1/exm=el_conf/ed=1/rs=AN8SPfq1Hb8iJRleQqQc8zhdzXmF9E56eQ/m=el_main"
        private const val USER_AGENT =
            "Mozilla/5.0 (Android 14; Mobile; rv:140.0) Gecko/140.0 Firefox/140.0"
        private val KEY_PATTERN =
            Regex("""['"]x-goog-api-key['"]\s*:\s*['"](\w{39})['"]""", RegexOption.IGNORE_CASE)

        private val FALLBACK_KEY =
            byteArrayOf(
                65,
                73,
                122,
                97,
                83,
                121,
                65,
                84,
                66,
                88,
                97,
                106,
                118,
                122,
                81,
                76,
                84,
                68,
                72,
                69,
                81,
                98,
                99,
                112,
                113,
                48,
                73,
                104,
                101,
                48,
                118,
                87,
                68,
                72,
                109,
                79,
                53,
                50,
                48,
            )
        private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);")
        private val LEFTOVER_TAG = Regex("</?(?:a|b|i|pre)(?:\\s[^>]*)?>")

        internal fun escapeHtml(text: String): String =
            text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;")

        internal fun unescapeHtml(text: String): String =
            ENTITY.replace(text) { match ->
                when (val name = match.groupValues[1]) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> "\u00a0"
                    else -> {
                        val code =
                            if (name.startsWith("#x")) name.substring(2).toIntOrNull(16)
                            else name.substring(1).toIntOrNull()
                        code
                            ?.takeIf { Character.isValidCodePoint(it) }
                            ?.let { String(Character.toChars(it)) } ?: match.value
                    }
                }
            }

        internal fun cleanGooglePiece(piece: String): String {
            var result = piece
            if (result.contains("<pre")) {
                result = result.replace("</pre>", "")
                result = result.substring(result.indexOf('>') + 1)
            }
            val sentences = mutableListOf<String>()
            var index = 0
            while (true) {
                val start = result.indexOf("<b>", index)
                if (start == -1) break
                val end = result.indexOf("<i>", start)
                if (end == -1) {
                    sentences.add(result.substring(start + 3))
                    break
                }
                sentences.add(result.substring(start + 3, end))
                index = end
            }
            if (sentences.isNotEmpty()) result = sentences.joinToString(" ")
            return unescapeHtml(LEFTOVER_TAG.replace(result, ""))
        }

        internal fun parseYandex(json: JSONObject, expected: Int): List<String> {
            val code = json.optInt("code", 0)
            check(code == HTTP_OK) {
                "Yandex: ${json.optString("message").ifEmpty { "code $code" }}"
            }
            val array = json.optJSONArray("text") ?: error("Yandex sent no translations")
            check(array.length() == expected) {
                "Yandex returned ${array.length()} of $expected pieces"
            }
            return List(expected) { array.optString(it) }
        }

        internal fun parseGoogle(array: JSONArray, expected: Int): List<String> {
            val translations = array.optJSONArray(0) ?: error("Google sent no translations")
            check(translations.length() == expected) {
                "Google returned ${translations.length()} of $expected pieces"
            }
            return List(expected) { cleanGooglePiece(translations.optString(it)) }
        }
    }
}

class RufoxPageTranslator(
    private val context: Context,
    private val settings: Settings,
    client: Client,
) {
    private val logger = Logger("RufoxPageTranslator")
    private val service = RufoxTranslationService(client)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine: Engine? = null
    private var port: Port? = null
    private var pendingCommand: JSONObject? = null
    private var pendingCommandAt = 0L

    private val _pageLanguages = MutableStateFlow<Map<String, String>>(emptyMap())
    val pageLanguages: StateFlow<Map<String, String>> = _pageLanguages

    private val _externalStatus = MutableStateFlow<RufoxExternalPageStatus?>(null)
    val externalStatus: StateFlow<RufoxExternalPageStatus?> = _externalStatus

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    val neverTranslated: Set<String>
        get() = settings.rufoxTranslateNeverHosts

    val targetLanguagePreference: String
        get() = settings.rufoxTranslateTargetLanguage

    fun effectiveTargetLanguage(): String =
        translationLanguageCode(settings.rufoxTranslateTargetLanguage)
            ?: translationLanguageCode(Locale.getDefault().language)
            ?: "en"

    fun setTargetLanguage(code: String) {
        val normalized = if (code.isBlank()) "" else (translationLanguageCode(code) ?: return)
        if (normalized == settings.rufoxTranslateTargetLanguage) return
        settings.rufoxTranslateTargetLanguage = normalized
        _changes.update { it + 1 }
    }

    fun externalStatusFor(url: String?): RufoxExternalPageStatus? {
        if (url.isNullOrEmpty()) return null
        return _externalStatus.value?.takeIf { it.url == url }
    }

    fun isExternalActiveFor(url: String?): Boolean {
        val status = externalStatusFor(url) ?: return false
        return status.phase == RufoxExternalTranslationPhase.TRANSLATING ||
            status.phase == RufoxExternalTranslationPhase.TRANSLATED
    }

    fun clearExternalStatus() {
        _externalStatus.value = null
    }

    fun isNeverTranslated(url: String?, nativeSites: List<String> = emptyList()): Boolean {
        val host = hostOf(url) ?: return false
        return neverTranslated.any { host == it || host.endsWith(".$it") } ||
            nativeSites.any { hostOf(it) == host }
    }

    fun setNeverTranslate(url: String?, never: Boolean): Boolean {
        val host = hostOf(url) ?: return false
        val current = neverTranslated
        if (never && host !in current && current.size >= MAX_NEVER_HOSTS) return false
        val updated =
            if (never) current + host
            else current.filterNot { host == it || host.endsWith(".$it") }.toSet()
        if (updated == current) return true
        settings.rufoxTranslateNeverHosts = updated
        engine?.let { activeEngine ->
            (updated - current).forEach { syncNativeSite(activeEngine, it, true) }
            (current - updated).forEach { syncNativeSite(activeEngine, it, false) }
        }
        _changes.update { it + 1 }
        return true
    }

    val neverTranslatedLanguages: Set<String>
        get() = settings.rufoxTranslateNeverLanguages

    fun setNeverTranslateLanguage(language: String, never: Boolean) {
        setTranslationLanguagePolicy(
            language,
            if (never) LanguageSetting.NEVER else LanguageSetting.OFFER,
        )
    }

    internal fun setTranslationLanguagePolicy(language: String, setting: LanguageSetting) {
        val code = translationLanguageCode(language) ?: return
        val current = neverTranslatedLanguages
        val updated = if (setting == LanguageSetting.NEVER) current + code else current - code
        if (updated != current) {
            settings.rufoxTranslateNeverLanguages = updated
            _changes.update { it + 1 }
        }
        context.components.core.store.dispatch(
            TranslationsAction.UpdateLanguageSettingsAction(languageCode = code, setting = setting)
        )
    }

    internal fun isExcludedLanguage(language: String?): Boolean =
        isTranslationLanguageExcluded(language, neverTranslatedLanguages)

    private fun syncNativeSite(engine: Engine, host: String, never: Boolean) {
        for (scheme in listOf("https", "http")) {
            for (name in listOf(host, "www.$host")) {
                engine.setNeverTranslateSpecifiedSite(
                    origin = "$scheme://$name",
                    setting = never,
                    onSuccess = {},
                    onError = { logger.warn("Could not sync on-device translation site", it) },
                )
            }
        }
    }

    private fun initializeLanguageExceptions(engine: Engine) {
        if (settings.rufoxTranslationLanguageExceptionsMigrated) return
        engine.getLanguageSettings(
            onSuccess = { existing ->
                if (!settings.rufoxTranslationLanguageExceptionsMigrated) {
                    val legacy =
                        existing
                            .filterValues { it == LanguageSetting.NEVER }
                            .keys
                            .mapNotNull(::translationLanguageCode)
                    settings.rufoxTranslateNeverLanguages = neverTranslatedLanguages + legacy
                    settings.rufoxTranslationLanguageExceptionsMigrated = true
                    _changes.update { it + 1 }
                }
            },
            onError = { logger.warn("Could not migrate translation language exceptions", it) },
        )
    }

    fun showOptions(
        context: Context,
        url: String?,
        browserStore: BrowserStore? = null,
        tabId: String? = null,
        onOpenSettings: (() -> Unit)? = null,
    ) {
        RufoxTranslateSheetDialog.show(
            context = context,
            translator = this,
            browserStore = browserStore ?: context.components.core.store,
            url = url,
            tabId = tabId,
            onOpenSettings = onOpenSettings,
        )
    }

    fun setProvider(newProvider: RufoxTranslationProvider) {
        if (newProvider == provider) return
        val activePort = port
        val hadExternal = _externalStatus.value != null
        settings.rufoxTranslationProvider = newProvider.id
        if (newProvider == RufoxTranslationProvider.FIREFOX) {
            pendingCommand = null
            _externalStatus.value = null
            if (hadExternal && activePort != null) {
                activePort.postMessage(JSONObject().put("cmd", "restore"))
                scope.launch {
                    delay(UNINSTALL_AFTER_RESTORE_DELAY_MS)
                    withContext(Dispatchers.Main) {
                        if (provider == RufoxTranslationProvider.FIREFOX) {
                            engine?.let { uninstall(it) }
                        }
                    }
                }
            } else {
                engine?.let { apply(it) }
            }
        } else {
            engine?.let { apply(it) }
        }
        _changes.update { it + 1 }
    }

    fun hostOf(url: String?): String? =
        url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?.let { runCatching { java.net.URI(it).host }.getOrNull() }
            ?.lowercase()
            ?.removePrefix("www.")
            ?.takeIf { host ->
                host.length <= 253 && host.split('.').all { HOST_LABEL.matches(it) }
            }

    private val handler =
        object : MessageHandler {
            override fun onPortConnected(port: Port) {
                this@RufoxPageTranslator.port = port
                val queued = pendingCommand
                if (queued != null && SystemClock.elapsedRealtime() - pendingCommandAt <= PENDING_COMMAND_TTL_MS) {
                    pendingCommand = null
                    port.postMessage(queued)
                } else {
                    pendingCommand = null
                }
            }

            override fun onPortDisconnected(port: Port) {
                if (this@RufoxPageTranslator.port == port) this@RufoxPageTranslator.port = null
            }

            override fun onPortMessage(message: Any, port: Port) {
                val json = message as? JSONObject ?: return
                when (json.optString("cmd")) {
                    "tr" -> scope.launch { answer(json, port) }
                    "lang" -> rememberLanguage(json.optString("url"), json.optString("lang"))
                    "status" -> handleStatusMessage(json)
                    "error" -> {
                        val url = json.optString("url")
                        val err = json.optString("error")
                        logger.warn("Page translation failed: $err")
                        if (url.isNotEmpty() && _externalStatus.value?.url == url) {
                            _externalStatus.value =
                                RufoxExternalPageStatus(
                                    url = url,
                                    phase = RufoxExternalTranslationPhase.ERROR,
                                    provider = provider,
                                    targetLanguage = effectiveTargetLanguage(),
                                    error = err,
                                )
                        }
                    }
                }
            }
        }

    private fun handleStatusMessage(json: JSONObject) {
        val url = json.optString("url")
        if (url.isEmpty() || url.length > MAX_URL_LENGTH) return
        when (json.optString("state")) {
            "translating" ->
                _externalStatus.value =
                    RufoxExternalPageStatus(
                        url = url,
                        phase = RufoxExternalTranslationPhase.TRANSLATING,
                        provider = provider,
                        targetLanguage = effectiveTargetLanguage(),
                    )
            "translated" ->
                _externalStatus.value =
                    RufoxExternalPageStatus(
                        url = url,
                        phase = RufoxExternalTranslationPhase.TRANSLATED,
                        provider = provider,
                        targetLanguage = effectiveTargetLanguage(),
                    )
            "error" ->
                _externalStatus.value =
                    RufoxExternalPageStatus(
                        url = url,
                        phase = RufoxExternalTranslationPhase.ERROR,
                        provider = provider,
                        targetLanguage = effectiveTargetLanguage(),
                        error = json.optString("error").ifEmpty { null },
                    )
            "original" ->
                if (_externalStatus.value?.url == url) {
                    _externalStatus.value = null
                }
        }
    }

    val provider: RufoxTranslationProvider
        get() = RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider)

    fun apply(engine: Engine) {
        if (this.engine !== engine) {
            this.engine = engine
            initializeLanguageExceptions(engine)
            if (!settings.rufoxTranslationSiteExceptionsMigrated) {
                neverTranslated.forEach { syncNativeSite(engine, it, true) }
                settings.rufoxTranslationSiteExceptionsMigrated = true
            }
        }
        if (provider == RufoxTranslationProvider.FIREFOX) uninstall(engine) else install(engine)
    }

    fun canTranslate(url: String?): Boolean =
        provider != RufoxTranslationProvider.FIREFOX &&
            url != null &&
            (url.startsWith("https://") || url.startsWith("http://"))

    fun isWebPage(url: String?): Boolean =
        url != null && (url.startsWith("https://") || url.startsWith("http://"))

    fun shouldOffer(url: String?, nativeSites: List<String> = emptyList()): Boolean {
        if (!canTranslate(url) || isNeverTranslated(url, nativeSites)) return false
        val detected = _pageLanguages.value[url]
        if (detected == "mul") return true
        val language = translationLanguageCode(detected) ?: return false
        return language != effectiveTargetLanguage() && !isExcludedLanguage(language)
    }

    fun toggleLocal(browserStore: BrowserStore, tabId: String? = null): Boolean {
        val state = browserStore.state
        val tab = tabId?.let { state.findTabOrCustomTab(it) } ?: state.selectedTab ?: return false
        if (tab.translationsState.isTranslated || tab.translationsState.isTranslateProcessing) {
            browserStore.dispatch(TranslationsAction.TranslateRestoreAction(tabId = tab.id))
            return true
        }
        return translateLocal(browserStore, tab.id)
    }

    fun translateLocal(browserStore: BrowserStore, tabId: String? = null): Boolean {
        val state = browserStore.state
        val tab = tabId?.let { state.findTabOrCustomTab(it) } ?: state.selectedTab ?: return false
        val engineState = tab.translationsState.translationEngineState
        val supported = state.translationEngine.supportedLanguages
        if (supported == null) {
            browserStore.dispatch(
                TranslationsAction.OperationRequestedAction(
                    tabId = tab.id,
                    operation = TranslationOperation.FETCH_SUPPORTED_LANGUAGES,
                )
            )
        }
        val toLanguages = supported?.toLanguages
        val fromLanguages = supported?.fromLanguages
        val explicitTarget = translationLanguageCode(settings.rufoxTranslateTargetLanguage)
        val preferredTarget = effectiveTargetLanguage()
        val toCode =
            explicitTarget?.takeIf { code -> toLanguages == null || toLanguages.any { it.code == code } }
                ?: engineState?.initialToLanguage(toLanguages)?.code
                ?: preferredTarget.takeIf { code -> toLanguages == null || toLanguages.any { it.code == code } }
                ?: engineState?.detectedLanguages?.userPreferredLangTag
                ?: preferredTarget
        val fromCode =
            engineState?.initialFromLanguage(fromLanguages)?.code?.takeUnless { it == toCode }
                ?: engineState?.detectedLanguages?.documentLangTag
                    ?.let(::translationLanguageCode)
                    ?.takeUnless { it == toCode }
                    ?.takeIf { code -> fromLanguages == null || fromLanguages.any { it.code == code } }
                ?: fromLanguages?.firstOrNull { it.code == "en" && it.code != toCode }?.code
                ?: fromLanguages?.firstOrNull { it.code != toCode }?.code
        if (fromCode != null && fromCode != toCode) {
            browserStore.dispatch(
                TranslationsAction.TranslateAction(
                    tabId = tab.id,
                    fromLanguage = fromCode,
                    toLanguage = toCode,
                    options = null,
                )
            )
            return true
        }
        val messageRes =
            if (supported == null) R.string.rufox_translate_not_ready else R.string.rufox_translate_failed
        Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
        return false
    }

    fun applyAndTranslate(
        browserStore: BrowserStore,
        newProvider: RufoxTranslationProvider,
        newTargetLanguage: String,
        tabId: String? = null,
    ) {
        val tab = tabId?.let { browserStore.state.findTabOrCustomTab(it) } ?: browserStore.state.selectedTab
        val tabUrl = tab?.content?.url
        val wasLocalActive =
            tab?.translationsState?.isTranslated == true || tab?.translationsState?.isTranslateProcessing == true
        setTargetLanguage(newTargetLanguage)
        val providerChanged = newProvider != provider
        if (providerChanged) {
            if (newProvider != RufoxTranslationProvider.FIREFOX && wasLocalActive && tab != null) {
                browserStore.dispatch(TranslationsAction.TranslateRestoreAction(tabId = tab.id))
            }
            setProvider(newProvider)
        }
        if (newProvider == RufoxTranslationProvider.FIREFOX) {
            if (providerChanged) {
                scope.launch {
                    delay(SWITCH_TO_LOCAL_DELAY_MS)
                    withContext(Dispatchers.Main) { translateLocal(browserStore, tab?.id) }
                }
            } else {
                translateLocal(browserStore, tab?.id)
            }
        } else if (wasLocalActive && providerChanged) {
            scope.launch {
                delay(SWITCH_FROM_LOCAL_DELAY_MS)
                withContext(Dispatchers.Main) { translateExternal(tabUrl) }
            }
        } else {
            translateExternal(tabUrl)
        }
    }

    fun restoreCurrent(browserStore: BrowserStore, tabId: String? = null) {
        val tab = tabId?.let { browserStore.state.findTabOrCustomTab(it) } ?: browserStore.state.selectedTab
        if (tab != null && (tab.translationsState.isTranslated || tab.translationsState.isTranslateProcessing)) {
            browserStore.dispatch(TranslationsAction.TranslateRestoreAction(tabId = tab.id))
        }
        restoreExternal()
    }

    private fun rememberLanguage(url: String, language: String) {
        if (url.isEmpty() || url.length > MAX_URL_LENGTH || !LANGUAGE_CODE.matches(language)) return
        _pageLanguages.update { languages ->
            val updated = LinkedHashMap(languages)
            updated.remove(url)
            updated[url] = language
            while (updated.size > MAX_REMEMBERED_PAGES) updated.remove(updated.keys.first())
            updated
        }
    }

    private fun buildExternalPayload(cmd: String, current: RufoxTranslationProvider): JSONObject =
        JSONObject()
            .put("cmd", cmd)
            .put(
                "limits",
                JSONObject().put("texts", current.maxTexts).put("chars", current.maxChars),
            )

    fun toggle(url: String? = null) {
        val current = provider
        if (current == RufoxTranslationProvider.FIREFOX) return
        val payload = buildExternalPayload("toggle", current)
        val connected = port
        if (connected == null) {
            pendingCommand = payload
            pendingCommandAt = SystemClock.elapsedRealtime()
            engine?.let { apply(it) }
            if (!url.isNullOrEmpty()) {
                _externalStatus.value =
                    RufoxExternalPageStatus(
                        url = url,
                        phase = RufoxExternalTranslationPhase.TRANSLATING,
                        provider = current,
                        targetLanguage = effectiveTargetLanguage(),
                    )
            }
            return
        }
        connected.postMessage(payload)
    }

    fun translateExternal(url: String? = null) {
        val current = provider
        if (current == RufoxTranslationProvider.FIREFOX) return
        val payload = buildExternalPayload("translate", current)
        if (!url.isNullOrEmpty()) {
            _externalStatus.value =
                RufoxExternalPageStatus(
                    url = url,
                    phase = RufoxExternalTranslationPhase.TRANSLATING,
                    provider = current,
                    targetLanguage = effectiveTargetLanguage(),
                )
        }
        val connected = port
        if (connected == null) {
            pendingCommand = payload
            pendingCommandAt = SystemClock.elapsedRealtime()
            engine?.let { apply(it) }
            return
        }
        connected.postMessage(payload)
    }

    fun restoreExternal() {
        pendingCommand = null
        _externalStatus.value = null
        port?.postMessage(JSONObject().put("cmd", "restore"))
    }

    private suspend fun answer(request: JSONObject, port: Port) {
        val id = request.optInt("id")
        val array = request.optJSONArray("texts") ?: JSONArray()
        val texts = List(array.length()) { array.optString(it) }
        val reply = runCatching {
            service.translate(provider, texts, effectiveTargetLanguage())
        }
            .fold(
                onSuccess = {
                    JSONObject().put("id", id).put("ok", true).put("texts", JSONArray(it))
                },
                onFailure = {
                    logger.warn("Translation request failed", it)
                    JSONObject()
                        .put("id", id)
                        .put("ok", false)
                        .put("error", it.message ?: it.javaClass.simpleName)
                },
            )
        withContext(Dispatchers.Main) { port.postMessage(reply) }
    }

    private fun install(engine: Engine) {
        engine.installBuiltInWebExtension(
            id = EXTENSION_ID,
            url = EXTENSION_URL,
            onSuccess = { extension ->
                extension.registerBackgroundMessageHandler(NATIVE_APP, handler)
                engine.setAllowedInPrivateBrowsing(extension, true)
            },
            onError = { logger.error("Could not install the page translator", it) },
        )
    }

    private fun uninstall(engine: Engine) {
        port = null
        engine.listInstalledWebExtensions(
            onSuccess = { extensions: List<WebExtension> ->
                extensions
                    .firstOrNull { it.id == EXTENSION_ID }
                    ?.let { engine.uninstallWebExtension(it) }
            }
        )
    }

    companion object {
        private const val EXTENSION_ID = "translate@rufox"
        private const val EXTENSION_URL = "resource://android/assets/extensions/translate/"
        private const val NATIVE_APP = "rufox"
        private const val MAX_URL_LENGTH = 4096
        private const val MAX_REMEMBERED_PAGES = 64
        private const val MAX_NEVER_HOSTS = 500
        private const val PENDING_COMMAND_TTL_MS = 6000L
        private const val UNINSTALL_AFTER_RESTORE_DELAY_MS = 180L
        private const val SWITCH_TO_LOCAL_DELAY_MS = 180L
        private const val SWITCH_FROM_LOCAL_DELAY_MS = 400L
        private val HOST_LABEL = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
        private val LANGUAGE_CODE = Regex("[a-z]{2,3}")
    }
}

class RufoxExternalTranslation(private val translator: RufoxPageTranslator) {
    fun canTranslate(url: String?): Boolean = translator.canTranslate(url)

    fun open(session: SessionState) = translator.toggle(session.content.url)

    companion object {
        fun from(translator: RufoxPageTranslator): RufoxExternalTranslation? =
            translator
                .takeIf { it.provider != RufoxTranslationProvider.FIREFOX }
                ?.let { RufoxExternalTranslation(it) }
    }
}
