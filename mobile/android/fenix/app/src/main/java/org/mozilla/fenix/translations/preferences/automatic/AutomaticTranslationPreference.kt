package org.mozilla.fenix.translations.preferences.automatic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import java.util.Locale
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import mozilla.components.concept.engine.translate.Language
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.translations.settings.TranslationActionRow

@Composable
fun AutomaticTranslationPreference(
    automaticTranslationListPreferences: List<AutomaticTranslationItemPreference>,
    hasLanguageError: Boolean = false,
    onItemClick: (AutomaticTranslationItemPreference) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.automatic_translation_header_preference),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (hasLanguageError) {
                item {
                    Text(
                        text = stringResource(R.string.automatic_translation_error_warning_text),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            itemsIndexed(automaticTranslationListPreferences, key = { _, item -> item.language.code }) { index, item ->
                TranslationActionRow(
                    label = item.language.localizedDisplayName ?: item.language.code,
                    description = stringResource(item.automaticTranslationOptionPreference.titleId),
                    icon = iconsR.drawable.mozac_ic_translate_24,
                    first = index == 0,
                    last = index == automaticTranslationListPreferences.lastIndex,
                    onClick = { onItemClick(item) },
                )
            }
        }
    }
}

@Composable
internal fun getAutomaticTranslationListPreferences(): List<AutomaticTranslationItemPreference> {
    return mutableListOf<AutomaticTranslationItemPreference>().apply {
        add(
            AutomaticTranslationItemPreference(
                language = Language(Locale.ENGLISH.toLanguageTag(), Locale.ENGLISH.displayLanguage),
                automaticTranslationOptionPreference = AutomaticTranslationOptionPreference.AlwaysTranslate(),
            )
        )
        add(
            AutomaticTranslationItemPreference(
                language = Language(Locale.FRANCE.toLanguageTag(), Locale.FRANCE.displayLanguage),
                automaticTranslationOptionPreference = AutomaticTranslationOptionPreference.OfferToTranslate(),
            )
        )
        add(
            AutomaticTranslationItemPreference(
                language = Language(Locale.GERMAN.toLanguageTag(), Locale.GERMAN.displayLanguage),
                automaticTranslationOptionPreference = AutomaticTranslationOptionPreference.NeverTranslate(),
            )
        )
        add(
            AutomaticTranslationItemPreference(
                language = Language(Locale.ITALIAN.toLanguageTag(), Locale.ITALIAN.displayLanguage),
                automaticTranslationOptionPreference = AutomaticTranslationOptionPreference.AlwaysTranslate(),
            )
        )
    }
}

@Preview
@Composable
private fun AutomaticTranslationPreferencePreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        AutomaticTranslationPreference(
            automaticTranslationListPreferences = getAutomaticTranslationListPreferences(),
            onItemClick = {},
        )
    }
}

@Preview
@Composable
private fun AutomaticTranslationPreferenceErrorPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        AutomaticTranslationPreference(
            automaticTranslationListPreferences = getAutomaticTranslationListPreferences(),
            hasLanguageError = true,
            onItemClick = {},
        )
    }
}
