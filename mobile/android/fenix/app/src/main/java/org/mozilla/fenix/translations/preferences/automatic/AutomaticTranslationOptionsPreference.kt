/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations.preferences.automatic

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.translations.settings.TranslationChoiceRow
import org.mozilla.fenix.translations.settings.TranslationSection

/**
 * Firefox Automatic Translation Options preference screen.
 *
 * @param selectedOption Selected option that will come from the translations engine.
 * @param onItemClick Invoked when the user clicks on a [AutomaticTranslationOptionPreference] from the list.
 */
@Composable
fun AutomaticTranslationOptionsPreference(
    selectedOption: AutomaticTranslationOptionPreference,
    onItemClick: (AutomaticTranslationOptionPreference) -> Unit,
) {
    val options = listOf(
        AutomaticTranslationOptionPreference.OfferToTranslate(),
        AutomaticTranslationOptionPreference.AlwaysTranslate(),
        AutomaticTranslationOptionPreference.NeverTranslate(),
    )

    Surface(modifier = Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                TranslationSection(
                    title = stringResource(R.string.rufox_translator_auto_models),
                    modifier = Modifier.selectableGroup(),
                ) {
                    options.forEach { option ->
                        TranslationChoiceRow(
                            label = stringResource(option.titleId),
                            description = stringResource(option.summaryId.first(), stringResource(option.summaryId.last())),
                            selected = selectedOption == option,
                            onClick = { onItemClick(option) },
                        )
                    }
                }
            }
        }
    }
}

@Preview
@Composable
private fun AutomaticTranslationOptionsPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        AutomaticTranslationOptionsPreference(
            selectedOption = AutomaticTranslationOptionPreference.AlwaysTranslate(),
            onItemClick = {},
        )
    }
}
