/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import java.net.IDN
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.settings.rufox.RufoxEditHostDialog
import org.mozilla.fenix.theme.FirefoxTheme

/** Settings screen for site color scheme, optional Dark Reader, and site exceptions. */
class RufoxDarkModeFragment : Fragment(), SystemInsetsPaddedFragment {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val controller = requireComponents.core.rufoxDarkMode
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    var mode by remember { mutableStateOf(controller.mode) }
                    var recolorSites by remember { mutableStateOf(controller.recolorSites) }
                    var exceptions by remember { mutableStateOf(controller.exceptions.sorted()) }
                    var resistsFingerprinting by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        controller.checkFingerprintingResistance { resistsFingerprinting = it }
                    }
                    RufoxDarkModeScreen(
                        mode = mode,
                        recolorSites = recolorSites,
                        resistsFingerprinting = resistsFingerprinting,
                        exceptions = exceptions,
                        onModeSelected = {
                            controller.setMode(it)
                            mode = it
                        },
                        onRecolorSitesChanged = {
                            controller.setRecolorSites(it)
                            recolorSites = it
                        },
                        onAddException = { host ->
                            val added = RufoxDarkModeController.normalizeHost(host) != null
                            if (added) {
                                controller.setExcluded(host, excluded = true)
                                exceptions = controller.exceptions.sorted()
                            }
                            added
                        },
                        onRemoveException = { host ->
                            controller.setExcluded(host, excluded = false)
                            exceptions = controller.exceptions.sorted()
                        },
                        onEditException = { old, new ->
                            if (controller.replaceException(old, new))
                                exceptions = controller.exceptions.sorted()
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_dark_mode_title))
    }
}

@Composable
private fun RufoxDarkModeScreen(
    mode: RufoxSiteDarkMode,
    recolorSites: Boolean,
    resistsFingerprinting: Boolean,
    exceptions: List<String>,
    onModeSelected: (RufoxSiteDarkMode) -> Unit,
    onRecolorSitesChanged: (Boolean) -> Unit,
    onAddException: (String) -> Boolean,
    onRemoveException: (String) -> Unit,
    onEditException: (old: String, new: String) -> Unit,
) {
    var newHost by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var invalid by remember { mutableStateOf(false) }
    val add = {
        if (onAddException(newHost)) {
            newHost = ""
            invalid = false
        } else {
            invalid = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        if (resistsFingerprinting && mode == RufoxSiteDarkMode.DARK) {
            item(key = "rfp-warning") {
                Text(
                    text = stringResource(R.string.rufox_dark_mode_rfp_warning),
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(16.dp)
                            .background(
                                MaterialTheme.colorScheme.errorContainer,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        item(key = "site-theme-modes") {
            Column(modifier = Modifier.selectableGroup()) {
                RufoxSiteDarkMode.entries.forEach { option ->
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .selectable(
                                    selected = option == mode,
                                    role = Role.RadioButton,
                                    onClick = { onModeSelected(option) },
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == mode, onClick = null)
                        SiteThemeText(
                            title = stringResource(option.title),
                            description = stringResource(option.description),
                            modifier = Modifier.weight(1f).padding(start = 16.dp),
                        )
                    }
                }
            }
        }

        if (mode == RufoxSiteDarkMode.DARK) {
            item(key = "site-theme-recolor") {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .padding(start = 32.dp, end = 16.dp, top = 4.dp)
                            .clip(MaterialTheme.shapes.extraLarge)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = recolorSites,
                                role = Role.Switch,
                                onValueChange = onRecolorSitesChanged,
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SiteThemeText(
                        title = stringResource(R.string.rufox_dark_mode_recolor),
                        description = stringResource(R.string.rufox_dark_mode_recolor_desc),
                        modifier = Modifier.weight(1f).padding(end = 16.dp),
                    )
                    Switch(checked = recolorSites, onCheckedChange = null)
                }
            }
        }

        item(key = "exceptions-header") {
            Text(
                text = stringResource(R.string.rufox_dark_mode_exceptions),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.rufox_dark_mode_exceptions_desc),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "exceptions-add") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newHost,
                    onValueChange = {
                        newHost = it
                        invalid = false
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    isError = invalid,
                    placeholder = { Text(text = "example.com") },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                TextButton(onClick = add, enabled = newHost.isNotBlank()) {
                    Text(text = stringResource(R.string.rufox_dark_mode_add))
                }
            }
        }
        items(exceptions, key = { "host-$it" }) { host ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayHost(host),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = { editing = host }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                        contentDescription =
                            stringResource(R.string.rufox_ministry_domain_edit, displayHost(host)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onRemoveException(host) }) {
                    Text(text = stringResource(R.string.rufox_dark_mode_remove))
                }
            }
        }
    }

    editing?.let { host ->
        RufoxEditHostDialog(
            initial = displayHost(host),
            normalize = RufoxDarkModeController::normalizeHost,
            onSave = { edited ->
                editing = null
                if (edited != host) onEditException(host, edited)
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SiteThemeText(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Shows international domains (.рф and others) in their own letters, not punycode. */
private fun displayHost(host: String): String = runCatching {
    IDN.toUnicode(host)
}
    .getOrDefault(host)
