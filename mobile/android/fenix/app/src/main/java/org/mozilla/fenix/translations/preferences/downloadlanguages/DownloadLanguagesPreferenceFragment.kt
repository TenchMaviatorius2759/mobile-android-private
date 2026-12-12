/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations.preferences.downloadlanguages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.navigation.fragment.findNavController
import java.util.Locale
import mozilla.components.browser.state.action.TranslationsAction
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.translate.LanguageModel
import mozilla.components.concept.engine.translate.ModelManagementOptions
import mozilla.components.concept.engine.translate.ModelOperation
import mozilla.components.concept.engine.translate.ModelState
import mozilla.components.concept.engine.translate.OperationLevel
import mozilla.components.concept.engine.translate.TranslationError
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.support.base.feature.ViewBoundFeatureWrapper
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.AccessibilityUtils.moveFocusToBackNavButton

/** A fragment displaying Download Languages screen. */
class DownloadLanguagesPreferenceFragment : Fragment(), SystemInsetsPaddedFragment {
    private val downloadLanguagesFeature = ViewBoundFeatureWrapper<DownloadLanguagesFeature>()
    private var isDataSaverEnabledAndWifiDisabled = false
    private val browserStore: BrowserStore by lazy { requireComponents.core.store }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_translator_models))
    }

    @Suppress("CognitiveComplexMethod")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ) = content {
        FirefoxTheme {
            val engineState = browserStore.observeAsComposableState { it.translationEngine }.value
            DownloadLanguagesPreference(
                modelItems = getDownloadLanguageItemsPreference(engineState.languageModels),
                fileSizeFormatter = requireComponents.core.fileSizeFormatter,
                isLoading = engineState.languageModels == null,
                hasError = engineState.engineError is TranslationError.ModelCouldNotRetrieveError,
                onItemClick = { downloadLanguageItemPreference ->
                    if (
                        downloadLanguageItemPreference.languageModel.status == ModelState.DOWNLOADED ||
                            shouldShowPrefDownloadLanguageFileDialog(downloadLanguageItemPreference)
                    ) {
                        var size = 0L
                        downloadLanguageItemPreference.languageModel.size?.let { size = it }

                        findNavController()
                            .navigate(
                                DownloadLanguagesPreferenceFragmentDirections
                                    .actionDownloadLanguagesPreferenceToDownloadLanguagesDialogPreference(
                                        modelState = if (downloadLanguageItemPreference.languageModel.status.needsDownload()) {
                                            ModelState.NOT_DOWNLOADED
                                        } else {
                                            ModelState.DOWNLOADED
                                        },
                                        itemType = downloadLanguageItemPreference.type,
                                        languageCode = downloadLanguageItemPreference.languageModel.language?.code,
                                        languageDisplayName =
                                            downloadLanguageItemPreference.languageModel.language?.localizedDisplayName,
                                        modelSize = size,
                                    )
                            )
                    } else {
                        if (downloadLanguageItemPreference.type == DownloadLanguageItemTypePreference.AllLanguages) {
                            val options =
                                ModelManagementOptions(
                                    operation = ModelOperation.DELETE,
                                    operationLevel = OperationLevel.ALL,
                                )
                            browserStore.dispatch(TranslationsAction.ManageLanguageModelsAction(options = options))
                        } else {
                            deleteOrDownloadModel(downloadLanguageItemPreference)
                        }

                        val activity = activity as? AppCompatActivity
                        if (activity != null) {
                            moveFocusToBackNavButton(activity)
                        }
                    }
                },
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        downloadLanguagesFeature.set(
            feature =
                DownloadLanguagesFeature(
                    context = requireContext(),
                    wifiConnectionMonitor = requireContext().components.wifiConnectionMonitor,
                    onDataSaverAndWifiChanged = {
                        isDataSaverEnabledAndWifiDisabled = it
                    },
                ),
            owner = this,
            view = view,
        )
    }

    private fun deleteOrDownloadModel(downloadLanguageItemPreference: DownloadLanguageItemPreference) {
        val options =
            ModelManagementOptions(
                languageToManage = downloadLanguageItemPreference.languageModel.language?.code,
                operation =
                    if (downloadLanguageItemPreference.languageModel.status.needsDownload()) {
                        ModelOperation.DOWNLOAD
                    } else {
                        ModelOperation.DELETE
                    },
                operationLevel = OperationLevel.LANGUAGE,
            )
        browserStore.dispatch(TranslationsAction.ManageLanguageModelsAction(options = options))
    }

    private fun getDownloadLanguageItemsPreference(
        languageModels: List<LanguageModel>?,
    ): List<DownloadLanguageItemPreference> {
        val models = languageModels.orEmpty().filter { it.language != null }
        val downloaded = models.filter { it.status.isStoredModel() }
        val hasDependentModels = downloaded.any { it.language?.code != Locale.ENGLISH.language }
        return buildList {
            if (downloaded.isNotEmpty() && downloaded.none { it.status == ModelState.DELETION_IN_PROGRESS }) {
                add(
                    DownloadLanguageItemPreference(
                        languageModel = LanguageModel(
                            status = ModelState.DOWNLOADED,
                            size = downloaded.sumOf { it.size ?: 0L },
                        ),
                        type = DownloadLanguageItemTypePreference.AllLanguages,
                    ),
                )
            }
            models.sortedBy { it.language?.localizedDisplayName }.forEach { model ->
                val isPivot = model.language?.code == Locale.ENGLISH.language
                add(
                    DownloadLanguageItemPreference(
                        languageModel = model,
                        type = if (isPivot) {
                            DownloadLanguageItemTypePreference.PivotLanguage
                        } else {
                            DownloadLanguageItemTypePreference.GeneralLanguage
                        },
                        enabled = !isPivot || !hasDependentModels || model.status.needsDownload(),
                    ),
                )
            }
        }
    }

    private fun shouldShowPrefDownloadLanguageFileDialog(
        item: DownloadLanguageItemPreference,
    ) =
        item.languageModel.status.needsDownload() &&
            isDataSaverEnabledAndWifiDisabled &&
            !requireComponents.settings.ignoreTranslationsDataSaverWarning
}
