/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import mozilla.components.concept.engine.preferences.BrowserPreference
import org.mozilla.fenix.R

/**
 * The list of curated Gecko preferences.
 *
 * @param sections The preferences to show, grouped.
 * @param prefs Current values read from Gecko, keyed by preference name. Missing entries are shown
 * disabled until they load.
 * @param loadFailed Whether reading the values failed.
 * @param onToggle Invoked with a boolean preference and its new value.
 * @param onChoice Invoked with an integer preference and the chosen value.
 * @param onReset Invoked to clear the user value of a preference.
 * @param onFixTracking Invoked to set every tracking preference that is not safe to its safe value.
 * @param onOpenFullConfig Invoked to open the full about:config page.
 */
@Composable
internal fun RufoxGeckoPrefsScreen(
    sections: List<RufoxGeckoPrefSection>,
    prefs: Map<String, BrowserPreference<*>>,
    loadFailed: Boolean,
    onToggle: (String, Boolean) -> Unit,
    onChoice: (String, Int) -> Unit,
    onReset: (String) -> Unit,
    onFixTracking: () -> Unit,
    onOpenFullConfig: () -> Unit,
) {
    var choosing by remember { mutableStateOf<RufoxGeckoPref?>(null) }
    var showTrackingList by remember { mutableStateOf(false) }
    val unsafe = RufoxTrackingChecks.items.filter { !it.isSafe(prefs[it.name]) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "intro") {
            Text(
                text = stringResource(R.string.rufox_gecko_prefs_intro),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (loadFailed) {
            item(key = "error") {
                Text(
                    text = stringResource(R.string.rufox_gecko_prefs_load_failed),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        if (prefs.isNotEmpty()) {
            item(key = "tracking") {
                TrackingCheckCard(
                    unsafe = unsafe,
                    prefs = prefs,
                    expanded = showTrackingList,
                    onToggleExpanded = { showTrackingList = !showTrackingList },
                    onFix = onFixTracking,
                )
            }
        }

        sections.forEach { section ->
            item(key = "section-${section.title}") {
                Text(
                    text = stringResource(section.title),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(section.prefs, key = { it.name }) { pref ->
                PrefRow(
                    pref = pref,
                    value = prefs[pref.name],
                    onToggle = onToggle,
                    onOpenChoice = { choosing = it },
                    onReset = onReset,
                )
            }
            if (section.prefs.any { it.name == RufoxGeckoPrefsCatalog.ABOUT_CONFIG } &&
                prefs[RufoxGeckoPrefsCatalog.ABOUT_CONFIG]?.value == true
            ) {
                item(key = "open-full-config") {
                    FilledTonalButton(
                        onClick = onOpenFullConfig,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(R.string.rufox_gp_open_full_config))
                    }
                }
            }
        }
    }

    choosing?.let { pref ->
        val kind = pref.kind as? RufoxGeckoPref.Kind.Choice
        if (kind != null) {
            ChoiceDialog(
                pref = pref,
                kind = kind,
                current = prefs[pref.name]?.value as? Int,
                onPick = { value ->
                    choosing = null
                    onChoice(pref.name, value)
                },
                onDismiss = { choosing = null },
            )
        }
    }
}

@Composable
private fun TrackingCheckCard(
    unsafe: List<RufoxTrackingCheck>,
    prefs: Map<String, BrowserPreference<*>>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onFix: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.rufox_tracking_check_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text =
                if (unsafe.isEmpty()) {
                    stringResource(R.string.rufox_tracking_check_ok, RufoxTrackingChecks.items.size)
                } else {
                    pluralStringResource(R.plurals.rufox_tracking_check_found, unsafe.size, unsafe.size)
                },
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (unsafe.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (unsafe.isNotEmpty()) {
                TextButton(onClick = onFix) {
                    Text(text = stringResource(R.string.rufox_tracking_check_fix))
                }
            }
            TextButton(onClick = onToggleExpanded) {
                Text(
                    text =
                        stringResource(
                            if (expanded) R.string.rufox_tracking_check_hide else R.string.rufox_tracking_check_show,
                        ),
                )
            }
        }
        if (expanded) {
            RufoxTrackingChecks.items.forEach { check ->
                val safe = check.isSafe(prefs[check.name])
                Row(modifier = Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (safe) "✓" else "!",
                        modifier = Modifier.padding(end = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (safe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Text(
                        text = check.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrefRow(
    pref: RufoxGeckoPref,
    value: BrowserPreference<*>?,
    onToggle: (String, Boolean) -> Unit,
    onOpenChoice: (RufoxGeckoPref) -> Unit,
    onReset: (String) -> Unit,
) {
    val loaded = value != null
    val checked = value?.value as? Boolean ?: false
    val kind = pref.kind

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = loaded) {
                    when (kind) {
                        RufoxGeckoPref.Kind.Toggle -> onToggle(pref.name, !checked)
                        is RufoxGeckoPref.Kind.Choice -> onOpenChoice(pref)
                    }
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(pref.title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (kind is RufoxGeckoPref.Kind.Choice) {
                val current = value?.value as? Int
                val label = kind.options.firstOrNull { it.first == current }?.second
                Text(
                    text = label?.let { stringResource(it) } ?: current?.toString().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = stringResource(pref.description),
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = pref.name,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                )
                if (value?.hasUserChangedValue == true) {
                    TextButton(onClick = { onReset(pref.name) }) {
                        Text(text = stringResource(R.string.rufox_gecko_prefs_reset))
                    }
                }
            }
        }

        if (kind == RufoxGeckoPref.Kind.Toggle) {
            // The value comes back from Gecko asynchronously, and in the same pass the row grows a
            // "Reset" button. The Material switch could lose its thumb animation halfway through
            // that and stay drawn between on and off, so it's rebuilt in its final state instead.
            key(checked) {
                Switch(checked = checked, onCheckedChange = null, enabled = loaded)
            }
        }
    }
}

@Composable
private fun ChoiceDialog(
    pref: RufoxGeckoPref,
    kind: RufoxGeckoPref.Kind.Choice,
    current: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(pref.title)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                kind.options.forEach { (value, label) ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = value == current,
                                    role = Role.RadioButton,
                                    onClick = { onPick(value) },
                                )
                                .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == current, onClick = null)
                        Text(
                            text = stringResource(label),
                            modifier = Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}
