package org.mozilla.fenix.translations.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.rufox.rufoxSettingsSegmentShape
import org.mozilla.fenix.translations.RufoxTranslationProvider

@Immutable
internal data class RufoxTranslationSettingsState(
    val provider: RufoxTranslationProvider,
    val localEnabled: Boolean,
    val offerLocalTranslation: Boolean?,
    val allowMeteredDownloads: Boolean,
    val languageExclusions: Int,
    val siteExclusions: Int,
)

@Composable
internal fun TranslationSettings(
    state: RufoxTranslationSettingsState,
    onSelectProvider: (RufoxTranslationProvider) -> Unit,
    onToggleLocal: (Boolean) -> Unit,
    onOfferLocalTranslation: (Boolean) -> Unit,
    onAllowMeteredDownloads: (Boolean) -> Unit,
    onOpenModels: () -> Unit,
    onOpenAutomatic: () -> Unit,
    onOpenLanguageExclusions: () -> Unit,
    onOpenSiteExclusions: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item("provider") {
                ProviderSection(state.provider, onSelectProvider)
            }

            item("exceptions") {
                TranslationSection(stringResource(R.string.rufox_translator_exclusions)) {
                    TranslationActionRow(
                        label = stringResource(R.string.rufox_translator_language_exclusions),
                        description = exceptionCount(state.languageExclusions),
                        icon = iconsR.drawable.mozac_ic_translate_24,
                        first = true,
                        last = false,
                        onClick = onOpenLanguageExclusions,
                    )
                    TranslationActionRow(
                        label = stringResource(R.string.rufox_translator_site_exclusions),
                        description = exceptionCount(state.siteExclusions),
                        icon = iconsR.drawable.mozac_ic_globe_24,
                        first = false,
                        last = true,
                        onClick = onOpenSiteExclusions,
                    )
                }
            }

            item("offline") {
                TranslationSection(stringResource(R.string.rufox_translator_offline)) {
                    TranslationToggle(
                        label = stringResource(R.string.rufox_translator_local_enabled),
                        description = stringResource(R.string.rufox_translator_local_enabled_desc),
                        checked = state.localEnabled,
                        first = true,
                        last = false,
                        onChange = onToggleLocal,
                    )
                    TranslationActionRow(
                        label = stringResource(R.string.rufox_translator_models),
                        description = stringResource(R.string.rufox_translator_models_desc),
                        icon = iconsR.drawable.mozac_ic_download_24,
                        enabled = state.localEnabled,
                        first = false,
                        last = false,
                        onClick = onOpenModels,
                    )
                    TranslationActionRow(
                        label = stringResource(R.string.rufox_translator_auto_models),
                        description = stringResource(R.string.rufox_translator_auto_models_desc),
                        icon = iconsR.drawable.mozac_ic_translate_24,
                        enabled = state.localEnabled,
                        first = false,
                        last = false,
                        onClick = onOpenAutomatic,
                    )
                    TranslationToggle(
                        label = stringResource(R.string.translation_settings_offer_to_translate),
                        description = stringResource(R.string.rufox_translator_offer_local_desc),
                        checked = state.offerLocalTranslation == true,
                        enabled = state.localEnabled && state.offerLocalTranslation != null,
                        first = false,
                        last = false,
                        onChange = onOfferLocalTranslation,
                    )
                    TranslationToggle(
                        label = stringResource(R.string.translation_settings_always_download),
                        checked = state.allowMeteredDownloads,
                        enabled = state.localEnabled,
                        first = false,
                        last = true,
                        onChange = onAllowMeteredDownloads,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderSection(
    selected: RufoxTranslationProvider,
    onSelect: (RufoxTranslationProvider) -> Unit,
) {
    val providers = listOf(
        RufoxTranslationProvider.FIREFOX,
        RufoxTranslationProvider.GOOGLE,
        RufoxTranslationProvider.YANDEX,
    )
    TranslationSection(
        title = stringResource(R.string.rufox_translation_provider_header),
        modifier = Modifier.selectableGroup(),
    ) {
        providers.forEachIndexed { index, provider ->
            val isSelected = provider == selected
            val isLocal = provider == RufoxTranslationProvider.FIREFOX
            TranslationChoiceRow(
                label = stringResource(if (isLocal) R.string.rufox_translator_on_device else provider.title),
                description = stringResource(
                    if (isLocal) R.string.rufox_translator_on_device_desc else provider.description
                ),
                selected = isSelected,
                first = index == 0,
                last = index == providers.lastIndex,
                onClick = { onSelect(provider) },
            )
        }
    }
}

@Composable
internal fun TranslationChoiceRow(
    label: String,
    description: String,
    selected: Boolean,
    first: Boolean = true,
    last: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        shape = rufoxSettingsSegmentShape(first = first, last = last),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            TranslationRowText(
                label = label,
                description = description,
                modifier = Modifier.weight(1f),
                selected = selected,
            )
        }
    }
}

@Composable
internal fun TranslationSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TranslationSectionTitle(title)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun TranslationSectionTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
internal fun TranslationActionRow(
    label: String,
    description: String?,
    @DrawableRes icon: Int,
    enabled: Boolean = true,
    showChevron: Boolean = true,
    first: Boolean = true,
    last: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        shape = rufoxSettingsSegmentShape(first = first, last = last),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconAlpha = if (enabled) 1f else 0.38f
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = iconAlpha),
            )
            TranslationRowText(label, description, modifier = Modifier.weight(1f), enabled = enabled)
            if (showChevron) {
                Icon(
                    painterResource(iconsR.drawable.mozac_ic_chevron_right_16),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = iconAlpha),
                )
            }
        }
    }
}

@Composable
private fun TranslationToggle(
    label: String,
    checked: Boolean,
    description: String? = null,
    enabled: Boolean = true,
    first: Boolean = true,
    last: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Surface(
        shape = rufoxSettingsSegmentShape(first = first, last = last),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TranslationRowText(label, description, modifier = Modifier.weight(1f), enabled = enabled)
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
private fun TranslationRowText(
    label: String,
    description: String?,
    modifier: Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    val alpha = if (enabled) 1f else 0.38f
    val labelColor =
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    val descriptionColor =
        if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = labelColor.copy(alpha = alpha))
        if (description != null) {
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = descriptionColor.copy(alpha = alpha),
            )
        }
    }
}

@Composable
private fun exceptionCount(count: Int): String =
    if (count == 0) {
        stringResource(R.string.rufox_translator_no_exclusions)
    } else {
        pluralStringResource(R.plurals.rufox_translator_exclusion_count, count, count)
    }
