package org.mozilla.fenix.darkmode

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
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

enum class RufoxSiteDarkMode(
    val id: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
) {
    LIGHT("light", R.string.rufox_dark_mode_light, R.string.rufox_dark_mode_light_desc),
    DARK("dark", R.string.rufox_dark_mode_dark, R.string.rufox_dark_mode_dark_desc);

    companion object {
        fun fromId(id: String): RufoxSiteDarkMode = if (id == LIGHT.id) LIGHT else DARK
    }
}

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

    val mode: RufoxSiteDarkMode
        get() = RufoxSiteDarkMode.fromId(settings.rufoxSiteDarkMode)

    val recolorSites: Boolean
        get() = settings.rufoxRecolorSites

    fun requestsDarkSites(): Boolean = siteUsesDarkTheme(mode, deviceIsDark(), excluded = false)

    fun viewportClearColor(context: Context): Int =
        when {
            settings.shouldUseOledTheme -> Color.BLACK
            settings.shouldUseDarkTheme || requestsDarkSites() -> DARK_VIEWPORT_COLOR
            else -> ContextCompat.getColor(context, R.color.fx_mobile_surface)
        }

    val exceptions: Set<String>
        get() = settings.rufoxDarkModeExceptions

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

    fun refresh() {
        val engine = engine ?: return
        clearLegacyColors(engine)
        applyColorScheme(engine)
        sendExceptions()
        syncDarkReader(engine)
    }

    fun checkFingerprintingResistance(onResult: (Boolean) -> Unit) {
        val engine = engine ?: return onResult(false)
        engine.getBrowserPref(
            RESIST_FINGERPRINTING,
            onSuccess = { pref -> onResult(pref.value == true) },
            onError = { onResult(false) },
        )
    }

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
        val isDark = preferred == PreferredColorScheme.Dark
        val scheme = if (isDark) CONTENT_DARK else CONTENT_LIGHT
        if (scheme == appliedScheme && onApplied == null) return
        appliedScheme = scheme
        val paintDelay = if (isDark) DARK_INITIAL_PAINT_DELAY_MS else 0
        engine.setBrowserPref(
            INITIAL_PAINT_DELAY_PREF,
            paintDelay,
            Branch.USER,
            onSuccess = {},
            onError = {},
        )
        engine.setBrowserPref(
            INITIAL_PAINT_DELAY_OOPIF_PREF,
            paintDelay,
            Branch.USER,
            onSuccess = {},
            onError = {},
        )
        val darkBg = if (settings.shouldUseOledTheme) OLED_DARK_BG else DEFAULT_DARK_BG
        engine.setBrowserPref(
            DARK_BACKGROUND_COLOR_PREF,
            darkBg,
            Branch.USER,
            onSuccess = {},
            onError = {},
        )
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

    fun setMode(newMode: RufoxSiteDarkMode) {
        if (mode == newMode) return
        settings.rufoxRecolorSites = recolorSites
        settings.rufoxSiteDarkMode = newMode.id
        refresh()
    }

    fun setRecolorSites(enabled: Boolean) {
        settings.rufoxRecolorSites = enabled
        refresh()
    }

    fun setExcluded(host: String, excluded: Boolean, onApplied: (() -> Unit)? = null) {
        val normalized = normalizeHost(host) ?: return
        settings.rufoxDarkModeExceptions =
            if (excluded) exceptions + normalized
            else exceptions.filterNot { covers(it, normalized) }.toSet()
        if (onApplied != null) activeHost = normalized
        exceptionsChanged(onApplied)
    }

    fun replaceException(old: String, new: String): Boolean {
        val normalized = normalizeHost(new) ?: return false
        settings.rufoxDarkModeExceptions = exceptions - old + normalized
        exceptionsChanged()
        return true
    }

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
        private const val INITIAL_PAINT_DELAY_PREF = "nglayout.initialpaint.delay"
        private const val INITIAL_PAINT_DELAY_OOPIF_PREF = "nglayout.initialpaint.delay_in_oopif"
        private const val DARK_BACKGROUND_COLOR_PREF = "browser.display.background_color.dark"
        private const val DARK_INITIAL_PAINT_DELAY_MS = 180
        private const val DEFAULT_DARK_BG = "#181a1b"
        private const val OLED_DARK_BG = "#000000"
        private const val DARK_VIEWPORT_COLOR = 0xFF181A1B.toInt()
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
