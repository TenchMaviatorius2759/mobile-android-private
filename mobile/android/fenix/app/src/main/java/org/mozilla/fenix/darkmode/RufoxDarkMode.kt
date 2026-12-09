/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.mediaquery.PreferredColorScheme
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import mozilla.components.concept.engine.webextension.WebExtension
import mozilla.components.lib.state.ext.flow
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

    /**
     * Like [NATIVE], and Gecko itself draws every page in two colours, light text on a dark background, through its
     * "override page colours" prefs. No extension, but pages lose their own colours.
     */
    COLORS("colors", R.string.rufox_dark_mode_colors, R.string.rufox_dark_mode_colors_desc),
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

    // Host of the page on screen and the content theme last given to Gecko for it.
    private var activeHost: String? = null
    private var appliedScheme: Int? = UNSET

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

    /** Sites that stay light, subdomains included. */
    val exceptions: Set<String>
        get() = settings.rufoxDarkModeExceptions

    /**
     * Applies the stored mode to [engine]: tells sites which theme to use and installs or uninstalls
     * Dark Reader.
     */
    fun apply(engine: Engine) {
        this.engine = engine
        applyColorScheme(engine)
        applyColorOverride(engine)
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

    /**
     * Follows the page on screen. Gecko has one content theme for all pages, so it's switched to
     * light while an excluded site is shown and back to dark for the rest. Without this, sites with
     * their own dark theme stayed dark even when excluded: only Dark Reader knew the exceptions.
     * Collects in [scope] for as long as it lives.
     */
    fun observe(store: BrowserStore, scope: CoroutineScope) {
        scope.launch {
            store.flow()
                .map { it.selectedTab?.content?.url }
                .distinctUntilChanged()
                .collect { onActivePageChanged(it) }
        }
    }

    private fun onActivePageChanged(url: String?) {
        activeHost = url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?.let { runCatching { java.net.URI(it).host }.getOrNull() }
        engine?.let {
            applyColorScheme(it)
            applyColorOverride(it)
        }
    }

    /**
     * The theme sites should be told about right now, or null in [RufoxSiteDarkMode.APP], where it
     * follows the app. Light while an excluded site is on screen.
     */
    fun preferredColorScheme(): PreferredColorScheme? = when {
        mode == RufoxSiteDarkMode.APP -> null
        activeHost?.let { isExcluded(it) } == true -> PreferredColorScheme.Light
        else -> PreferredColorScheme.Dark
    }

    // Sites with a dark theme of their own (ozon.ru and many others) pick it from the theme
    // GeckoView reports, so that theme is switched with the site on screen. The content override
    // pref is set as well, for pages that read it.
    private fun applyColorScheme(engine: Engine) {
        val onError: (Throwable) -> Unit = { logger.warn("Could not set the theme of sites", it) }
        val preferred = preferredColorScheme()
        val scheme = when (preferred) {
            null -> null
            PreferredColorScheme.Light -> CONTENT_LIGHT
            else -> CONTENT_DARK
        }
        if (scheme == appliedScheme) return
        appliedScheme = scheme
        if (preferred != null && engine.settings.preferredColorScheme != preferred) {
            engine.settings.preferredColorScheme = preferred
        }
        if (scheme == null) {
            engine.clearBrowserUserPref(CONTENT_COLOR_SCHEME, onSuccess = {}, onError = onError)
        } else {
            engine.setBrowserPref(CONTENT_COLOR_SCHEME, scheme, Branch.USER, onSuccess = {}, onError = onError)
        }
    }

    /** Stores [newMode] and applies it to the engine passed to [apply]. */
    fun setMode(newMode: RufoxSiteDarkMode) {
        settings.rufoxSiteDarkMode = newMode.id
        engine?.let { apply(it) }
    }

    /**
     * Makes [host] stay light, or dark again. Turning dark again also drops the exception of a
     * parent domain that covered it, since that is what kept the page light.
     */
    fun setExcluded(host: String, excluded: Boolean) {
        val normalized = normalizeHost(host) ?: return
        settings.rufoxDarkModeExceptions =
            if (excluded) exceptions + normalized else exceptions.filterNot { covers(it, normalized) }.toSet()
        exceptionsChanged()
    }

    /** Replaces the exception [old] with [new]. Returns false if [new] is not a host name. */
    fun replaceException(old: String, new: String): Boolean {
        val normalized = normalizeHost(new) ?: return false
        settings.rufoxDarkModeExceptions = exceptions - old + normalized
        exceptionsChanged()
        return true
    }

    /** Whether [host] stays light: it or one of its parent domains is an exception. */
    fun isExcluded(host: String): Boolean {
        val normalized = normalizeHost(host) ?: return false
        return exceptions.any { covers(it, normalized) }
    }

    private fun exceptionsChanged() {
        sendExceptions()
        engine?.let {
            applyColorScheme(it)
            applyColorOverride(it)
        }
    }

    private var appliedOverride: Boolean? = null

    // In COLORS mode pages are drawn with the colours below in place of their own, except on excluded sites. The
    // prefs are global, so they follow the page on screen like the theme does.
    private fun applyColorOverride(engine: Engine) {
        val override = mode == RufoxSiteDarkMode.COLORS && activeHost?.let { isExcluded(it) } != true
        if (override == appliedOverride) return
        appliedOverride = override
        val onError: (Throwable) -> Unit = { logger.warn("Could not override the colours of pages", it) }
        if (!override) {
            (OVERRIDE_COLORS.keys + DOCUMENT_COLOR_USE + USE_SYSTEM_COLORS).forEach {
                engine.clearBrowserUserPref(it, onSuccess = {}, onError = onError)
            }
            return
        }
        engine.setBrowserPref(USE_SYSTEM_COLORS, false, Branch.USER, onSuccess = {}, onError = onError)
        OVERRIDE_COLORS.forEach { (pref, color) ->
            engine.setBrowserPref(pref, color, Branch.USER, onSuccess = {}, onError = onError)
        }
        engine.setBrowserPref(DOCUMENT_COLOR_USE, ALWAYS_OVERRIDE, Branch.USER, onSuccess = {}, onError = onError)
    }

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
        private const val CONTENT_LIGHT = 1
        private const val UNSET = -1
        private const val RESIST_FINGERPRINTING = "privacy.resistFingerprinting"
        private const val DOCUMENT_COLOR_USE = "browser.display.document_color_use"
        private const val USE_SYSTEM_COLORS = "browser.display.use_system_colors"
        private const val ALWAYS_OVERRIDE = 2
        private val OVERRIDE_COLORS =
            listOf("", ".dark").flatMap { suffix ->
                listOf(
                    "browser.display.foreground_color$suffix" to "#e6e1e5",
                    "browser.display.background_color$suffix" to "#1c1b1f",
                    "browser.anchor_color$suffix" to "#d0bcff",
                    "browser.visited_color$suffix" to "#ccc2dc",
                )
            }.toMap()

        private val ASCII_HOST = Regex("^[a-z0-9.-]{1,253}$")

        private fun covers(exception: String, host: String) = host == exception || host.endsWith(".$exception")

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
