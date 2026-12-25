package org.mozilla.fenix.settings

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.result.ActivityResultLauncher
import androidx.biometric.BiometricManager
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import org.mozilla.fenix.GleanMetrics.PrivateBrowsingLocked
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.R
import org.mozilla.fenix.components.DefaultPendingIntentFactory
import org.mozilla.fenix.components.DefaultShortcutManagerCompatWrapper
import org.mozilla.fenix.components.PrivateShortcutCreateManager
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.registerForActivityResult
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.settings.biometric.DefaultBiometricUtils
import org.mozilla.fenix.settings.biometric.ext.isAuthenticatorAvailable
import org.mozilla.fenix.settings.biometric.ext.isDeviceLockCapable

class PrivateBrowsingFragment : PreferenceFragmentCompat(), SystemInsetsPaddedFragment {
    private lateinit var startForResult: ActivityResultLauncher<Intent>

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.preferences_private_browsing_options))
        updatePreferences()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.private_browsing_preferences, rootKey)
        startForResult =
            registerForActivityResult(
                onFailure = { PrivateBrowsingLocked.authFailure.record() },
                onSuccess = { onSuccessfulAuthenticationUsingFallbackPrompt() },
            )
        updatePreferences()
    }

    @Suppress("CognitiveComplexMethod")
    private fun updatePreferences() {
        val biometricManager = BiometricManager.from(requireContext())
        val deviceCapable = biometricManager.isDeviceLockCapable()
        val userHasEnabledCapability = biometricManager.isAuthenticatorAvailable()

        requirePreference<Preference>(R.string.pref_key_add_private_browsing_shortcut).apply {
            setOnPreferenceClickListener {
                val privateShortcutCreateManager =
                    PrivateShortcutCreateManager(
                        shortcutManagerWrapper = DefaultShortcutManagerCompatWrapper(),
                        pendingIntentFactory = DefaultPendingIntentFactory(),
                    )
                privateShortcutCreateManager.createPrivateShortcut(requireContext())
                true
            }
        }

        val askExternalLinkModePref =
            requirePreference<SwitchPreferenceCompat>(R.string.pref_key_rufox_ask_external_link_mode)
        val openLinksPrivatePref =
            requirePreference<SwitchPreferenceCompat>(R.string.pref_key_open_links_in_a_private_tab)

        askExternalLinkModePref.apply {
            isChecked =
                context.components.settings.rufoxAskExternalLinkMode &&
                    !context.components.settings.openLinksInAPrivateTab
            setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                context.components.settings.rufoxAskExternalLinkMode = enabled
                if (enabled && context.components.settings.openLinksInAPrivateTab) {
                    context.components.settings.openLinksInAPrivateTab = false
                    openLinksPrivatePref.isChecked = false
                }
                true
            }
        }

        openLinksPrivatePref.apply {
            isChecked = context.components.settings.openLinksInAPrivateTab
            setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                context.components.settings.openLinksInAPrivateTab = enabled
                if (enabled && context.components.settings.rufoxAskExternalLinkMode) {
                    context.components.settings.rufoxAskExternalLinkMode = false
                    askExternalLinkModePref.isChecked = false
                }
                true
            }
        }

        requirePreference<SwitchPreferenceCompat>(R.string.pref_key_allow_screenshots_in_private_mode).apply {
            isEnabled =
                !(context.components.settings.privateBrowsingModeLocked && biometricManager.isAuthenticatorAvailable())
            onPreferenceChangeListener =
                object : SharedPreferenceUpdater() {
                    override fun onPreferenceChange(preference: Preference, newValue: Any?): Boolean {
                        if (
                            (activity as? HomeActivity)?.browsingModeManager?.mode?.isPrivate == true &&
                                newValue == false
                        ) {
                            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        } else {
                            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }
                        return super.onPreferenceChange(preference, newValue)
                    }
                }
        }

        requirePreference<PreferenceCategory>(R.string.pref_key_pbm_lock_category_divider).apply {
            isVisible =
                deviceCapable &&
                    !userHasEnabledCapability &&
                    context.components.settings.privateBrowsingLockedFeatureEnabled
        }

        requirePreference<SwitchPreferenceCompat>(R.string.pref_key_private_browsing_locked_enabled).apply {
            isChecked =
                context.components.settings.privateBrowsingModeLocked && biometricManager.isAuthenticatorAvailable()
            isVisible = context.components.settings.privateBrowsingLockedFeatureEnabled && deviceCapable
            isEnabled = userHasEnabledCapability

            setOnPreferenceChangeListener { preference, newValue ->
                val pbmLockEnabled = newValue as? Boolean ?: return@setOnPreferenceChangeListener false

                val titleRes =
                    if (pbmLockEnabled) {
                        R.string.pbm_authentication_enable_lock
                    } else {
                        R.string.pbm_authentication_disable_lock
                    }

                DefaultBiometricUtils.bindBiometricsCredentialsPromptOrShowWarning(
                    titleRes = titleRes,
                    view = requireView(),
                    onShowPinVerification = { intent -> startForResult.launch(intent) },
                    onAuthSuccess = {
                        onSuccessfulAuthenticationUsingPrimaryPrompt(
                            pbmLockEnabled = pbmLockEnabled,
                            preference = preference,
                        )
                    },
                    onAuthFailure = { PrivateBrowsingLocked.authFailure.record() },
                )

                PrivateBrowsingLocked.promptShown.record()
                false
            }
        }

        requirePreference<Preference>(R.string.pref_key_private_browsing_lock_device_feature_enabled).apply {
            isVisible =
                deviceCapable &&
                    !userHasEnabledCapability &&
                    context.components.settings.privateBrowsingLockedFeatureEnabled

            setOnPreferenceClickListener {
                context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                true
            }
        }
    }

    private fun onSuccessfulAuthenticationUsingFallbackPrompt() {
        PrivateBrowsingLocked.authSuccess.record()

        val newValue = !requireComponents.settings.privateBrowsingModeLocked
        recordPbmLockFeatureEnabledStateTelemetry(newValue)
        requireComponents.settings.privateBrowsingModeLocked = newValue
        requirePreference<SwitchPreferenceCompat>(R.string.pref_key_private_browsing_locked_enabled).apply {
            isChecked = !isChecked
        }
        updateScreenshotPreference(newValue)
    }

    private fun onSuccessfulAuthenticationUsingPrimaryPrompt(
        pbmLockEnabled: Boolean,
        preference: Preference,
    ) {
        PrivateBrowsingLocked.authSuccess.record()

        recordPbmLockFeatureEnabledStateTelemetry(pbmLockEnabled)
        requireComponents.settings.privateBrowsingModeLocked = pbmLockEnabled
        (preference as? SwitchPreferenceCompat)?.isChecked = pbmLockEnabled
        updateScreenshotPreference(pbmLockEnabled)
    }

    private fun recordPbmLockFeatureEnabledStateTelemetry(pbmLockEnabled: Boolean) {
        if (pbmLockEnabled) {
            PrivateBrowsingLocked.featureEnabled.record()
        } else {
            PrivateBrowsingLocked.featureDisabled.record()
        }
    }

    private fun updateScreenshotPreference(pbmLockEnabled: Boolean) {
        requirePreference<SwitchPreferenceCompat>(R.string.pref_key_allow_screenshots_in_private_mode).apply {
            if (pbmLockEnabled) {
                requireComponents.settings.allowScreenshotsInPrivateMode = false
                isChecked = false
                if ((activity as? HomeActivity)?.browsingModeManager?.mode?.isPrivate == true) {
                    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            isEnabled = !pbmLockEnabled
        }
    }
}
