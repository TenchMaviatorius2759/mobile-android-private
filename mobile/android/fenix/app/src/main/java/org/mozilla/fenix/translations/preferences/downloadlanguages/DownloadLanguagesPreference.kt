package org.mozilla.fenix.translations.preferences.downloadlanguages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import mozilla.components.concept.engine.translate.ModelState
import mozilla.components.feature.downloads.FileSizeFormatter
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.translations.settings.TranslationActionRow
import org.mozilla.fenix.translations.settings.TranslationSectionTitle

@Composable
internal fun DownloadLanguagesPreference(
    modelItems: List<DownloadLanguageItemPreference>,
    fileSizeFormatter: FileSizeFormatter,
    isLoading: Boolean,
    hasError: Boolean,
    onItemClick: (DownloadLanguageItemPreference) -> Unit,
) {
    val (downloaded, available) = modelItems.partition { it.languageModel.status.isStoredModel() }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item("intro") {
                Text(
                    text = stringResource(R.string.rufox_translator_download_intro),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (hasError || isLoading || modelItems.isEmpty()) {
                item("state") {
                    Text(
                        text = stringResource(
                            when {
                                hasError -> R.string.download_languages_fetch_error_warning_text
                                isLoading -> R.string.rufox_translator_models_loading
                                else -> R.string.rufox_translator_models_empty
                            },
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        color = if (hasError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (downloaded.isNotEmpty()) {
                item("downloaded") {
                    Spacer(modifier = Modifier.height(6.dp))
                    TranslationSectionTitle(stringResource(R.string.download_languages_available_languages_preference))
                }
                itemsIndexed(downloaded, key = { _, model -> model.languageModel.language?.code ?: "all" }) { index, model ->
                    LanguageModelRow(
                        item = model,
                        fileSizeFormatter = fileSizeFormatter,
                        first = index == 0,
                        last = index == downloaded.lastIndex,
                        onClick = onItemClick,
                    )
                }
            }
            if (available.isNotEmpty()) {
                item("available") {
                    Spacer(modifier = Modifier.height(10.dp))
                    TranslationSectionTitle(stringResource(R.string.download_language_header_preference))
                }
                itemsIndexed(available, key = { _, model -> model.languageModel.language?.code ?: "all" }) { index, model ->
                    LanguageModelRow(
                        item = model,
                        fileSizeFormatter = fileSizeFormatter,
                        first = index == 0,
                        last = index == available.lastIndex,
                        onClick = onItemClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageModelRow(
    item: DownloadLanguageItemPreference,
    fileSizeFormatter: FileSizeFormatter,
    first: Boolean,
    last: Boolean,
    onClick: (DownloadLanguageItemPreference) -> Unit,
) {
    val status = item.languageModel.status
    val inProgress = status == ModelState.DOWNLOAD_IN_PROGRESS || status == ModelState.DELETION_IN_PROGRESS
    val label = when (item.type) {
        DownloadLanguageItemTypePreference.AllLanguages ->
            stringResource(R.string.download_language_all_languages_item_preference_to_delete)
        else -> item.languageModel.language?.let { it.localizedDisplayName ?: it.code } ?: return
    }
    val modelSize = item.languageModel.size?.let(fileSizeFormatter::formatSizeInBytes)
    val stateLabel = when (status) {
        ModelState.DOWNLOAD_IN_PROGRESS -> stringResource(R.string.rufox_translator_model_downloading)
        ModelState.DELETION_IN_PROGRESS -> stringResource(R.string.rufox_translator_model_deleting)
        ModelState.ERROR_DOWNLOAD -> stringResource(R.string.rufox_translator_model_download_retry)
        ModelState.ERROR_DELETION -> stringResource(R.string.rufox_translator_model_delete_retry)
        ModelState.DOWNLOADED -> if (item.enabled) {
            stringResource(R.string.rufox_translator_model_remove)
        } else {
            stringResource(R.string.download_languages_default_system_language_require_preference)
        }
        ModelState.NOT_DOWNLOADED -> stringResource(R.string.rufox_translator_model_download)
    }
    TranslationActionRow(
        label = label,
        description = listOfNotNull(stateLabel, modelSize).joinToString(" · "),
        icon = when {
            inProgress -> iconsR.drawable.mozac_ic_sync_24
            status.isStoredModel() -> iconsR.drawable.mozac_ic_delete_24
            else -> iconsR.drawable.mozac_ic_download_24
        },
        enabled = item.enabled && !inProgress,
        showChevron = false,
        first = first,
        last = last,
        onClick = { onClick(item) },
    )
}

internal fun ModelState.isStoredModel(): Boolean =
    this == ModelState.DOWNLOADED || this == ModelState.ERROR_DELETION || this == ModelState.DELETION_IN_PROGRESS

internal fun ModelState.needsDownload(): Boolean =
    this == ModelState.NOT_DOWNLOADED || this == ModelState.ERROR_DOWNLOAD
