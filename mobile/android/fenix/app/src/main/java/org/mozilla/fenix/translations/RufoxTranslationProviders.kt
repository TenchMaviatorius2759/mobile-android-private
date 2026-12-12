/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.annotation.StringRes
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.action.TranslationsAction
import mozilla.components.browser.state.state.SessionState
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.translate.LanguageSetting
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

/**
 * Who translates pages. Firefox translates on the device and sends nothing anywhere. Google and
 * Yandex translate the page in place: its text, but not its address or cookies, goes to them.
 *
 * @property id Value stored in settings.
 * @property title Name shown to the user.
 * @property description What happens to the page with this provider.
 * @property maxTexts How many text pieces fit into one request.
 * @property maxChars How many characters fit into one request.
 */
enum class RufoxTranslationProvider(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val maxTexts: Int,
    val maxChars: Int,
) {
    GOOGLE(
        "google",
        R.string.rufox_translation_provider_google,
        R.string.rufox_translation_provider_google_desc,
        maxTexts = 25,
        maxChars = 3000,
    ),
    YANDEX(
        "yandex",
        R.string.rufox_translation_provider_yandex,
        R.string.rufox_translation_provider_yandex_desc,
        maxTexts = 20,
        maxChars = 4000,
    ),
    FIREFOX(
        "firefox",
        R.string.rufox_translation_provider_firefox,
        R.string.rufox_translation_provider_firefox_desc,
        0,
        0,
    );

    companion object {
        /** The provider stored under [id], falling back to Google. */
        fun fromId(id: String?): RufoxTranslationProvider =
            entries.firstOrNull { it.id == id } ?: GOOGLE
    }
}

/**
 * Requests to the translation services. Google is called the way the TWP (Translate Web Pages)
 * extension does it: the page translator endpoint with the key the Google page widget uses. Yandex
 * is called like its Android app, the way TranslateYou does it. No cookies are sent.
 */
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

        /** The key TWP falls back to when the widget script can't be read. */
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

        /**
         * Turns one translated piece back into plain text. Google wraps long texts sentence by
         * sentence as `<i>original</i> <b>translation</b>`; only the translations are kept.
         */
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

        /**
         * Yandex answers `{"code": 200, "lang": "en-ru", "text": [...]}`, one translation per
         * piece.
         */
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

        /** Google answers `[[translations…], [detected languages…]]`, one translation per piece. */
        internal fun parseGoogle(array: JSONArray, expected: Int): List<String> {
            val translations = array.optJSONArray(0) ?: error("Google sent no translations")
            check(translations.length() == expected) {
                "Google returned ${translations.length()} of $expected pieces"
            }
            return List(expected) { cleanGooglePiece(translations.optString(it)) }
        }
    }
}

/**
 * Translates the selected page in place with Google or Yandex. A small built-in extension finds the
 * page text and swaps it for the translation; the requests themselves are made here, so the
 * extension needs no access to the translation services. Calling [toggle] on a translated page
 * brings the original back.
 */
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
    private val _pageLanguages = MutableStateFlow<Map<String, String>>(emptyMap())

    /**
     * Languages of recently opened pages, by address, as guessed on the device by the extension.
     */
    val pageLanguages: StateFlow<Map<String, String>> = _pageLanguages

    private val _changes = MutableStateFlow(0)

    /** Moves on whenever the provider or the sites never to translate change. */
    val changes: StateFlow<Int> = _changes

    /** Sites never offered for translation, subdomains included. */
    val neverTranslated: Set<String>
        get() = settings.rufoxTranslateNeverHosts

    /** Whether [url] is on a site the user asked never to translate. */
    fun isNeverTranslated(url: String?, nativeSites: List<String> = emptyList()): Boolean {
        val host = hostOf(url) ?: return false
        return neverTranslated.any { host == it || host.endsWith(".$it") } ||
            nativeSites.any { hostOf(it) == host }
    }

    /** Stops or resumes offering to translate the site of [url]. */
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

    /**
     * The translator options for the page at [url]: which translator to use, and whether to offer
     * translating this site at all. Opened from the gear next to "Translate" in the menu.
     */
    fun showOptions(context: Context, url: String?) {
        val providers = RufoxTranslationProvider.entries
        val names = providers.map { context.getString(it.title) }.toTypedArray()
        val builder =
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.rufox_translate_options)
                .setSingleChoiceItems(names, providers.indexOf(provider)) { dialog, which ->
                    setProvider(providers[which])
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
        if (hostOf(url) != null) {
            val never = isNeverTranslated(url)
            val label =
                if (never) R.string.rufox_translate_offer_again
                else R.string.rufox_translate_never_site
            builder.setNeutralButton(label) { _, _ -> setNeverTranslate(url, !never) }
        }
        builder.show()
    }

    /** Switches pages to be translated by [newProvider]. */
    fun setProvider(newProvider: RufoxTranslationProvider) {
        if (newProvider == provider) return
        settings.rufoxTranslationProvider = newProvider.id
        engine?.let { apply(it) }
        _changes.update { it + 1 }
    }

    private fun hostOf(url: String?): String? =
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
            }

            override fun onPortDisconnected(port: Port) {
                if (this@RufoxPageTranslator.port == port) this@RufoxPageTranslator.port = null
            }

            override fun onPortMessage(message: Any, port: Port) {
                val json = message as? JSONObject ?: return
                when (json.optString("cmd")) {
                    "tr" -> scope.launch { answer(json, port) }
                    "lang" -> rememberLanguage(json.optString("url"), json.optString("lang"))
                    "error" -> logger.warn("Page translation failed: ${json.optString("error")}")
                }
            }
        }

    /** The provider chosen in settings. */
    val provider: RufoxTranslationProvider
        get() = RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider)

    /** Installs the extension when Google or Yandex is chosen and removes it for Firefox. */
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

    /** Whether [url] is a page that can be translated in place. */
    fun canTranslate(url: String?): Boolean =
        provider != RufoxTranslationProvider.FIREFOX &&
            url != null &&
            (url.startsWith("https://") || url.startsWith("http://"))

    /** A balanced mixed page gets a manual shortcut, not an automatic translation. */
    fun shouldOffer(url: String?, nativeSites: List<String> = emptyList()): Boolean {
        if (!canTranslate(url) || isNeverTranslated(url, nativeSites)) return false
        val detected = _pageLanguages.value[url]
        if (detected == "mul") return true
        val language = translationLanguageCode(detected) ?: return false
        return language != translationLanguageCode(targetLanguage()) &&
            !isExcludedLanguage(language)
    }

    private fun targetLanguage(): String = Locale.getDefault().language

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

    /** Translates the page shown in the selected tab, or shows its original if it is translated. */
    fun toggle() {
        val current = provider
        val connected = port
        if (current == RufoxTranslationProvider.FIREFOX || connected == null) {
            engine?.let { apply(it) }
            Toast.makeText(context, R.string.rufox_translate_not_ready, Toast.LENGTH_SHORT).show()
            return
        }
        val name = context.getString(current.title)
        val labels =
            JSONObject()
                .put("translating", context.getString(R.string.rufox_translate_in_progress))
                .put("translated", context.getString(R.string.rufox_translate_done))
                .put("provider", name)
                .put("original", context.getString(R.string.rufox_translate_original))
                .put("showOriginal", context.getString(R.string.rufox_translate_show_original))
                .put("translate", context.getString(R.string.rufox_translate_again))
                .put("failed", context.getString(R.string.rufox_translate_failed))
                .put("close", context.getString(R.string.rufox_translate_close))
        connected.postMessage(
            JSONObject()
                .put("cmd", "toggle")
                .put("labels", labels)
                .put(
                    "limits",
                    JSONObject().put("texts", current.maxTexts).put("chars", current.maxChars),
                )
        )
    }

    private suspend fun answer(request: JSONObject, port: Port) {
        val id = request.optInt("id")
        val array = request.optJSONArray("texts") ?: JSONArray()
        val texts = List(array.length()) { array.optString(it) }
        val reply = runCatching {
            service.translate(provider, texts, targetLanguage())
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
        private val HOST_LABEL = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
        private val LANGUAGE_CODE = Regex("[a-z]{2,3}")
    }
}

/**
 * The "Translate page" menu entry when Google or Yandex is chosen.
 *
 * @param translator The in-page translator.
 */
class RufoxExternalTranslation(private val translator: RufoxPageTranslator) {
    /** Whether [url] is a page the provider can translate. */
    fun canTranslate(url: String?): Boolean = translator.canTranslate(url)

    /** Translates the selected page in place, or brings back its original. */
    @Suppress("UNUSED_PARAMETER") fun open(session: SessionState) = translator.toggle()

    companion object {
        /**
         * Returns the in-page translator when Google or Yandex is chosen, or null when Firefox
         * translates.
         */
        fun from(translator: RufoxPageTranslator): RufoxExternalTranslation? =
            translator
                .takeIf { it.provider != RufoxTranslationProvider.FIREFOX }
                ?.let { RufoxExternalTranslation(it) }
    }
}
