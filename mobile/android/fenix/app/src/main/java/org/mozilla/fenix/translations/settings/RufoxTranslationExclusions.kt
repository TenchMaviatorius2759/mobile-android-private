package org.mozilla.fenix.translations.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.net.URI
import java.text.Collator
import java.util.Locale
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.settings.rufox.rufoxSettingsSegmentShape
import org.mozilla.fenix.translations.preferences.nevertranslatesite.NeverTranslateSiteDialogPreference
import org.mozilla.fenix.translations.translationLanguageCode

@Composable
internal fun RufoxLanguageExclusionsDialog(
    selected: Set<String>,
    onChange: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val locale = Locale.getDefault()
    val choices = remember(locale, selected) { translationLanguages(locale, selected) }
    val query = search.trim()
    val displayed = remember(choices, query) {
        choices.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.nativeLabel.contains(query, ignoreCase = true) ||
                it.code.equals(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rufox_translator_language_exclusions)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.rufox_translator_language_exclusions_desc))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text(stringResource(R.string.rufox_translator_search_languages)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                if (displayed.isEmpty()) {
                    Text(stringResource(R.string.rufox_translator_no_languages))
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp).weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        itemsIndexed(displayed, key = { _, item -> item.code }) { index, item ->
                            val checked = item.code in selected
                            Surface(
                                color = if (checked) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                shape = rufoxSettingsSegmentShape(
                                    first = index == 0,
                                    last = index == displayed.lastIndex,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .toggleable(checked, role = Role.Checkbox, onValueChange = { onChange(item.code, it) })
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = null)
                                    Text(item.label, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

@Composable
internal fun RufoxSiteExclusionsDialog(
    sites: List<String>,
    onAdd: (String) -> Boolean,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var site by rememberSaveable { mutableStateOf("") }
    var invalidSite by rememberSaveable { mutableStateOf(false) }
    var siteToRemove by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rufox_translator_site_exclusions)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rufox_translator_site_exclusions_desc))
                OutlinedTextField(
                    value = site,
                    onValueChange = {
                        site = it
                        invalidSite = false
                    },
                    label = { Text(stringResource(R.string.rufox_translator_site_example)) },
                    isError = invalidSite,
                    supportingText = if (invalidSite) {
                        { Text(stringResource(R.string.rufox_translator_site_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    singleLine = true,
                )
                FilledTonalButton(
                    enabled = site.isNotBlank(),
                    onClick = {
                        val input = site.trim()
                        val url = if ("://" in input) input else "https://$input"
                        if (onAdd(url)) {
                            site = ""
                            invalidSite = false
                        } else {
                            invalidSite = true
                        }
                    },
                ) { Text(stringResource(R.string.rufox_translator_site_add)) }
                if (sites.isEmpty()) {
                    Text(stringResource(R.string.rufox_translator_no_exclusions))
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp).weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        itemsIndexed(sites, key = { _, host -> host }) { index, host ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = rufoxSettingsSegmentShape(
                                    first = index == 0,
                                    last = index == sites.lastIndex,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(host, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    IconButton(onClick = { siteToRemove = host }) {
                                        Icon(
                                            painterResource(iconsR.drawable.mozac_ic_delete_24),
                                            contentDescription = stringResource(R.string.rufox_translator_site_remove, host),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
    siteToRemove?.let { host ->
        NeverTranslateSiteDialogPreference(
            websiteUrl = host,
            onConfirmDelete = {
                siteToRemove = null
                onRemove(host)
            },
            onCancel = { siteToRemove = null },
        )
    }
}

private data class TranslationLanguageChoice(val code: String, val label: String, val nativeLabel: String)

private fun translationLanguages(locale: Locale, selected: Set<String>): List<TranslationLanguageChoice> {
    val collator = Collator.getInstance(locale)
    return (Locale.getISOLanguages().asSequence() + Locale.getAvailableLocales().asSequence().map { it.language } + selected)
        .mapNotNull { translationLanguageCode(Locale.forLanguageTag(it).toLanguageTag()) }
        .distinct()
        .map { code ->
            val language = Locale.forLanguageTag(code)
            val label = language.getDisplayLanguage(locale).ifBlank { code }
            TranslationLanguageChoice(code, label, language.getDisplayLanguage(language))
        }.sortedWith { first, second -> collator.compare(first.label, second.label) }.toList()
}

internal fun mergeTranslationSiteExclusions(
    appSites: Set<String>,
    engineSites: Collection<String>,
): Map<String, List<String>> =
    (appSites + engineSites)
        .groupBy { value ->
            val origin = if ("://" in value) value else "https://$value"
            runCatching { URI(origin).host }.getOrNull()?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: value
        }
        .toSortedMap()
