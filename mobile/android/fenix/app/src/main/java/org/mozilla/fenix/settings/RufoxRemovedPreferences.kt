/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings

import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat

import org.mozilla.fenix.R

/**
 * Top-level settings that Rufox removes: Mozilla account and sync, telemetry, experiments,
 * Firefox Labs, AI controls and page summaries, the Google Play rating link, and passwords and payment methods. They stay in preferences.xml so
 * upstream code that looks them up keeps working, but are never shown or indexed for search.
 * rurefox/scripts/check-removed-features.py keeps this list in sync after Firefox updates.
 */
internal val RUFOX_REMOVED_PREFERENCES = listOf(
    R.string.pref_key_sign_in,
    R.string.pref_key_account_category,
    R.string.pref_key_account,
    R.string.pref_key_account_auth_error,
    R.string.pref_key_sync_debug,
    R.string.pref_key_ai_controls,
    R.string.pref_key_page_summaries,
    R.string.pref_key_data_choices,
    R.string.pref_key_firefox_labs,
    R.string.pref_key_remote_improvements,
    R.string.pref_key_rate,
    R.string.pref_key_email_masks,
    R.string.pref_key_ip_protection_settings,
    R.string.pref_key_passwords,
    R.string.pref_key_credit_cards,
    R.string.pref_key_app_icon,
)

/**
 * Moves the preferences under [keys] into a hidden group right after the screen is inflated. Code
 * that looks them up still finds them, but nothing can show them again, so they never flash on
 * screen while upstream code updates their visibility.
 */
internal fun PreferenceFragmentCompat.parkRufoxPreferences(keys: List<Int>) {
    val screen = preferenceScreen ?: return
    val parking =
        PreferenceCategory(requireContext()).apply {
            key = PARKING_KEY
            isVisible = false
            isPersistent = false
        }
    screen.addPreference(parking)
    keys.forEach { res ->
        val preference = findPreference<Preference>(getString(res)) ?: return@forEach
        if (preference.parent == parking) return@forEach
        preference.parent?.removePreference(preference)
        parking.addPreference(preference)
    }
}

private const val PARKING_KEY = "rufox_parked_preferences"
