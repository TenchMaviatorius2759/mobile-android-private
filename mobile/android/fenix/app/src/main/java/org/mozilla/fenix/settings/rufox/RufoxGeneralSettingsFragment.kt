/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.os.Bundle
import androidx.navigation.fragment.findNavController
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.nav
import org.mozilla.fenix.ext.showToolbar

/** "General": the app language and the page translator. */
class RufoxGeneralSettingsFragment : PreferenceFragmentCompat(), SystemInsetsPaddedFragment {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.rufox_general_preferences, rootKey)
    }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_general_title))
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        val directions =
            when (preference.key) {
                getString(R.string.pref_key_language) ->
                    RufoxGeneralSettingsFragmentDirections.actionRufoxGeneralSettingsFragmentToLocaleSettingsFragment()
                getString(R.string.pref_key_translation) ->
                    RufoxGeneralSettingsFragmentDirections
                        .actionRufoxGeneralSettingsFragmentToTranslationsSettingsFragment()
                else -> null
            }
        directions?.let { findNavController().nav(R.id.rufoxGeneralSettingsFragment, it) }
        return super.onPreferenceTreeClick(preference)
    }
}
