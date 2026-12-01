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
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import mozilla.components.support.base.log.logger.Logger
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import java.util.Date
import mozilla.components.ui.icons.R as iconsR

/**
 * @property baseDomain The registrable domain (example.co.uk) the cookies are grouped under.
 * @property cookies The cookies of that site and its subdomains.
 */
internal data class RufoxCookieSite(val baseDomain: String, val cookies: List<RufoxCookie>)

/**
 * Settings → Privacy and security → Cookies: every cookie stored in normal browsing, grouped by
 * site, with search, details and deletion of single cookies, a site or everything. Container
 * cookies are cleared from the Containers screen; private ones vanish with the private session.
 */
class RufoxCookiesFragment : Fragment(), SystemInsetsPaddedFragment {

    private val logger = Logger("RufoxCookies")
    private lateinit var manager: RufoxCookieManager

    private var sites by mutableStateOf<List<RufoxCookieSite>?>(null)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = RufoxCookieManager(requireComponents.core.engine, requireComponents.core.geckoRuntime)
        lifecycleScope.launch {
            runCatching { manager.start() }.onFailure { logger.error("Could not start cookie manager", it) }
            reload()
        }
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
                    RufoxCookiesScreen(
                        sites = sites,
                        failed = failed,
                        onRetry = { lifecycleScope.launch { reload() } },
                        onRemoveCookie = { cookie -> act { manager.remove(listOf(cookie)) } },
                        onRemoveSite = { site -> act { manager.clearSite(site.baseDomain) } },
                        onRemoveAll = { act { manager.clearAll() } },
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_cookies_title))
    }

    override fun onDestroy() {
        if (activity?.isChangingConfigurations != true) manager.stop()
        super.onDestroy()
    }

    private fun act(block: suspend () -> Unit) {
        lifecycleScope.launch {
            runCatching { block() }.onFailure {
                logger.error("Cookie action failed", it)
                context?.let { ctx ->
                    Toast.makeText(ctx, R.string.rufox_cookies_failed, Toast.LENGTH_SHORT).show()
                }
            }
            reload()
        }
    }

    private suspend fun reload() {
        val psl = requireComponents.publicSuffixList
        runCatching {
            val cookies = manager.list()
            val baseOf = cookies.map { it.host }.distinct().associateWith { host ->
                psl.getPublicSuffixPlusOne(host).await() ?: host
            }
            cookies
                .groupBy { baseOf[it.host] ?: it.host }
                .map { (base, list) -> RufoxCookieSite(base, list.sortedWith(compareBy({ it.host }, { it.name }))) }
                .sortedBy { it.baseDomain }
        }.onSuccess {
            sites = it
            failed = false
        }.onFailure {
            logger.error("Could not list cookies", it)
            failed = true
        }
    }
}

@Composable
private fun RufoxCookiesScreen(
    sites: List<RufoxCookieSite>?,
    failed: Boolean,
    onRetry: () -> Unit,
    onRemoveCookie: (RufoxCookie) -> Unit,
    onRemoveSite: (RufoxCookieSite) -> Unit,
    onRemoveAll: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    var details by remember { mutableStateOf<RufoxCookie?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        when {
            failed && sites == null -> Message(R.string.rufox_cookies_failed) {
                TextButton(onClick = onRetry) { Text(text = stringResource(R.string.rufox_cookies_retry)) }
            }
            sites == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            sites.isEmpty() -> Message(R.string.rufox_cookies_empty)
            else -> {
                val total = sites.sumOf { it.cookies.size }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                    singleLine = true,
                    placeholder = { Text(text = stringResource(R.string.rufox_cookies_search)) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.rufox_cookies_summary, total, sites.size),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { confirm = Confirm.All }) {
                        Text(text = stringResource(R.string.rufox_cookies_remove_all))
                    }
                }
                val needle = query.trim().lowercase()
                val visible =
                    if (needle.isEmpty()) {
                        sites
                    } else {
                        sites.mapNotNull { site ->
                            if (site.baseDomain.contains(needle)) {
                                site
                            } else {
                                site.cookies
                                    .filter { it.host.contains(needle) || it.name.lowercase().contains(needle) }
                                    .takeIf { it.isNotEmpty() }
                                    ?.let { site.copy(cookies = it) }
                            }
                        }
                    }
                LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    visible.forEach { site ->
                        val open = needle.isNotEmpty() || site.baseDomain in expanded
                        item(key = "site:${site.baseDomain}") {
                            SiteRow(
                                site = site,
                                open = open,
                                onToggle = {
                                    expanded =
                                        if (site.baseDomain in expanded) {
                                            expanded - site.baseDomain
                                        } else {
                                            expanded + site.baseDomain
                                        }
                                },
                                onRemove = { confirm = Confirm.Site(site) },
                            )
                        }
                        if (open) {
                            itemsIndexed(
                                site.cookies,
                                key = { index, _ -> "c:${site.baseDomain}:$index" },
                            ) { _, cookie ->
                                CookieRow(
                                    cookie = cookie,
                                    onClick = { details = cookie },
                                    onRemove = { onRemoveCookie(cookie) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    details?.let { cookie ->
        CookieDetails(
            cookie = cookie,
            onRemove = {
                details = null
                onRemoveCookie(cookie)
            },
            onDismiss = { details = null },
        )
    }

    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = {
                Text(
                    text =
                        when (what) {
                            Confirm.All -> stringResource(R.string.rufox_cookies_remove_all_title)
                            is Confirm.Site ->
                                stringResource(R.string.rufox_cookies_remove_site_title, what.site.baseDomain)
                        },
                )
            },
            text = {
                Text(
                    text =
                        stringResource(
                            if (what == Confirm.All) {
                                R.string.rufox_cookies_remove_all_message
                            } else {
                                R.string.rufox_cookies_remove_site_message
                            },
                        ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = null
                        when (what) {
                            Confirm.All -> onRemoveAll()
                            is Confirm.Site -> onRemoveSite(what.site)
                        }
                    },
                ) {
                    Text(text = stringResource(R.string.rufox_cookies_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) {
                    Text(text = stringResource(R.string.rufox_containers_cancel))
                }
            },
        )
    }
}

private sealed interface Confirm {
    data object All : Confirm

    data class Site(val site: RufoxCookieSite) : Confirm
}

@Composable
private fun Message(@StringRes text: Int, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        action()
    }
}

@Composable
private fun SiteRow(site: RufoxCookieSite, open: Boolean, onToggle: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter =
                painterResource(
                    if (open) iconsR.drawable.mozac_ic_chevron_up_24 else iconsR.drawable.mozac_ic_chevron_down_24,
                ),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                text = site.baseDomain,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(R.plurals.rufox_cookies_count, site.cookies.size, site.cookies.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_delete_24),
                contentDescription = stringResource(R.string.rufox_cookies_remove_site_title, site.baseDomain),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(modifier = Modifier.padding(start = 52.dp))
}

@Composable
private fun CookieRow(cookie: RufoxCookie, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(
                text = cookie.name.ifEmpty { "—" },
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${cookie.host}${cookie.path} · ${expiryText(cookie)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_cross_24),
                contentDescription = stringResource(R.string.rufox_cookies_remove_cookie, cookie.name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CookieDetails(cookie: RufoxCookie, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = cookie.name.ifEmpty { "—" }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            SelectionContainer {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Field(R.string.rufox_cookies_value, cookie.value.ifEmpty { "—" }, monospace = true)
                    Field(R.string.rufox_cookies_domain, cookie.domain)
                    Field(R.string.rufox_cookies_path, cookie.path)
                    Field(R.string.rufox_cookies_expires, expiryText(cookie))
                    if (cookie.partitionTopLevelSite.isNotEmpty()) {
                        Field(R.string.rufox_cookies_partition, cookie.partitionTopLevelSite)
                    }
                    val flags = buildList {
                        if (cookie.secure) add("Secure")
                        if (cookie.httpOnly) add("HttpOnly")
                        if (cookie.sameSite.isNotEmpty()) add("SameSite=${cookie.sameSite}")
                    }
                    if (flags.isNotEmpty()) Field(R.string.rufox_cookies_flags, flags.joinToString(" · "))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRemove) { Text(text = stringResource(R.string.rufox_cookies_remove)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_cookies_close)) }
        },
    )
}

@Composable
private fun Field(@StringRes label: Int, value: String, monospace: Boolean = false) {
    Text(
        text = stringResource(label),
        modifier = Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        fontFamily = if (monospace) FontFamily.Monospace else null,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun expiryText(cookie: RufoxCookie): String {
    if (cookie.session || cookie.expirationDate <= 0.0) return stringResource(R.string.rufox_cookies_session)
    val context = LocalContext.current
    val date = Date((cookie.expirationDate * MILLIS).toLong())
    return stringResource(
        R.string.rufox_cookies_until,
        DateFormat.getMediumDateFormat(context).format(date),
    )
}

private const val MILLIS = 1000.0
