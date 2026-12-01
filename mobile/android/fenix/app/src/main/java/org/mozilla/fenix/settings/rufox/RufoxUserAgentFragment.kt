/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Settings → Privacy and security → User-Agent: which browser Rufox introduces itself as.
 * Applies at once to new page loads, no restart needed.
 */
class RufoxUserAgentFragment : Fragment(), SystemInsetsPaddedFragment {

    private var selection by mutableStateOf(RufoxUserAgent.Selection(RufoxUserAgent.Preset.FIREFOX, ""))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selection = RufoxUserAgent.load(requireComponents.settings.preferences)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    RufoxUserAgentScreen(selection = selection, onChange = ::save)
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_user_agent_title))
    }

    private fun save(newSelection: RufoxUserAgent.Selection) {
        selection = newSelection
        RufoxUserAgent.save(requireComponents.settings.preferences, newSelection)
        val appContext = requireContext().applicationContext
        RufoxUserAgent.apply(requireComponents.core.engine, newSelection) {
            view?.post {
                Toast.makeText(appContext, R.string.rufox_gecko_prefs_set_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
private fun RufoxUserAgentScreen(
    selection: RufoxUserAgent.Selection,
    onChange: (RufoxUserAgent.Selection) -> Unit,
) {
    var editingCustom by remember { mutableStateOf(selection.preset == RufoxUserAgent.Preset.CUSTOM) }
    var draft by remember { mutableStateOf(selection.custom) }
    var showError by remember { mutableStateOf(false) }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.rufox_user_agent_help),
            modifier =
                Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        RufoxUserAgent.Preset.entries.forEach { preset ->
            val isCustom = preset == RufoxUserAgent.Preset.CUSTOM
            PresetRow(
                preset = preset,
                selected = if (isCustom) editingCustom else !editingCustom && selection.preset == preset,
                onClick = {
                    if (isCustom) {
                        editingCustom = true
                        if (RufoxUserAgent.isValid(selection.custom)) onChange(selection.copy(preset = preset))
                    } else {
                        editingCustom = false
                        showError = false
                        onChange(selection.copy(preset = preset))
                    }
                },
            )
        }

        if (editingCustom) {
            val trimmed = draft.trim()
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    showError = false
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                placeholder = { Text(text = "Mozilla/5.0 (…)") },
                isError = showError,
                supportingText = {
                    Text(
                        text =
                            if (showError) {
                                stringResource(R.string.rufox_user_agent_invalid, RufoxUserAgent.MAX_LENGTH)
                            } else {
                                stringResource(R.string.rufox_user_agent_custom_note)
                            },
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                minLines = 2,
            )
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                TextButton(
                    onClick = {
                        if (RufoxUserAgent.isValid(trimmed)) {
                            draft = trimmed
                            onChange(RufoxUserAgent.Selection(RufoxUserAgent.Preset.CUSTOM, trimmed))
                        } else {
                            showError = true
                        }
                    },
                    enabled = trimmed.isNotEmpty() &&
                        !(selection.preset == RufoxUserAgent.Preset.CUSTOM && selection.custom == trimmed),
                ) {
                    Text(text = stringResource(R.string.rufox_user_agent_save))
                }
            }
        }

        Text(
            text = stringResource(R.string.rufox_user_agent_applies),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PresetRow(preset: RufoxUserAgent.Preset, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(preset.label),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            preset.mobile?.let { userAgent ->
                Text(
                    text = userAgent,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
