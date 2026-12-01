/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.browser.state.state.SessionState
import mozilla.components.concept.engine.Engine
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
import org.mozilla.fenix.utils.Settings
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Who translates pages. Firefox translates on the device and sends nothing anywhere. Google and
 * Yandex translate the page in place: its text, but not its address, goes to their servers.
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
    FIREFOX(
        "firefox",
        R.string.rufox_translation_provider_firefox,
        R.string.rufox_translation_provider_firefox_desc,
        0,
        0,
    ),
    GOOGLE(
        "google",
        R.string.rufox_translation_provider_google,
        R.string.rufox_translation_provider_google_desc,
        maxTexts = 20,
        maxChars = 8000,
    ),
    YANDEX(
        "yandex",
        R.string.rufox_translation_provider_yandex,
        R.string.rufox_translation_provider_yandex_desc,
        maxTexts = 20,
        maxChars = 5000,
    ),
    ;

    companion object {
        /** The provider stored under [id], falling back to on-device translation. */
        fun fromId(id: String?): RufoxTranslationProvider = entries.firstOrNull { it.id == id } ?: FIREFOX
    }
}

/**
 * Requests to the translation services, the same public endpoints the exteraGram client uses. Text
 * goes out as plain text and comes back as plain text; no cookies are sent.
 */
internal class RufoxTranslationService(private val client: Client) {

    fun translate(provider: RufoxTranslationProvider, texts: List<String>, target: String): List<String> =
        when (provider) {
            RufoxTranslationProvider.GOOGLE -> google(texts, target)
            RufoxTranslationProvider.YANDEX -> yandex(texts, target)
            RufoxTranslationProvider.FIREFOX -> error("Firefox translates on the device")
        }

    private fun google(texts: List<String>, target: String): List<String> {
        val url =
            Uri.parse("https://translate.googleapis.com/translate_a/t").buildUpon()
                .appendQueryParameter("client", "gtx")
                .appendQueryParameter("sl", "auto")
                .appendQueryParameter("tl", target)
                .appendQueryParameter("dt", "t")
                .appendQueryParameter("format", "text")
                .appendQueryParameter("ie", "UTF-8")
                .appendQueryParameter("oe", "UTF-8")
                .build()
                .toString()
        val body = texts.joinToString("&") { "q=" + Uri.encode(it) }
        val array = JSONArray(post(url, body, GOOGLE_USER_AGENT))
        return parseGoogle(array, texts.size)
    }

    private fun yandex(texts: List<String>, target: String): List<String> {
        val url = "https://translate.yandex.net/api/v1/tr.json/translate?srv=android&id=$yandexId-0-0"
        val body =
            listOf("lang=" + Uri.encode(target), "format=plain").plus(texts.map { "text=" + Uri.encode(it) })
                .joinToString("&")
        val json = JSONObject(post(url, body, YANDEX_USER_AGENT))
        val code = json.optInt("code", 0)
        check(code == HTTP_OK) { "Yandex: ${json.optString("message").ifEmpty { "code $code" }}" }
        val array = json.getJSONArray("text")
        check(array.length() == texts.size) { "Yandex returned ${array.length()} of ${texts.size} pieces" }
        return List(array.length()) { array.optString(it) }
    }

    private fun post(url: String, body: String, userAgent: String): String {
        val request =
            Request(
                url = url,
                method = Request.Method.POST,
                headers =
                    MutableHeaders(
                        "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                        "User-Agent" to userAgent,
                    ),
                body = Request.Body.fromString(body),
                connectTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                readTimeout = TIMEOUT_S to TimeUnit.SECONDS,
                cookiePolicy = Request.CookiePolicy.OMIT,
                useCaches = false,
                private = true,
            )
        client.fetch(request).use { response ->
            if (response.status == HTTP_TOO_MANY_REQUESTS) error("too many requests, try again later")
            val text = response.body.useStream { readLimited(it) }
            check(response.status == HTTP_OK || text.startsWith("{")) { "HTTP ${response.status}" }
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
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val TIMEOUT_S = 20L
        private const val BUFFER_SIZE = 16 * 1024
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val GOOGLE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val YANDEX_USER_AGENT = "ru.yandex.translate/21.15.4.21402814 (Xiaomi Redmi K20 Pro; Android 11)"
        private val yandexId = UUID.randomUUID().toString().replace("-", "")

        /**
         * Google answers with one entry per text: either [translation, detected language] or a bare
         * string. With a single text the outer array may be that entry itself.
         */
        internal fun parseGoogle(array: JSONArray, expected: Int): List<String> {
            if (expected == 1 && array.length() > 0 && array.opt(0) is String) {
                return listOf(array.optString(0))
            }
            val result = List(array.length()) { i ->
                when (val item = array.opt(i)) {
                    is JSONArray -> item.optString(0)
                    else -> item?.toString().orEmpty()
                }
            }
            check(result.size == expected) { "Google returned ${result.size} of $expected pieces" }
            return result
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
                    "error" -> logger.warn("Page translation failed: ${json.optString("error")}")
                }
            }
        }

    /** The provider chosen in settings. */
    val provider: RufoxTranslationProvider
        get() = RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider)

    /** Installs the extension when Google or Yandex is chosen and removes it for Firefox. */
    fun apply(engine: Engine) {
        this.engine = engine
        if (provider == RufoxTranslationProvider.FIREFOX) uninstall(engine) else install(engine)
    }

    /** Whether [url] is a page that can be translated in place. */
    fun canTranslate(url: String?): Boolean =
        provider != RufoxTranslationProvider.FIREFOX &&
            url != null && (url.startsWith("https://") || url.startsWith("http://"))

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
                .put("translating", context.getString(R.string.rufox_translate_in_progress, name))
                .put("translated", context.getString(R.string.rufox_translate_done, name))
                .put("original", context.getString(R.string.rufox_translate_original))
                .put("showOriginal", context.getString(R.string.rufox_translate_show_original))
                .put("translate", context.getString(R.string.rufox_translate_again))
                .put("failed", context.getString(R.string.rufox_translate_failed))
                .put("close", context.getString(R.string.rufox_translate_close))
        connected.postMessage(
            JSONObject()
                .put("cmd", "toggle")
                .put("labels", labels)
                .put("limits", JSONObject().put("texts", current.maxTexts).put("chars", current.maxChars)),
        )
    }

    private suspend fun answer(request: JSONObject, port: Port) {
        val id = request.optInt("id")
        val array = request.optJSONArray("texts") ?: JSONArray()
        val texts = List(array.length()) { array.optString(it) }
        val reply =
            runCatching { service.translate(provider, texts, Locale.getDefault().language) }
                .fold(
                    onSuccess = { JSONObject().put("id", id).put("ok", true).put("texts", JSONArray(it)) },
                    onFailure = {
                        logger.warn("Translation request failed", it)
                        JSONObject().put("id", id).put("ok", false).put("error", it.message ?: it.javaClass.simpleName)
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
                extensions.firstOrNull { it.id == EXTENSION_ID }?.let { engine.uninstallWebExtension(it) }
            },
        )
    }

    companion object {
        private const val EXTENSION_ID = "translate@rufox"
        private const val EXTENSION_URL = "resource://android/assets/extensions/translate/"
        private const val NATIVE_APP = "rufox"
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
    @Suppress("UNUSED_PARAMETER")
    fun open(session: SessionState) = translator.toggle()

    companion object {
        /** Returns the in-page translator when Google or Yandex is chosen, or null when Firefox translates. */
        fun from(translator: RufoxPageTranslator): RufoxExternalTranslation? =
            translator.takeIf { it.provider != RufoxTranslationProvider.FIREFOX }?.let { RufoxExternalTranslation(it) }
    }
}
