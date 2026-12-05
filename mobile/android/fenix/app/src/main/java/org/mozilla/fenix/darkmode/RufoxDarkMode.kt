/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import androidx.annotation.StringRes
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.concept.engine.webextension.WebExtension
import mozilla.components.support.base.log.logger.Logger
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.utils.Settings
import java.net.IDN

/**
 * How websites are darkened.
 *
 * @property id Value stored in settings.
 * @property title Name shown to the user.
 * @property description What the mode does.
 */
enum class RufoxSiteDarkMode(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
) {
    /** Sites get a dark theme only while the app itself is dark, as in Firefox. */
    APP("app", R.string.rufox_dark_mode_app, R.string.rufox_dark_mode_app_desc),

    /** Sites are always asked for their own dark theme (prefers-color-scheme: dark). */
    NATIVE("native", R.string.rufox_dark_mode_native, R.string.rufox_dark_mode_native_desc),

    /** Like [NATIVE], and sites without a dark theme are darkened by the bundled Dark Reader. */
    FORCE("force", R.string.rufox_dark_mode_force, R.string.rufox_dark_mode_force_desc),
    ;

    companion object {
        /** The mode stored under [id], falling back to [APP]. */
        fun fromId(id: String?): RufoxSiteDarkMode = entries.firstOrNull { it.id == id } ?: APP
    }
}

/**
 * Keeps the bundled Dark Reader in step with settings: installed only in [RufoxSiteDarkMode.FORCE],
 * and fed the list of excluded sites over native messaging. The extension accepts nothing but that
 * list from the app and sends nothing back.
 *
 * @param settings Where the mode and the exceptions are stored.
 */
@OptIn(ExperimentalAndroidComponentsApi::class)
class RufoxDarkModeController(private val settings: Settings) {
    private val logger = Logger("RufoxDarkMode")
    private var engine: Engine? = null
    private var port: Port? = null

    private val messageHandler =
        object : MessageHandler {
            override fun onPortConnected(port: Port) {
                this@RufoxDarkModeController.port = port
                sendExceptions()
            }

            override fun onPortDisconnected(port: Port) {
                if (this@RufoxDarkModeController.port == port) {
                    this@RufoxDarkModeController.port = null
                }
            }
        }

    /** The current mode. */
    val mode: RufoxSiteDarkMode
        get() = RufoxSiteDarkMode.fromId(settings.rufoxSiteDarkMode)

    /** Sites where forced dark mode is off. */
    val exceptions: Set<String>
        get() = settings.rufoxDarkModeExceptions

    /**
     * Applies the stored mode to [engine]: tells sites which theme to use and installs or uninstalls
     * Dark Reader.
     */
    fun apply(engine: Engine) {
        this.engine = engine
        applyColorScheme(engine)
        if (mode == RufoxSiteDarkMode.FORCE) install(engine) else uninstall(engine)
    }

    /**
     * Reports whether privacy.resistFingerprinting is on. It makes every site see a light theme, so
     * dark themes of sites can't work with it.
     */
    fun checkFingerprintingResistance(onResult: (Boolean) -> Unit) {
        val engine = engine ?: return onResult(false)
        engine.getBrowserPref(
            RESIST_FINGERPRINTING,
            onSuccess = { pref -> onResult(pref.value == true) },
            onError = { onResult(false) },
        )
    }

    // The app theme reaches sites through the "system" theme GeckoView reports, which other
    // settings can override. In the dark modes the content theme is set directly instead.
    private fun applyColorScheme(engine: Engine) {
        val onError: (Throwable) -> Unit = { logger.warn("Could not set the theme of sites", it) }
        if (mode == RufoxSiteDarkMode.APP) {
            engine.clearBrowserUserPref(CONTENT_COLOR_SCHEME, onSuccess = {}, onError = onError)
        } else {
            engine.setBrowserPref(CONTENT_COLOR_SCHEME, CONTENT_DARK, Branch.USER, onSuccess = {}, onError = onError)
        }
    }

    /** Stores [newMode] and applies it to the engine passed to [apply]. */
    fun setMode(newMode: RufoxSiteDarkMode) {
        settings.rufoxSiteDarkMode = newMode.id
        engine?.let { apply(it) }
    }

    /** Turns forced dark mode on or off for [host]. */
    fun setExcluded(host: String, excluded: Boolean) {
        val normalized = normalizeHost(host) ?: return
        settings.rufoxDarkModeExceptions =
            if (excluded) exceptions + normalized else exceptions - normalized
        sendExceptions()
    }

    /** Whether forced dark mode is off for [host]. */
    fun isExcluded(host: String): Boolean = normalizeHost(host)?.let { it in exceptions } == true

    private fun install(engine: Engine) {
        engine.installBuiltInWebExtension(
            id = EXTENSION_ID,
            url = EXTENSION_URL,
            onSuccess = { extension -> extension.registerBackgroundMessageHandler(NATIVE_APP, messageHandler) },
            onError = { throwable -> logger.error("Could not install Dark Reader", throwable) },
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

    private fun sendExceptions() {
        // Dark Reader matches a bare host exactly, so subdomains are listed with a wildcard too.
        val hosts = exceptions.sorted().flatMap { listOf(it, "*.$it") }
        val message = JSONObject().put("disabledFor", JSONArray(hosts))
        port?.postMessage(message)
    }

    companion object {
        internal const val EXTENSION_ID = "darkreader@rufox"
        internal const val EXTENSION_URL = "resource://android/assets/extensions/darkreader/"
        internal const val NATIVE_APP = "rufox"
        private const val CONTENT_COLOR_SCHEME = "layout.css.prefers-color-scheme.content-override"
        private const val CONTENT_DARK = 0
        private const val RESIST_FINGERPRINTING = "privacy.resistFingerprinting"

        private val ASCII_HOST = Regex("^[a-z0-9.-]{1,253}$")

        /**
         * Turns [host] into the form Dark Reader compares against: lower case, punycode for
         * international names such as .рф, without a leading "www.". Returns null for anything that
         * is not a host name.
         */
        fun normalizeHost(host: String): String? {
            val ascii = runCatching { IDN.toASCII(host.trim().lowercase()) }.getOrNull() ?: return null
            return ascii.removePrefix("www.").takeIf { ASCII_HOST.matches(it) }
        }
    }
}
