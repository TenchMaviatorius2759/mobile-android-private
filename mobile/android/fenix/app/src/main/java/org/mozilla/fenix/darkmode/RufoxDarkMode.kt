/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import androidx.annotation.StringRes
import java.net.IDN
import java.net.URI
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
    LIGHT("light", R.string.rufox_dark_mode_light, R.string.rufox_dark_mode_light_desc),
    DARK("dark", R.string.rufox_dark_mode_dark, R.string.rufox_dark_mode_dark_desc);

    companion object {
        /** Legacy modes and the default all follow the device without forcing dark. */
        fun fromId(id: String): RufoxSiteDarkMode = if (id == LIGHT.id) LIGHT else DARK
    }
}

/**
 * Applies site theme settings and passes site exceptions to the bundled Dark Reader. Dark Reader is
 * only installed when recoloring is enabled and the device is in dark mode.
 *
 * @param settings Where the mode and the exceptions are stored.
 * @param deviceIsDark Whether Android is in dark mode, independent of the app theme.
 */
@OptIn(ExperimentalAndroidComponentsApi::class)
class RufoxDarkModeController(
    private val settings: Settings,
    private val deviceIsDark: () -> Boolean,
) {
    private val logger = Logger("RufoxDarkMode")
    private var engine: Engine? = null
    private var port: Port? = null
    private var appliedDarkReader: Boolean? = null
    private var updatingDarkReader = false
    private var clearingLegacyColors = false

    // Host of the page on screen and the content theme last given to Gecko for it.
    private var activeHost: String? = null
    private var appliedScheme: Int = UNSET

    private val messageHandler =
        object : MessageHandler {
            override fun onPortConnected(port: Port) {
                this@RufoxDarkModeController.port = port
            }

            override fun onPortMessage(message: Any, port: Port) {
                if ((message as? JSONObject)?.optString("type") == "getSiteExceptions") {
                    sendExceptions(port)
                }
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

    /** Whether to recolor sites that don't have their own dark theme. */
    val recolorSites: Boolean
        get() = settings.rufoxRecolorSites

    /** Whether the browser currently requests dark for sites without exceptions. */
    fun requestsDarkSites(): Boolean = siteUsesDarkTheme(mode, deviceIsDark(), excluded = false)

    /** Sites that stay light, subdomains included. */
    val exceptions: Set<String>
        get() = settings.rufoxDarkModeExceptions

    /**
     * Applies the stored mode to [engine]: tells sites which theme to use and installs or
     * uninstalls Dark Reader.
     */
    fun apply(engine: Engine) {
        if (this.engine !== engine) {
            appliedScheme = UNSET
            appliedDarkReader = null
            updatingDarkReader = false
            clearingLegacyColors = false
            port = null
            this.engine = engine
        }
        refresh()
    }

    /** Updates an already running engine after the Android theme changes. */
    fun refresh() {
        val engine = engine ?: return
        clearLegacyColors(engine)
        applyColorScheme(engine)
        sendExceptions()
        syncDarkReader(engine)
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
            store
                .flow()
                .map { it.selectedTab?.content?.url }
                .distinctUntilChanged()
                .collect { onActivePageChanged(it) }
        }
    }

    private fun onActivePageChanged(url: String?) {
        activeHost = hostFromUrl(url)
        engine?.let { applyColorScheme(it) }
    }

    /** The active site's colour scheme, with excluded sites always requesting light. */
    fun preferredColorScheme(): PreferredColorScheme =
        if (siteUsesDarkTheme(mode, deviceIsDark(), activeHost?.let(::isExcluded) == true)) {
            PreferredColorScheme.Dark
        } else {
            PreferredColorScheme.Light
        }

    private fun applyColorScheme(engine: Engine, onApplied: (() -> Unit)? = null) {
        val preferred = preferredColorScheme()
        if (engine.settings.preferredColorScheme != preferred) {
            engine.settings.preferredColorScheme = preferred
        }
        val scheme = if (preferred == PreferredColorScheme.Dark) CONTENT_DARK else CONTENT_LIGHT
        // A menu-triggered reload needs an acknowledgement from Gecko, even if an earlier
        // write of the same value is still pending.
        if (scheme == appliedScheme && onApplied == null) return
        appliedScheme = scheme
        engine.setBrowserPref(
            CONTENT_COLOR_SCHEME,
            scheme,
            Branch.USER,
            onSuccess = { onApplied?.invoke() },
            onError = {
                if (this.engine === engine && appliedScheme == scheme) appliedScheme = UNSET
                logger.warn("Could not set the theme of sites", it)
                onApplied?.invoke()
            },
        )
    }

    /** Selects a site theme, retaining the Dark Reader choice when switching to Light. */
    fun setMode(newMode: RufoxSiteDarkMode) {
        if (mode == newMode) return
        // Preserve the previous "force" choice before replacing its stored mode.
        settings.rufoxRecolorSites = recolorSites
        settings.rufoxSiteDarkMode = newMode.id
        refresh()
    }

    /** Stores the optional Dark Reader setting. */
    fun setRecolorSites(enabled: Boolean) {
        settings.rufoxRecolorSites = enabled
        refresh()
    }

    /**
     * Makes [host] stay light, or dark again. Turning dark again also drops the exception of a
     * parent domain that covered it, since that is what kept the page light. [onApplied] is used by
     * the browser menu to reload only after the theme update.
     */
    fun setExcluded(host: String, excluded: Boolean, onApplied: (() -> Unit)? = null) {
        val normalized = normalizeHost(host) ?: return
        settings.rufoxDarkModeExceptions =
            if (excluded) exceptions + normalized
            else exceptions.filterNot { covers(it, normalized) }.toSet()
        if (onApplied != null) activeHost = normalized
        exceptionsChanged(onApplied)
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

    private fun exceptionsChanged(onApplied: (() -> Unit)? = null) {
        sendExceptions()
        val engine = engine
        if (engine == null) {
            onApplied?.invoke()
        } else {
            applyColorScheme(engine, onApplied)
        }
    }

    // Only migrate profiles that used the removed simplified mode. Otherwise leave custom Gecko
    // colour and accessibility preferences alone.
    private fun clearLegacyColors(engine: Engine) {
        if (settings.rufoxSiteDarkMode != "colors" || clearingLegacyColors) return
        clearingLegacyColors = true
        var remaining = LEGACY_COLOR_PREFS.size
        var failed = false
        fun complete(error: Throwable?) {
            if (this.engine !== engine) return
            if (error != null) {
                failed = true
                logger.warn("Could not remove the legacy site colour override", error)
            }
            if (--remaining != 0) return
            clearingLegacyColors = false
            if (!failed && settings.rufoxSiteDarkMode == "colors") {
                settings.rufoxSiteDarkMode = RufoxSiteDarkMode.DARK.id
            }
        }
        LEGACY_COLOR_PREFS.forEach { pref ->
            engine.clearBrowserUserPref(pref, onSuccess = { complete(null) }, onError = ::complete)
        }
    }

    private fun shouldRecolorSites(): Boolean = requestsDarkSites() && recolorSites

    // Installing and uninstalling are asynchronous. Reconcile again after completion so quick
    // toggles or Android theme changes cannot leave the extension in the opposite state.
    private fun syncDarkReader(engine: Engine) {
        val enabled = shouldRecolorSites()
        if (updatingDarkReader || enabled == appliedDarkReader) return
        updatingDarkReader = true
        fun complete(error: Throwable? = null) {
            if (this.engine !== engine) return
            updatingDarkReader = false
            if (error != null) {
                appliedDarkReader = null
                logger.warn("Could not update Dark Reader", error)
            } else {
                appliedDarkReader = enabled
            }
            if (shouldRecolorSites() != enabled) syncDarkReader(engine)
        }

        if (enabled) {
            engine.installBuiltInWebExtension(
                id = EXTENSION_ID,
                url = EXTENSION_URL,
                onSuccess = { extension ->
                    if (this.engine === engine) {
                        extension.registerBackgroundMessageHandler(NATIVE_APP, messageHandler)
                    }
                    complete()
                },
                onError = ::complete,
            )
        } else {
            engine.listInstalledWebExtensions(
                onSuccess = { extensions: List<WebExtension> ->
                    if (this.engine === engine) {
                        val installed = extensions.firstOrNull { it.id == EXTENSION_ID }
                        if (installed == null) {
                            complete()
                        } else {
                            engine.uninstallWebExtension(
                                installed,
                                onSuccess = {
                                    if (this.engine === engine) port = null
                                    complete()
                                },
                                onError = { _, error -> complete(error) },
                            )
                        }
                    }
                },
                onError = ::complete,
            )
        }
    }

    private fun sendExceptions(port: Port? = this.port) {
        port?.postMessage(
            JSONObject()
                .put("disabledFor", JSONArray(exceptions.sorted()))
                .put("recolor", shouldRecolorSites())
        )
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
        private val LEGACY_COLOR_PREFS =
            listOf("browser.display.document_color_use", "browser.display.use_system_colors") +
                listOf(
                        "browser.display.foreground_color",
                        "browser.display.background_color",
                        "browser.anchor_color",
                        "browser.visited_color",
                    )
                    .flatMap { listOf(it, "$it.dark") }

        private val PORT = Regex("[0-9]{1,5}")

        internal fun hostFromUrl(url: String?): String? {
            val uri = url?.let { runCatching { URI(it) }.getOrNull() } ?: return null
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return null
            val authority = uri.rawAuthority?.substringAfterLast('@') ?: return null
            if (':' in authority) {
                val port = authority.substringAfterLast(':')
                if (!PORT.matches(port) || port.toInt() !in 0..65535) return null
            }
            return normalizeDomain(uri.host ?: authority.substringBefore(':'))
        }

        private fun covers(exception: String, host: String) =
            host == exception || host.endsWith(".$exception")

        /**
         * Turns [host] into the form Dark Reader compares against: lower case, punycode for
         * international names such as .рф, without a leading "www.". Also accepts pasted HTTP(S)
         * links.
         */
        fun normalizeHost(host: String): String? {
            val input = host.trim()
            return if ("://" in input) hostFromUrl(input) else normalizeDomain(input)
        }

        private fun normalizeDomain(host: String): String? {
            val ascii =
                runCatching { IDN.toASCII(host.lowercase(), IDN.USE_STD3_ASCII_RULES) }.getOrNull()
                    ?: return null
            return ascii.removeSuffix(".").replace(WWW, "").takeIf { it.length in 1..253 }
        }

        private val WWW = Regex("^(www\\.)+")
    }
}

internal fun siteUsesDarkTheme(
    mode: RufoxSiteDarkMode,
    deviceIsDark: Boolean,
    excluded: Boolean,
): Boolean = mode == RufoxSiteDarkMode.DARK && deviceIsDark && !excluded
