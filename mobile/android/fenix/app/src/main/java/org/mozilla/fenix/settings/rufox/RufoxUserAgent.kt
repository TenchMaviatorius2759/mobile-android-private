/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import org.mozilla.fenix.R

/**
 * The User-Agent string Rufox sends to sites. The choice lives in the app's preferences and is
 * written to Gecko prefs on every start, so new preset versions reach users with an update.
 * GeckoView uses [DESKTOP_PREF] when "Desktop site" is on.
 */
object RufoxUserAgent {
    const val MOBILE_PREF = "general.useragent.override"
    const val DESKTOP_PREF = "general.useragent.rufox.desktop_override"
    const val MAX_LENGTH = 1024

    private const val KEY_PRESET = "pref_key_rufox_user_agent_preset"
    private const val KEY_CUSTOM = "pref_key_rufox_user_agent_custom"

    private const val WINDOWS = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
    private const val WEBKIT = " AppleWebKit/537.36 (KHTML, like Gecko) "

    /**
     * @property key The value stored in preferences.
     * @property label The name shown in settings.
     * @property mobile The string for the mobile layout, or null for Firefox's own.
     * @property desktop The string for "Desktop site", or null for Firefox's own.
     */
    enum class Preset(
        val key: String,
        @param:StringRes val label: Int,
        val mobile: String?,
        val desktop: String?,
    ) {
        FIREFOX("firefox", R.string.rufox_user_agent_firefox, null, null),
        CHROME(
            "chrome",
            R.string.rufox_user_agent_chrome,
            "Mozilla/5.0 (Linux; Android 10; K)${WEBKIT}Chrome/156.0.0.0 Mobile Safari/537.36",
            "$WINDOWS${WEBKIT}Chrome/156.0.0.0 Safari/537.36",
        ),
        YANDEX(
            "yandex",
            R.string.rufox_user_agent_yandex,
            "Mozilla/5.0 (Linux; arm_64; Android 14; SM-S918B)${WEBKIT}Chrome/152.0.0.0 " +
                "YaBrowser/26.10.2.125.00 SA/3 Mobile Safari/537.36",
            "$WINDOWS${WEBKIT}Chrome/152.0.0.0 YaBrowser/26.10.0.0 Safari/537.36",
        ),
        CUSTOM("custom", R.string.rufox_user_agent_custom, null, null),
    }

    /**
     * @property preset The chosen preset.
     * @property custom The user's own string, used when [preset] is [Preset.CUSTOM].
     */
    data class Selection(val preset: Preset, val custom: String) {
        val mobile: String? get() = if (preset == Preset.CUSTOM) custom else preset.mobile
        val desktop: String? get() = if (preset == Preset.CUSTOM) custom else preset.desktop
    }

    /**
     * Only printable ASCII fits in an HTTP header without escaping. Line breaks in particular
     * would let a string add headers of its own.
     */
    fun isValid(userAgent: String): Boolean =
        userAgent.isNotBlank() && userAgent.length <= MAX_LENGTH && userAgent.all { it in ' '..'~' }

    fun load(prefs: SharedPreferences): Selection {
        val preset = Preset.entries.firstOrNull { it.key == prefs.getString(KEY_PRESET, null) } ?: Preset.FIREFOX
        val custom = prefs.getString(KEY_CUSTOM, null).orEmpty()
        return if (preset == Preset.CUSTOM && !isValid(custom)) {
            Selection(Preset.FIREFOX, custom)
        } else {
            Selection(preset, custom)
        }
    }

    fun save(prefs: SharedPreferences, selection: Selection) {
        prefs.edit {
            putString(KEY_PRESET, selection.preset.key)
            putString(KEY_CUSTOM, selection.custom)
        }
    }

    /** Writes [selection] to Gecko. Firefox's own strings are restored by clearing both prefs. */
    @OptIn(ExperimentalAndroidComponentsApi::class)
    fun apply(engine: Engine, selection: Selection, onError: (Throwable) -> Unit = {}) {
        val mobile = selection.mobile
        val desktop = selection.desktop
        if (mobile == null || desktop == null || !isValid(mobile) || !isValid(desktop)) {
            engine.clearBrowserUserPref(MOBILE_PREF, onSuccess = {}, onError = onError)
            engine.clearBrowserUserPref(DESKTOP_PREF, onSuccess = {}, onError = onError)
        } else {
            engine.setBrowserPref(MOBILE_PREF, mobile, Branch.USER, onSuccess = {}, onError = onError)
            engine.setBrowserPref(DESKTOP_PREF, desktop, Branch.USER, onSuccess = {}, onError = onError)
        }
    }
}
