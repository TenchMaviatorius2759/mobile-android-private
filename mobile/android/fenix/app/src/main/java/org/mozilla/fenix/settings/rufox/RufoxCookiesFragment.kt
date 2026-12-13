/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.ui.icons.R as iconsR
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * @property baseDomain The registrable domain (example.co.uk) the cookies are grouped under.
 * @property cookies The cookies of that site and its subdomains.
 */
internal data class RufoxCookieSite(val baseDomain: String, val cookies: List<RufoxCookie>)

private sealed interface CookieExport {
    data class Bulk(val cookies: List<RufoxCookie>, val filtered: Boolean) : CookieExport

    data class Site(val baseDomain: String) : CookieExport
}

/** A step of importing a cookie file. */
internal sealed interface RufoxCookieImport {
    /**
     * The file is locked and needs its password.
     *
     * @property wrongPassword Whether the last password did not fit.
     */
    data class Locked(val envelope: JSONObject, val wrongPassword: Boolean = false) : RufoxCookieImport

    /** The cookies were read and wait for the user to confirm. */
    data class Ready(val cookies: List<RufoxCookie>, val sites: Int) : RufoxCookieImport
}

/**
 * Settings → Privacy and security → Cookies: every cookie stored in normal browsing, grouped by site, with search,
 * details, deletion, a keep list, cleanup of closed sites and moving cookies to and from a file. Container cookies are
 * cleared from the Containers screen; private ones vanish with the private session and are never exported.
 */
class RufoxCookiesFragment : Fragment(), SystemInsetsPaddedFragment {

    private val logger = Logger("RufoxCookies")
    private lateinit var manager: RufoxCookieManager
    private val cleaner by lazy { requireComponents.core.rufoxSiteCleaner }

    private var sites by mutableStateOf<List<RufoxCookieSite>?>(null)
    private var failed by mutableStateOf(false)
    private var kept by mutableStateOf(emptySet<String>())
    private var autoDelete by mutableStateOf(false)
    private var importStep by mutableStateOf<RufoxCookieImport?>(null)
    private var pendingExport: Pair<String, Int>? = null

    private val createFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val export = pendingExport
            pendingExport = null
            if (uri != null && export != null) writeExport(uri, export.first, export.second)
        }

    private val openFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) readImport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = RufoxCookieManager(requireComponents.core.engine, requireComponents.core.geckoRuntime)
        kept = cleaner.keptSites
        autoDelete = requireComponents.settings.rufoxCookieAutoDelete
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
                        kept = kept,
                        autoDelete = autoDelete,
                        importStep = importStep,
                        onRetry = { lifecycleScope.launch { reload() } },
                        onRemoveCookie = { cookie -> act { manager.remove(listOf(cookie)) } },
                        onRemoveSite = { site, everything -> act { manager.clearSite(site.baseDomain, everything) } },
                        onRemoveAll = { act { manager.clearAll() } },
                        onKeep = ::changeKept,
                        onAutoDelete = ::changeAutoDelete,
                        onExport = ::export,
                        onImport = { openFile.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        onUnlock = ::unlock,
                        onConfirmImport = ::importCookies,
                        onCancelImport = { importStep = null },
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

    private fun changeKept(site: String, keep: Boolean) {
        cleaner.setKept(site, keep)
        kept = cleaner.keptSites
    }

    private fun changeAutoDelete(enabled: Boolean) {
        requireComponents.settings.rufoxCookieAutoDelete = enabled
        autoDelete = enabled
    }

    private fun export(export: CookieExport, password: String?) {
        lifecycleScope.launch {
            try {
                val cookies =
                    when (export) {
                        is CookieExport.Bulk -> export.cookies
                        is CookieExport.Site -> {
                            require(password != null && password.length >= MIN_PASSWORD)
                            // Never reuse the screen's grouped list: it includes partitioned cookies.
                            manager.listUnpartitionedSite(export.baseDomain)
                        }
                    }
                if (cookies.isEmpty()) {
                    toast(getString(R.string.rufox_cookies_export_site_empty))
                    return@launch
                }
                val text =
                    withContext(Dispatchers.Default) {
                        if (password == null) {
                            RufoxCookieTransfer.toPlainJson(cookies)
                        } else {
                            RufoxCookieTransfer.encrypt(cookies, password.toCharArray())
                        }
                    }
                pendingExport = text to cookies.size
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                val prefix = if (export is CookieExport.Site) "rufox-site-cookies" else "rufox-cookies"
                createFile.launch("$prefix-$date.json")
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                pendingExport = null
                logger.warn("Could not prepare cookie export", e)
                toast(getString(R.string.rufox_cookies_export_failed))
            }
        }
    }

    private fun writeExport(uri: Uri, text: String, count: Int) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    runCatching {
                        resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                            ?: error("no output stream")
                    }
                        .onFailure { logger.error("Could not write cookie file", it) }
                        .isSuccess
                }
            toast(
                if (ok) getString(R.string.rufox_cookies_exported, count)
                else getString(R.string.rufox_cookies_export_failed)
            )
        }
    }

    private fun readImport(uri: Uri) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes =
                            resolver.openInputStream(uri)?.use { input ->
                                val out = ByteArrayOutputStream()
                                val buffer = ByteArray(BUFFER_SIZE)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    if (out.size() + read > RufoxCookieTransfer.MAX_FILE_BYTES) throw FileTooLarge()
                                    out.write(buffer, 0, read)
                                }
                                out.toByteArray()
                            } ?: error("no input stream")
                        RufoxCookieTransfer.read(String(bytes, Charsets.UTF_8))
                    }
                }
            result
                .onSuccess { file ->
                    when (file) {
                        is RufoxCookieFile.Encrypted -> importStep = RufoxCookieImport.Locked(file.envelope)
                        is RufoxCookieFile.Plain -> offerImport(file.cookies)
                    }
                }
                .onFailure {
                    logger.warn("Could not read cookie file", it)
                    toast(
                        getString(
                            if (it is FileTooLarge) R.string.rufox_cookies_import_too_large
                            else R.string.rufox_cookies_import_unreadable
                        )
                    )
                }
        }
    }

    private fun unlock(envelope: JSONObject, password: String) {
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.Default) {
                    runCatching { RufoxCookieTransfer.decrypt(envelope, password.toCharArray()) }
                }
            result
                .onSuccess { offerImport(it) }
                .onFailure {
                    if (it is RufoxWrongPasswordException) {
                        importStep = RufoxCookieImport.Locked(envelope, wrongPassword = true)
                    } else {
                        logger.warn("Could not open cookie file", it)
                        importStep = null
                        toast(getString(R.string.rufox_cookies_import_unreadable))
                    }
                }
        }
    }

    private suspend fun offerImport(cookies: List<RufoxCookie>) {
        if (cookies.isEmpty()) {
            importStep = null
            toast(getString(R.string.rufox_cookies_import_empty))
            return
        }
        val psl = requireComponents.publicSuffixList
        val sites = cookies.map { it.host }.distinct().map { psl.getPublicSuffixPlusOne(it).await() ?: it }.distinct()
        importStep = RufoxCookieImport.Ready(cookies, sites.size)
    }

    private fun importCookies(cookies: List<RufoxCookie>) {
        importStep = null
        lifecycleScope.launch {
            runCatching { manager.set(cookies) }
                .onSuccess { toast(getString(R.string.rufox_cookies_imported, it, cookies.size)) }
                .onFailure {
                    logger.error("Could not import cookies", it)
                    toast(getString(R.string.rufox_cookies_failed))
                }
            reload()
        }
    }

    private fun toast(text: String) {
        context?.let { Toast.makeText(it, text, Toast.LENGTH_SHORT).show() }
    }

    private fun act(block: suspend () -> Unit) {
        lifecycleScope.launch {
            runCatching { block() }
                .onFailure {
                    logger.error("Cookie action failed", it)
                    toast(getString(R.string.rufox_cookies_failed))
                }
            reload()
        }
    }

    private suspend fun reload() {
        val psl = requireComponents.publicSuffixList
        runCatching {
            val cookies = manager.list()
            val baseOf =
                cookies
                    .map { it.host }
                    .distinct()
                    .associateWith { host ->
                        psl.getPublicSuffixPlusOne(host).await() ?: host
                    }
            cookies
                .groupBy { baseOf[it.host] ?: it.host }
                .map { (base, list) -> RufoxCookieSite(base, list.sortedWith(compareBy({ it.host }, { it.name }))) }
                .sortedBy { it.baseDomain }
        }
            .onSuccess {
                sites = it
                failed = false
            }
            .onFailure {
                logger.error("Could not list cookies", it)
                failed = true
            }
    }

    private class FileTooLarge : Exception()

    private companion object {
        const val BUFFER_SIZE = 16 * 1024
    }
}

@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
@Composable
private fun RufoxCookiesScreen(
    sites: List<RufoxCookieSite>?,
    failed: Boolean,
    kept: Set<String>,
    autoDelete: Boolean,
    importStep: RufoxCookieImport?,
    onRetry: () -> Unit,
    onRemoveCookie: (RufoxCookie) -> Unit,
    onRemoveSite: (RufoxCookieSite, Boolean) -> Unit,
    onRemoveAll: () -> Unit,
    onKeep: (String, Boolean) -> Unit,
    onAutoDelete: (Boolean) -> Unit,
    onExport: (CookieExport, String?) -> Unit,
    onImport: () -> Unit,
    onUnlock: (JSONObject, String) -> Unit,
    onConfirmImport: (List<RufoxCookie>) -> Unit,
    onCancelImport: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    var details by remember { mutableStateOf<RufoxCookie?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var exporting by remember { mutableStateOf<CookieExport?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        when {
            failed && sites == null ->
                Message(R.string.rufox_cookies_failed) {
                    TextButton(onClick = onRetry) { Text(text = stringResource(R.string.rufox_cookies_retry)) }
                }
            sites == null ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            else -> {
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
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    item(key = "autodelete") {
                        AutoDeleteRow(enabled = autoDelete, onChange = onAutoDelete)
                    }
                    item(key = "transfer") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    exporting = CookieExport.Bulk(visible.flatMap { it.cookies }, needle.isNotEmpty())
                                },
                                enabled = visible.isNotEmpty(),
                            ) {
                                Text(text = stringResource(R.string.rufox_cookies_export))
                            }
                            FilledTonalButton(modifier = Modifier.weight(1f), onClick = onImport) {
                                Text(text = stringResource(R.string.rufox_cookies_import))
                            }
                        }
                    }
                    if (sites.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = stringResource(R.string.rufox_cookies_empty),
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        item(key = "search") {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                singleLine = true,
                                shape = MaterialTheme.shapes.extraLarge,
                                label = { Text(text = stringResource(R.string.rufox_cookies_search)) },
                            )
                        }
                        item(key = "summary") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text =
                                        stringResource(
                                            R.string.rufox_cookies_summary,
                                            sites.sumOf { it.cookies.size },
                                            sites.size,
                                        ),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TextButton(onClick = { confirm = Confirm.All }) {
                                    Text(text = stringResource(R.string.rufox_cookies_remove_all))
                                }
                            }
                        }
                        item(key = "keep-hint") {
                            Text(
                                text = stringResource(R.string.rufox_cookies_keep_hint),
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    visible.forEach { site ->
                        val open = needle.isNotEmpty() || site.baseDomain in expanded
                        item(key = "site:${site.baseDomain}") {
                            SiteRow(
                                site = site,
                                open = open && site.cookies.isNotEmpty(),
                                isKept = site.baseDomain in kept,
                                onToggle = {
                                    expanded =
                                        if (site.baseDomain in expanded) {
                                            expanded - site.baseDomain
                                        } else {
                                            expanded + site.baseDomain
                                        }
                                },
                                onKeep = { onKeep(site.baseDomain, site.baseDomain !in kept) },
                                onRemove = { confirm = Confirm.Site(site) },
                            )
                        }
                        if (open) {
                            item(key = "export:${site.baseDomain}") {
                                Box(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .clip(rufoxSettingsSegmentShape(first = false, last = false))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 8.dp)
                                ) {
                                    TextButton(onClick = { exporting = CookieExport.Site(site.baseDomain) }) {
                                        Icon(
                                            painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                                            contentDescription = null,
                                            modifier = Modifier.padding(end = 8.dp),
                                        )
                                        Text(text = stringResource(R.string.rufox_cookies_export_site))
                                    }
                                }
                            }
                            itemsIndexed(
                                site.cookies,
                                key = { index, _ -> "c:${site.baseDomain}:$index" },
                            ) { index, cookie ->
                                CookieRow(
                                    cookie = cookie,
                                    last = index == site.cookies.lastIndex,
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
        RemoveDialog(
            what = what,
            onRemove = { everything ->
                confirm = null
                when (what) {
                    Confirm.All -> onRemoveAll()
                    is Confirm.Site -> onRemoveSite(what.site, everything)
                }
            },
            onDismiss = { confirm = null },
        )
    }

    exporting?.let { export ->
        ExportDialog(
            export = export,
            onExport = { password ->
                exporting = null
                onExport(export, password)
            },
            onDismiss = { exporting = null },
        )
    }

    when (importStep) {
        is RufoxCookieImport.Locked ->
            UnlockDialog(
                wrongPassword = importStep.wrongPassword,
                onUnlock = { onUnlock(importStep.envelope, it) },
                onDismiss = onCancelImport,
            )
        is RufoxCookieImport.Ready ->
            AlertDialog(
                onDismissRequest = onCancelImport,
                title = { Text(text = stringResource(R.string.rufox_cookies_import_title)) },
                text = {
                    Text(
                        text =
                            stringResource(
                                R.string.rufox_cookies_import_message,
                                importStep.cookies.size,
                                importStep.sites,
                            )
                    )
                },
                confirmButton = {
                    TextButton(onClick = { onConfirmImport(importStep.cookies) }) {
                        Text(text = stringResource(R.string.rufox_cookies_import_action))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onCancelImport) {
                        Text(text = stringResource(R.string.rufox_containers_cancel))
                    }
                },
            )
        null -> Unit
    }
}

private sealed interface Confirm {
    data object All : Confirm

    data class Site(val site: RufoxCookieSite) : Confirm
}

@Composable
private fun AutoDeleteRow(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = stringResource(R.string.rufox_cookies_autodelete_title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.rufox_cookies_autodelete_summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}

@Composable
private fun RemoveDialog(what: Confirm, onRemove: (everything: Boolean) -> Unit, onDismiss: () -> Unit) {
    var everything by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    when (what) {
                        Confirm.All -> stringResource(R.string.rufox_cookies_remove_all_title)
                        is Confirm.Site ->
                            stringResource(R.string.rufox_cookies_remove_site_title, what.site.baseDomain)
                    }
            )
        },
        text = {
            Column {
                Text(
                    text =
                        stringResource(
                            if (what == Confirm.All) {
                                R.string.rufox_cookies_remove_all_message
                            } else {
                                R.string.rufox_cookies_remove_site_message
                            }
                        )
                )
                if (what is Confirm.Site) {
                    CheckRow(
                        checked = everything,
                        text = stringResource(R.string.rufox_cookies_site_everything),
                        onChange = { everything = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRemove(everything) }) {
                Text(text = stringResource(R.string.rufox_cookies_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}

@Composable
private fun ExportDialog(
    export: CookieExport,
    onExport: (password: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var noPassword by remember { mutableStateOf(false) }
    val withoutPassword = export is CookieExport.Bulk && noPassword
    val tooShort = password.length < MIN_PASSWORD
    val mismatch = password != repeat
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_cookies_export_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text =
                        when (export) {
                            is CookieExport.Bulk ->
                                stringResource(
                                    if (export.filtered) R.string.rufox_cookies_export_found
                                    else R.string.rufox_cookies_export_all,
                                    export.cookies.size,
                                )
                            is CookieExport.Site ->
                                stringResource(R.string.rufox_cookies_export_site_scope, export.baseDomain)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.rufox_cookies_export_warning),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!withoutPassword) {
                    PasswordField(
                        value = password,
                        label = R.string.rufox_cookies_password,
                        error = if (password.isNotEmpty() && tooShort) R.string.rufox_cookies_password_short else null,
                        onChange = { password = it },
                    )
                    PasswordField(
                        value = repeat,
                        label = R.string.rufox_cookies_password_repeat,
                        error = if (repeat.isNotEmpty() && mismatch) R.string.rufox_cookies_password_mismatch else null,
                        onChange = { repeat = it },
                    )
                }
                if (export is CookieExport.Bulk) {
                    CheckRow(
                        checked = noPassword,
                        text = stringResource(R.string.rufox_cookies_no_password),
                        onChange = { noPassword = it },
                    )
                }
                if (withoutPassword) {
                    Text(
                        text = stringResource(R.string.rufox_cookies_no_password_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onExport(if (withoutPassword) null else password) },
                enabled = withoutPassword || (!tooShort && !mismatch),
            ) {
                Text(text = stringResource(R.string.rufox_cookies_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}

@Composable
private fun UnlockDialog(wrongPassword: Boolean, onUnlock: (String) -> Unit, onDismiss: () -> Unit) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_cookies_import_password_title)) },
        text = {
            PasswordField(
                value = password,
                label = R.string.rufox_cookies_password,
                error = if (wrongPassword) R.string.rufox_cookies_wrong_password else null,
                onChange = { password = it },
            )
        },
        confirmButton = {
            TextButton(onClick = { onUnlock(password) }, enabled = password.isNotEmpty()) {
                Text(text = stringResource(R.string.rufox_cookies_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}

@Composable
private fun PasswordField(value: String, @StringRes label: Int, @StringRes error: Int?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        singleLine = true,
        label = { Text(text = stringResource(label)) },
        isError = error != null,
        supportingText =
            if (error != null) {
                { Text(text = stringResource(error)) }
            } else {
                null
            },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
    )
}

@Composable
private fun CheckRow(checked: Boolean, text: String, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SiteRow(
    site: RufoxCookieSite,
    open: Boolean,
    isKept: Boolean,
    onToggle: () -> Unit,
    onKeep: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 8.dp)
                .clip(rufoxSettingsSegmentShape(first = true, last = !open))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onToggle)
                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter =
                painterResource(
                    if (open) iconsR.drawable.mozac_ic_chevron_up_24 else iconsR.drawable.mozac_ic_chevron_down_24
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
            val count = pluralStringResource(R.plurals.rufox_cookies_count, site.cookies.size, site.cookies.size)
            Text(
                text = if (isKept) "$count · ${stringResource(R.string.rufox_cookies_kept)}" else count,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onKeep) {
            Icon(
                painter =
                    painterResource(
                        if (isKept) iconsR.drawable.mozac_ic_pin_fill_24 else iconsR.drawable.mozac_ic_pin_24
                    ),
                contentDescription =
                    stringResource(
                        if (isKept) R.string.rufox_cookies_unkeep else R.string.rufox_cookies_keep,
                        site.baseDomain,
                    ),
                tint = if (isKept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
}

private const val MIN_PASSWORD = 8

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
private fun CookieRow(cookie: RufoxCookie, last: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(rufoxSettingsSegmentShape(first = false, last = last))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onClick)
                .padding(start = 40.dp),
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
