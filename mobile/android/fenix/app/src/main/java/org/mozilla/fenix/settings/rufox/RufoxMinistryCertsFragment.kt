/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.preferences.Branch
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import mozilla.components.ui.icons.R as iconsR

/**
 * Settings → Privacy and security → Ministry certificates: for which sites Rufox trusts the Russian
 * Ministry of Digital Development root. Zones .ru, .рф and .su can be switched off one by one, and up
 * to 100 own domains added. The list is a Gecko pref, so it applies to new connections at once.
 */
@OptIn(ExperimentalAndroidComponentsApi::class)
class RufoxMinistryCertsFragment : Fragment(), SystemInsetsPaddedFragment {

    private var trust by mutableStateOf<RufoxMinistryTrust?>(null)

    private val engine by lazy { requireComponents.core.engine }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    trust?.let { current ->
                        RufoxMinistryCertsScreen(trust = current, onChange = ::save)
                    }
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_ministry_title))
        engine.getBrowserPrefs(
            prefs = listOf(RufoxMinistryTrust.PREF),
            onSuccess = { prefs ->
                val value = prefs.firstOrNull()?.value as? String
                onMain { trust = RufoxMinistryTrust.fromPref(value) }
            },
            onError = { onMain { trust = RufoxMinistryTrust.fromPref(null) } },
        )
    }

    private fun save(newTrust: RufoxMinistryTrust) {
        trust = newTrust
        engine.setBrowserPref(
            RufoxMinistryTrust.PREF,
            newTrust.toPref(),
            Branch.USER,
            onSuccess = {},
            onError = {
                onMain {
                    context?.let { Toast.makeText(it, R.string.rufox_gecko_prefs_set_failed, Toast.LENGTH_SHORT).show() }
                }
            },
        )
    }

    private fun onMain(block: () -> Unit) {
        viewLifecycleOwnerLiveData.value?.lifecycleScope?.launch(Dispatchers.Main) { block() }
    }
}

@Composable
private fun RufoxMinistryCertsScreen(
    trust: RufoxMinistryTrust,
    onChange: (RufoxMinistryTrust) -> Unit,
) {
    val context = LocalContext.current
    val certificates = remember { RufoxMinistryCertInfo.load(context) }
    var newDomain by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var showDetails by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }

    val add = {
        val domain = RufoxMinistryTrust.normalizeDomain(newDomain)
        error = when {
            domain == null -> R.string.rufox_ministry_domain_invalid
            trust.domains.size >= RufoxMinistryTrust.MAX_DOMAINS -> R.string.rufox_ministry_domain_limit
            else -> null
        }
        if (domain != null && error == null) {
            if (domain !in trust.domains) onChange(trust.copy(domains = trust.domains + domain))
            newDomain = ""
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "status") {
            StatusCard(trust = trust, showDetails = showDetails, onToggleDetails = { showDetails = !showDetails })
        }

        if (showDetails) {
            item(key = "rules") {
                Text(
                    text = stringResource(R.string.rufox_ministry_rules),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(certificates, key = { it.sha256 }) { cert -> CertificateRow(cert) }
        }

        item(key = "zones-header") { SectionHeader(R.string.rufox_ministry_zones) }
        items(RufoxMinistryTrust.ZONES, key = { it.name }) { zone ->
            val enabled = zone.name in trust.zones
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            onChange(trust.copy(zones = if (enabled) trust.zones - zone.name else trust.zones + zone.name))
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(zone.label),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Switch(checked = enabled, onCheckedChange = null)
            }
        }

        item(key = "domains-header") {
            SectionHeader(R.string.rufox_ministry_domains)
            Text(
                text = stringResource(R.string.rufox_ministry_domains_desc, RufoxMinistryTrust.MAX_DOMAINS),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "domains-add") {
            val errorRes = error
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newDomain,
                    onValueChange = {
                        newDomain = it
                        error = null
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    isError = errorRes != null,
                    supportingText =
                        if (errorRes != null) {
                            { Text(text = stringResource(errorRes)) }
                        } else {
                            null
                        },
                    placeholder = { Text(text = "bank.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                TextButton(onClick = add, enabled = newDomain.isNotBlank()) {
                    Text(text = stringResource(R.string.rufox_dark_mode_add))
                }
            }
        }
        items(trust.domains, key = { "domain-$it" }) { domain ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { editing = domain }.padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = RufoxMinistryTrust.displayDomain(domain),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (trust.coversByZone(domain)) {
                        Text(
                            text = stringResource(R.string.rufox_ministry_domain_covered),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { editing = domain }) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                        contentDescription =
                            stringResource(R.string.rufox_ministry_domain_edit, RufoxMinistryTrust.displayDomain(domain)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onChange(trust.copy(domains = trust.domains - domain)) }) {
                    Text(text = stringResource(R.string.rufox_dark_mode_remove))
                }
            }
        }
    }

    editing?.let { domain ->
        EditDomainDialog(
            domain = domain,
            onSave = { edited ->
                editing = null
                if (edited != domain) {
                    val replaced = trust.domains.map { if (it == domain) edited else it }.distinct()
                    onChange(trust.copy(domains = replaced))
                }
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun EditDomainDialog(domain: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(RufoxMinistryTrust.displayDomain(domain)) }
    var invalid by remember { mutableStateOf(false) }
    val save = {
        val normalized = RufoxMinistryTrust.normalizeDomain(text)
        if (normalized == null) {
            invalid = true
        } else {
            onSave(normalized)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_ministry_domain_edit_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                singleLine = true,
                isError = invalid,
                supportingText =
                    if (invalid) {
                        { Text(text = stringResource(R.string.rufox_ministry_domain_invalid)) }
                    } else {
                        null
                    },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = {
            TextButton(onClick = save, enabled = text.isNotBlank()) {
                Text(text = stringResource(R.string.rufox_cookies_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}

private fun RufoxMinistryTrust.coversByZone(domain: String): Boolean =
    zones.any { zone -> domain == zone || domain.endsWith(".$zone") }

@Composable
private fun StatusCard(trust: RufoxMinistryTrust, showDetails: Boolean, onToggleDetails: () -> Unit) {
    val zoneLabels =
        RufoxMinistryTrust.ZONES.filter { it.name in trust.zones }.map { "." + RufoxMinistryTrust.displayDomain(it.name) }
    val status = when {
        trust.isDisabled -> stringResource(R.string.rufox_ministry_status_off)
        zoneLabels.isEmpty() ->
            pluralStringResource(R.plurals.rufox_ministry_status_domains, trust.domains.size, trust.domains.size)
        trust.domains.isEmpty() -> stringResource(R.string.rufox_ministry_status_zones, zoneLabels.joinToString(", "))
        else ->
            stringResource(R.string.rufox_ministry_status_zones, zoneLabels.joinToString(", ")) + " · " +
                pluralStringResource(R.plurals.rufox_ministry_status_domains, trust.domains.size, trust.domains.size)
    }
    Column(
        modifier =
            Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                .padding(16.dp),
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.rufox_ministry_status_note),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onToggleDetails) {
            Text(
                text = stringResource(if (showDetails) R.string.rufox_tracking_check_hide else R.string.rufox_ministry_details),
            )
        }
    }
}

@Composable
private fun SectionHeader(title: Int) {
    Text(
        text = stringResource(title),
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun CertificateRow(cert: RufoxMinistryCertInfo) {
    val context = LocalContext.current
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = "${stringResource(cert.role)}: ${cert.subject}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text =
                stringResource(
                    R.string.rufox_ministry_cert_meta,
                    cert.issuer,
                    DateFormat.getDateFormat(context).format(cert.notAfter),
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = cert.sha256,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
