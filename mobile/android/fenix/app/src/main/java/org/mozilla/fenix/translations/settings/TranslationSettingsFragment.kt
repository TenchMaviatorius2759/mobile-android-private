/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.TranslationsAction
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.support.base.feature.UserInteractionHandler
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.translations.RufoxTranslationProvider
import org.mozilla.fenix.translations.TranslationsAIControllableFeature
import org.mozilla.fenix.translations.TranslationsDialogAccessPoint
import org.mozilla.fenix.translations.TranslationsEnabledSettings

/** Rufox's unified settings for online and on-device translation. */
class TranslationSettingsFragment : Fragment(), UserInteractionHandler, SystemInsetsPaddedFragment {
    private val browserStore: BrowserStore by lazy { requireComponents.core.store }

    private val translationsFeature by lazy {
        TranslationsAIControllableFeature(
            settings = TranslationsEnabledSettings.dataStore(requireContext()),
            browserStore = browserStore,
        )
    }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_translator_title))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = content {
        FirefoxTheme {
            val components = requireComponents
            val translator = components.core.rufoxPageTranslator
            val changes by translator.changes.collectAsState()
            val provider = remember(changes) { translator.provider }
            val languageExclusions = remember(changes) { translator.neverTranslatedLanguages }
            val appSites = remember(changes) { translator.neverTranslated }
            val engineState by browserStore.observeAsComposableState { it.translationEngine }
            val engineSites = engineState.neverTranslateSites.orEmpty()
            val sites = mergeTranslationSiteExclusions(appSites, engineSites)
            val scope = rememberCoroutineScope()
            var allowMeteredDownloads by remember {
                mutableStateOf(components.settings.ignoreTranslationsDataSaverWarning)
            }
            var editingLanguages by rememberSaveable { mutableStateOf(false) }
            var editingSites by rememberSaveable { mutableStateOf(false) }

            TranslationSettings(
                state = RufoxTranslationSettingsState(
                    provider = provider,
                    localEnabled = engineState.isTranslationsEnabled,
                    offerLocalTranslation = engineState.offerTranslation,
                    allowMeteredDownloads = allowMeteredDownloads,
                    languageExclusions = languageExclusions.size,
                    siteExclusions = sites.size,
                ),
                onSelectProvider = { selected ->
                    translator.setProvider(selected)
                    if (selected == RufoxTranslationProvider.FIREFOX && !engineState.isTranslationsEnabled) {
                        scope.launch { translationsFeature.set(true) }
                    }
                },
                onToggleLocal = { enabled -> scope.launch { translationsFeature.set(enabled) } },
                onOfferLocalTranslation = { enabled ->
                    components.settings.offerTranslation = enabled
                    browserStore.dispatch(TranslationsAction.UpdateGlobalOfferTranslateSettingAction(enabled))
                },
                onAllowMeteredDownloads = { enabled ->
                    allowMeteredDownloads = enabled
                    components.settings.ignoreTranslationsDataSaverWarning = enabled
                },
                onOpenModels = {
                    findNavController().navigate(
                        TranslationSettingsFragmentDirections
                            .actionTranslationSettingsFragmentToDownloadLanguagesPreferenceFragment(),
                    )
                },
                onOpenAutomatic = {
                    findNavController().navigate(
                        TranslationSettingsFragmentDirections
                            .actionTranslationSettingsFragmentToAutomaticTranslationPreferenceFragment(),
                    )
                },
                onOpenLanguageExclusions = { editingLanguages = true },
                onOpenSiteExclusions = { editingSites = true },
            )

            if (editingLanguages) {
                RufoxLanguageExclusionsDialog(
                    selected = languageExclusions,
                    onChange = translator::setNeverTranslateLanguage,
                    onDismiss = { editingLanguages = false },
                )
            }
            if (editingSites) {
                RufoxSiteExclusionsDialog(
                    sites = sites.keys.toList(),
                    onAdd = { url -> translator.setNeverTranslate(url, true) },
                    onRemove = { host ->
                        translator.setNeverTranslate("https://$host", false)
                        sites[host].orEmpty().filter(engineSites::contains).forEach { origin ->
                            browserStore.dispatch(TranslationsAction.RemoveNeverTranslateSiteAction(origin = origin))
                        }
                    },
                    onDismiss = { editingSites = false },
                )
            }
        }
    }

    override fun onBackPressed(): Boolean {
        val navController = findNavController()
        if (navController.previousBackStackEntry?.destination?.id != R.id.browserFragment) return false
        if (
            browserStore.state.translationEngine.isTranslationsEnabled &&
            requireComponents.core.rufoxPageTranslator.provider == RufoxTranslationProvider.FIREFOX
        ) {
            navController.navigate(
                TranslationSettingsFragmentDirections.actionTranslationSettingsFragmentToTranslationsDialogFragment(
                    translationsDialogAccessPoint = TranslationsDialogAccessPoint.TranslationsOptions,
                ),
            )
        } else {
            navController.popBackStack(R.id.browserFragment, false)
        }
        return true
    }
}
