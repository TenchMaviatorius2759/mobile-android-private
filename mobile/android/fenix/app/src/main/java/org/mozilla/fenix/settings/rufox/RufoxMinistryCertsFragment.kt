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
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Shape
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
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxListShape
import org.mozilla.fenix.utils.rufoxPressScale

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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "status") {
            StatusCard(trust = trust, showDetails = showDetails, onToggleDetails = { showDetails = !showDetails })
        }

        if (showDetails) {
            item(key = "rules") {
                Text(
                    text = stringResource(R.string.rufox_ministry_rules),
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 8.dp).animateItem(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(certificates, key = { _, cert -> cert.sha256 }) { index, cert ->
                CertificateRow(cert, shape = rufoxListShape(index, certificates.size), modifier = Modifier.animateItem())
            }
        }

        item(key = "zones-header") { SectionHeader(R.string.rufox_ministry_zones) }
        itemsIndexed(RufoxMinistryTrust.ZONES, key = { _, zone -> zone.name }) { index, zone ->
            val enabled = zone.name in trust.zones
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = { onChange(trust.copy(zones = if (enabled) trust.zones - zone.name else trust.zones + zone.name)) },
                shape = rufoxListShape(index, RufoxMinistryTrust.ZONES.size),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                interactionSource = interaction,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(zone.label),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(checked = enabled, onCheckedChange = null, interactionSource = interaction)
                }
            }
        }

        item(key = "domains-header") {
            SectionHeader(R.string.rufox_ministry_domains)
            Text(
                text = stringResource(R.string.rufox_ministry_domains_desc, RufoxMinistryTrust.MAX_DOMAINS),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "domains-add") {
            val errorRes = error
            Surface(
                shape = rufoxListShape(0, trust.domains.size + 1),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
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
                        shape = RoundedCornerShape(16.dp),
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
                    val addInteraction = remember { MutableInteractionSource() }
                    FilledTonalIconButton(
                        onClick = add,
                        enabled = newDomain.isNotBlank(),
                        interactionSource = addInteraction,
                        modifier = Modifier.rufoxPressScale(addInteraction, pressedScale = 0.88f),
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                            contentDescription = stringResource(R.string.rufox_dark_mode_add),
                        )
                    }
                }
            }
        }
        itemsIndexed(trust.domains, key = { _, domain -> "domain-$domain" }) { index, domain ->
            Surface(
                onClick = { editing = domain },
                shape = rufoxListShape(index + 1, trust.domains.size + 1),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().animateItem(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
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
                    IconButton(onClick = { onChange(trust.copy(domains = trust.domains - domain)) }) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                            contentDescription = stringResource(R.string.rufox_dark_mode_remove),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    editing?.let { domain ->
        RufoxEditHostDialog(
            initial = RufoxMinistryTrust.displayDomain(domain),
            normalize = RufoxMinistryTrust::normalizeDomain,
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
    val active = !trust.isDisabled
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (active) colors.primaryContainer else colors.surfaceContainerHigh,
        RufoxMotion.effects(),
        label = "statusColor",
    )
    val content = if (active) colors.onPrimaryContainer else colors.onSurface
    Surface(shape = RoundedCornerShape(28.dp), color = container, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier =
                        Modifier
                            .size(48.dp)
                            .background(if (active) colors.primary else colors.surfaceContainerHighest, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(if (active) iconsR.drawable.mozac_ic_shield_checkmark_24 else iconsR.drawable.mozac_ic_shield_slash_24),
                        contentDescription = null,
                        tint = if (active) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
                Text(
                    text = status,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = content,
                )
            }
            Text(
                text = stringResource(R.string.rufox_ministry_status_note),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = content.copy(alpha = 0.8f),
            )
            val interaction = remember { MutableInteractionSource() }
            FilledTonalButton(
                onClick = onToggleDetails,
                interactionSource = interaction,
                modifier = Modifier.padding(top = 12.dp).rufoxPressScale(interaction),
            ) {
                Text(
                    text = stringResource(if (showDetails) R.string.rufox_tracking_check_hide else R.string.rufox_ministry_details),
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: Int) {
    Text(
        text = stringResource(title),
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun CertificateRow(cert: RufoxMinistryCertInfo, shape: Shape, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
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
}
