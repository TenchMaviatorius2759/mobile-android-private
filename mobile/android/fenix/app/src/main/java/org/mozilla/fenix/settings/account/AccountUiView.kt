/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.account

import android.content.Context
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import kotlinx.coroutines.CoroutineScope
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.sync.Profile
import mozilla.components.service.fxa.manager.FxaAccountManager
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.requirePreference

class AccountUiView(
    fragment: PreferenceFragmentCompat,
    private val scope: CoroutineScope,
    private val accountManager: FxaAccountManager,
    private val httpClient: Client,
) {

    private val preferenceSignIn = fragment.requirePreference<Preference>(R.string.pref_key_sign_in)
    private val preferenceFirefoxAccount = fragment.requirePreference<AccountPreference>(R.string.pref_key_account)
    private val preferenceFirefoxAccountAuthError =
        fragment.requirePreference<AccountAuthErrorPreference>(R.string.pref_key_account_auth_error)
    private val accountPreferenceCategory =
        fragment.requirePreference<PreferenceCategory>(R.string.pref_key_account_category)
    private val accountPreferenceUpdater =
        AccountPreferenceUpdater(
            preference = preferenceFirefoxAccount,
            scope = scope,
            httpClient = httpClient,
        )

    /**
     * Rufox has no Mozilla account: sign-in and account preferences are always hidden.
     */
    @Suppress("UNUSED_PARAMETER")
    fun updateAccountUIState(context: Context, profile: Profile?) {
        preferenceSignIn.isVisible = false
        preferenceSignIn.onPreferenceClickListener = null
        preferenceFirefoxAccount.isVisible = false
        preferenceFirefoxAccountAuthError.isVisible = false
        accountPreferenceCategory.isVisible = false
    }

    /** Cancel any running coroutine jobs for loading account images. */
    fun cancel() {
        accountPreferenceUpdater.cancel()
    }
}
