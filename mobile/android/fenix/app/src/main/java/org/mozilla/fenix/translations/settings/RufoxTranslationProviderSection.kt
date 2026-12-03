/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.mozilla.fenix.R
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.translations.RufoxTranslationProvider

/**
 * Lets the user pick who translates pages: Google (the default) or Yandex in place, or Firefox on the device.
 * The choice is read by the translate button in the address bar and the "Translate" menu item.
 */
@Composable
internal fun RufoxTranslationProviderSection() {
    if (LocalInspectionMode.current) return
    val components = LocalContext.current.components
    val settings = components.settings
    var selected by remember { mutableStateOf(RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider)) }

    Column(modifier = Modifier.fillMaxWidth().selectableGroup().padding(top = 16.dp)) {
        Text(
            text = stringResource(R.string.rufox_translation_provider_header),
            modifier =
                Modifier
                    .padding(
                        horizontal = FirefoxTheme.layout.space.dynamic200,
                        vertical = FirefoxTheme.layout.space.static100,
                    )
                    .semantics { heading() },
            color = MaterialTheme.colorScheme.onSurface,
            style = FirefoxTheme.typography.headline8,
        )

        RufoxTranslationProvider.entries.forEach { provider ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = provider == selected,
                            role = Role.RadioButton,
                            onClick = {
                                selected = provider
                                settings.rufoxTranslationProvider = provider.id
                                components.core.rufoxPageTranslator.apply(components.core.engine)
                            },
                        )
                        .padding(horizontal = FirefoxTheme.layout.space.dynamic200, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = provider == selected, onClick = null)
                Column(modifier = Modifier.padding(start = 16.dp)) {
                    Text(
                        text = stringResource(provider.title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(provider.description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
