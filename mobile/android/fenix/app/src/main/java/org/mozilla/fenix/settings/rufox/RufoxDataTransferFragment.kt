package org.mozilla.fenix.settings.rufox

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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

private sealed interface TransferImportDialog {
    data class Locked(
        val envelope: JSONObject,
        val isCookieFile: Boolean,
        val wrongPassword: Boolean = false,
    ) : TransferImportDialog

    data class SelectCategories(
        val document: RufoxBackupDocument,
        val selected: Set<RufoxBackupCategory>,
    ) : TransferImportDialog
}

class RufoxDataTransferFragment : Fragment(), SystemInsetsPaddedFragment {

    private val logger = Logger("RufoxDataTransfer")
    private lateinit var cookieManager: RufoxCookieManager

    private var stats by mutableStateOf<RufoxBackupStats?>(null)
    private var selectedExport by mutableStateOf(RufoxBackupCategory.entries.toSet())
    private var encryptBackup by mutableStateOf(true)
    private var encryptionUserOverridden by mutableStateOf(false)
    private var busyLabel by mutableStateOf<String?>(null)
    private var statusMessage by mutableStateOf<String?>(null)
    private var showExportPasswordDialog by mutableStateOf(false)
    private var importDialog by mutableStateOf<TransferImportDialog?>(null)
    private var pendingExportJson: String? = null

    private val createBackupFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val payload = pendingExportJson
            pendingExportJson = null
            if (uri != null && payload != null) {
                writeBackupFile(uri, payload)
            }
        }

    private val openBackupFile =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                readBackupFile(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cookieManager = RufoxCookieManager(requireComponents.core.engine, requireComponents.core.geckoRuntime)
        lifecycleScope.launch {
            runCatching { cookieManager.start() }.onFailure { logger.warn("Cookie manager start failed", it) }
            refreshStats()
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
                    RufoxDataTransferScreen(
                        stats = stats,
                        selectedExport = selectedExport,
                        encryptBackup = encryptBackup,
                        busyLabel = busyLabel,
                        statusMessage = statusMessage,
                        showExportPasswordDialog = showExportPasswordDialog,
                        importDialog = importDialog,
                        onToggleCategory = ::toggleExportCategory,
                        onToggleSelectAll = ::toggleSelectAll,
                        onToggleEncrypt = { enabled ->
                            encryptionUserOverridden = true
                            encryptBackup = enabled
                        },
                        onStartExport = {
                            if (encryptBackup) {
                                showExportPasswordDialog = true
                            } else {
                                prepareExport(password = null)
                            }
                        },
                        onConfirmExportPassword = { password ->
                            showExportPasswordDialog = false
                            prepareExport(password = password)
                        },
                        onDismissExportPassword = { showExportPasswordDialog = false },
                        onStartImport = {
                            openBackupFile.launch(arrayOf("application/json", "text/html", "text/plain", "*/*"))
                        },
                        onUnlockImport = ::unlockImport,
                        onToggleImportCategory = ::toggleImportCategory,
                        onConfirmImport = ::applyImport,
                        onDismissImport = { importDialog = null },
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_data_transfer_title))
    }

    override fun onDestroy() {
        if (activity?.isChangingConfigurations != true) {
            cookieManager.stop()
        }
        super.onDestroy()
    }

    private suspend fun refreshStats() {
        val ctx = context ?: return
        val components = requireComponents
        stats =
            runCatching { RufoxDataTransfer.inspectCurrentDevice(ctx, components, cookieManager) }
                .getOrElse {
                    logger.warn("Could not inspect browser data stats", it)
                    RufoxBackupStats()
                }
    }

    private fun toggleExportCategory(category: RufoxBackupCategory) {
        val updated =
            if (category in selectedExport) selectedExport - category else selectedExport + category
        selectedExport = updated
        if (!encryptionUserOverridden) {
            encryptBackup = RufoxBackupCategory.COOKIES in updated
        }
    }

    private fun toggleSelectAll() {
        val all = RufoxBackupCategory.entries.toSet()
        val updated = if (selectedExport.size == all.size) emptySet() else all
        selectedExport = updated
        if (!encryptionUserOverridden) {
            encryptBackup = RufoxBackupCategory.COOKIES in updated
        }
    }

    private fun prepareExport(password: String?) {
        val categories = selectedExport
        if (categories.isEmpty()) return
        lifecycleScope.launch {
            busyLabel = getString(R.string.rufox_data_transfer_exporting)
            statusMessage = null
            try {
                val (json, _) =
                    RufoxDataTransfer.exportToJson(
                        context = requireContext(),
                        components = requireComponents,
                        cookieManager = cookieManager,
                        categories = categories,
                        password = password?.toCharArray(),
                    )
                pendingExportJson = json
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                val name =
                    if (categories.size == RufoxBackupCategory.entries.size) {
                        "rufox-backup-$date.json"
                    } else {
                        "rufox-data-$date.json"
                    }
                busyLabel = null
                createBackupFile.launch(name)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                pendingExportJson = null
                busyLabel = null
                logger.warn("Export preparation failed", e)
                toast(getString(R.string.rufox_data_transfer_export_failed))
            }
        }
    }

    private fun writeBackupFile(uri: Uri, payload: String) {
        val resolver = requireContext().contentResolver
        lifecycleScope.launch {
            busyLabel = getString(R.string.rufox_data_transfer_exporting)
            val ok =
                withContext(Dispatchers.IO) {
                    runCatching {
                        resolver.openOutputStream(uri, "wt")?.use {
                            it.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("no output stream")
                    }
                        .onFailure { logger.error("Could not save backup file", it) }
                        .isSuccess
                }
            busyLabel = null
            val msg =
                getString(
                    if (ok) R.string.rufox_data_transfer_export_done
                    else R.string.rufox_data_transfer_export_failed
                )
            if (ok) statusMessage = msg
            toast(msg)
        }
    }

    private fun readBackupFile(uri: Uri) {
        val ctx = requireContext()
        val resolver = ctx.contentResolver
        lifecycleScope.launch {
            busyLabel = getString(R.string.rufox_data_transfer_reading)
            statusMessage = null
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
                                    if (out.size() + read > RufoxDataTransfer.MAX_FILE_BYTES) {
                                        throw BackupTooLarge()
                                    }
                                    out.write(buffer, 0, read)
                                }
                                out.toByteArray()
                            } ?: error("no input stream")
                        RufoxDataTransfer.parseIncomingFile(ctx, String(bytes, Charsets.UTF_8))
                    }
                }
            busyLabel = null
            result
                .onSuccess { parsed ->
                    when (parsed) {
                        is RufoxParsedTransferFile.EncryptedBackup ->
                            importDialog = TransferImportDialog.Locked(parsed.envelope, isCookieFile = false)
                        is RufoxParsedTransferFile.EncryptedCookies ->
                            importDialog = TransferImportDialog.Locked(parsed.envelope, isCookieFile = true)
                        is RufoxParsedTransferFile.Ready ->
                            importDialog =
                                TransferImportDialog.SelectCategories(
                                    document = parsed.document,
                                    selected = parsed.document.availableCategories,
                                )
                    }
                }
                .onFailure { err ->
                    logger.warn("Could not read backup file", err)
                    toast(
                        getString(
                            if (err is BackupTooLarge) R.string.rufox_data_transfer_file_too_large
                            else R.string.rufox_data_transfer_file_unreadable
                        )
                    )
                }
        }
    }

    private fun unlockImport(envelope: JSONObject, isCookieFile: Boolean, password: String) {
        lifecycleScope.launch {
            busyLabel = getString(R.string.rufox_data_transfer_reading)
            val result =
                withContext(Dispatchers.Default) {
                    runCatching {
                        if (isCookieFile) {
                            RufoxDataTransfer.unlockCookies(envelope, password.toCharArray())
                        } else {
                            RufoxDataTransfer.unlockBackup(envelope, password.toCharArray())
                        }
                    }
                }
            busyLabel = null
            result
                .onSuccess { doc ->
                    importDialog =
                        TransferImportDialog.SelectCategories(
                            document = doc,
                            selected = doc.availableCategories,
                        )
                }
                .onFailure { err ->
                    if (err is RufoxWrongPasswordException) {
                        importDialog =
                            TransferImportDialog.Locked(
                                envelope = envelope,
                                isCookieFile = isCookieFile,
                                wrongPassword = true,
                            )
                    } else {
                        logger.warn("Could not unlock backup file", err)
                        importDialog = null
                        toast(getString(R.string.rufox_data_transfer_file_unreadable))
                    }
                }
        }
    }

    private fun toggleImportCategory(category: RufoxBackupCategory) {
        val current = importDialog as? TransferImportDialog.SelectCategories ?: return
        val updated =
            if (category in current.selected) current.selected - category else current.selected + category
        importDialog = current.copy(selected = updated)
    }

    private fun applyImport() {
        val current = importDialog as? TransferImportDialog.SelectCategories ?: return
        if (current.selected.isEmpty()) return
        importDialog = null
        lifecycleScope.launch {
            busyLabel = getString(R.string.rufox_data_transfer_importing)
            statusMessage = null
            try {
                val summary =
                    RufoxDataTransfer.importDocument(
                        context = requireContext(),
                        components = requireComponents,
                        cookieManager = cookieManager,
                        document = current.document,
                        categories = current.selected,
                    )
                refreshStats()
                val parts = buildList {
                    if (RufoxBackupCategory.COOKIES in current.selected) {
                        add(getString(R.string.rufox_data_transfer_summary_cookies, summary.cookiesWritten))
                    }
                    if (summary.settingsRestored) {
                        add(getString(R.string.rufox_data_transfer_category_settings))
                    }
                    if (RufoxBackupCategory.BOOKMARKS in current.selected) {
                        add(getString(R.string.rufox_data_transfer_summary_bookmarks, summary.bookmarksAdded))
                    }
                    if (summary.homepageRestored) {
                        add(getString(R.string.rufox_data_transfer_category_homepage))
                    }
                }
                val doneText = getString(R.string.rufox_data_transfer_import_done, parts.joinToString(" · "))
                statusMessage = doneText
                toast(doneText)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                logger.error("Import failed", e)
                toast(getString(R.string.rufox_data_transfer_import_failed))
            } finally {
                busyLabel = null
            }
        }
    }

    private fun toast(text: String) {
        context?.let { Toast.makeText(it, text, Toast.LENGTH_SHORT).show() }
    }

    private class BackupTooLarge : Exception()

    private companion object {
        const val BUFFER_SIZE = 16 * 1024
    }
}

private const val MIN_PASSWORD_LEN = 8

@Suppress("LongParameterList", "LongMethod")
@Composable
private fun RufoxDataTransferScreen(
    stats: RufoxBackupStats?,
    selectedExport: Set<RufoxBackupCategory>,
    encryptBackup: Boolean,
    busyLabel: String?,
    statusMessage: String?,
    showExportPasswordDialog: Boolean,
    importDialog: TransferImportDialog?,
    onToggleCategory: (RufoxBackupCategory) -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleEncrypt: (Boolean) -> Unit,
    onStartExport: () -> Unit,
    onConfirmExportPassword: (String) -> Unit,
    onDismissExportPassword: () -> Unit,
    onStartImport: () -> Unit,
    onUnlockImport: (JSONObject, Boolean, String) -> Unit,
    onToggleImportCategory: (RufoxBackupCategory) -> Unit,
    onConfirmImport: () -> Unit,
    onDismissImport: () -> Unit,
) {
    val allSelected = selectedExport.size == RufoxBackupCategory.entries.size
    val isBusy = busyLabel != null

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = "hero") {
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier.size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_download_24),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.rufox_data_transfer_hero_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.rufox_data_transfer_hero_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                AnimatedVisibility(visible = busyLabel != null) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = busyLabel.orEmpty(),
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                AnimatedVisibility(visible = busyLabel == null && statusMessage != null) {
                    Text(
                        text = statusMessage.orEmpty(),
                        modifier = Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        item(key = "section_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.rufox_data_transfer_sections_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onToggleSelectAll, enabled = !isBusy) {
                    Text(
                        text =
                            stringResource(
                                if (allSelected) R.string.rufox_data_transfer_clear_all
                                else R.string.rufox_data_transfer_select_all
                            )
                    )
                }
            }
        }

        val categories = RufoxBackupCategory.entries
        items(categories.size, key = { categories[it].name }) { index ->
            val category = categories[index]
            CategoryRow(
                category = category,
                checked = category in selectedExport,
                enabled = !isBusy,
                subtitle = categorySubtitle(category, stats),
                first = index == 0,
                last = index == categories.lastIndex,
                onToggle = { onToggleCategory(category) },
            )
        }

        item(key = "spacer_security") {
            Spacer(modifier = Modifier.height(10.dp))
        }

        item(key = "encrypt_row") {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .toggleable(
                            value = encryptBackup,
                            enabled = !isBusy,
                            role = Role.Switch,
                            onValueChange = onToggleEncrypt,
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_lock_24),
                    contentDescription = null,
                    tint =
                        if (encryptBackup) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 14.dp).size(22.dp),
                )
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = stringResource(R.string.rufox_data_transfer_encrypt_title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.rufox_data_transfer_encrypt_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = encryptBackup, onCheckedChange = null, enabled = !isBusy)
            }
        }

        item(key = "spacer_actions") {
            Spacer(modifier = Modifier.height(14.dp))
        }

        item(key = "actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = onStartExport,
                    enabled = !isBusy && selectedExport.isNotEmpty(),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(text = stringResource(R.string.rufox_data_transfer_export_button))
                    }
                }
                FilledTonalButton(
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = onStartImport,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Text(text = stringResource(R.string.rufox_data_transfer_import_button))
                }
            }
        }

        item(key = "compatibility_hint") {
            Text(
                text = stringResource(R.string.rufox_data_transfer_compat_hint),
                modifier = Modifier.padding(start = 6.dp, top = 10.dp, end = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showExportPasswordDialog) {
        TransferPasswordExportDialog(
            onConfirm = onConfirmExportPassword,
            onDismiss = onDismissExportPassword,
        )
    }

    when (importDialog) {
        is TransferImportDialog.Locked ->
            TransferUnlockDialog(
                wrongPassword = importDialog.wrongPassword,
                onUnlock = { password ->
                    onUnlockImport(importDialog.envelope, importDialog.isCookieFile, password)
                },
                onDismiss = onDismissImport,
            )
        is TransferImportDialog.SelectCategories ->
            TransferSelectImportDialog(
                document = importDialog.document,
                selected = importDialog.selected,
                onToggle = onToggleImportCategory,
                onConfirm = onConfirmImport,
                onDismiss = onDismissImport,
            )
        null -> Unit
    }
}

@Composable
private fun CategoryRow(
    category: RufoxBackupCategory,
    checked: Boolean,
    enabled: Boolean,
    subtitle: String,
    first: Boolean,
    last: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(rufoxSettingsSegmentShape(first = first, last = last))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onToggle() },
                )
                .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(categoryIcon(category)),
            contentDescription = null,
            tint =
                if (checked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 14.dp).size(22.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = stringResource(categoryTitle(category)),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@DrawableRes
private fun categoryIcon(category: RufoxBackupCategory): Int =
    when (category) {
        RufoxBackupCategory.COOKIES -> iconsR.drawable.mozac_ic_cookies_24
        RufoxBackupCategory.SETTINGS -> iconsR.drawable.mozac_ic_settings_24
        RufoxBackupCategory.BOOKMARKS -> iconsR.drawable.mozac_ic_bookmark_24
        RufoxBackupCategory.HOMEPAGE -> iconsR.drawable.mozac_ic_home_24
    }

@StringRes
private fun categoryTitle(category: RufoxBackupCategory): Int =
    when (category) {
        RufoxBackupCategory.COOKIES -> R.string.rufox_data_transfer_category_cookies
        RufoxBackupCategory.SETTINGS -> R.string.rufox_data_transfer_category_settings
        RufoxBackupCategory.BOOKMARKS -> R.string.rufox_data_transfer_category_bookmarks
        RufoxBackupCategory.HOMEPAGE -> R.string.rufox_data_transfer_category_homepage
    }

@Composable
private fun categorySubtitle(category: RufoxBackupCategory, stats: RufoxBackupStats?): String {
    if (stats == null) return stringResource(R.string.rufox_data_transfer_counting)
    return when (category) {
        RufoxBackupCategory.COOKIES ->
            if (stats.containerCookieCount > 0) {
                stringResource(
                    R.string.rufox_data_transfer_cookies_with_containers,
                    stats.cookieCount,
                    stats.containerCookieCount,
                )
            } else {
                stringResource(R.string.rufox_data_transfer_cookies_count, stats.cookieCount)
            }
        RufoxBackupCategory.SETTINGS ->
            stringResource(R.string.rufox_data_transfer_settings_desc, stats.settingsPrefCount)
        RufoxBackupCategory.BOOKMARKS ->
            stringResource(
                R.string.rufox_data_transfer_bookmarks_count,
                stats.bookmarkCount,
                stats.bookmarkFolderCount,
            )
        RufoxBackupCategory.HOMEPAGE ->
            if (stats.hasWallpaper) {
                stringResource(
                    R.string.rufox_data_transfer_homepage_with_wallpaper,
                    stats.pinnedShortcutCount,
                    stats.homeFolderCount,
                )
            } else {
                stringResource(
                    R.string.rufox_data_transfer_homepage_count,
                    stats.pinnedShortcutCount,
                    stats.homeFolderCount,
                )
            }
    }
}

@Composable
private fun TransferPasswordExportDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = password.length < MIN_PASSWORD_LEN
    val mismatch = password != repeat
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_data_transfer_encrypt_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.rufox_data_transfer_encrypt_dialog_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions =
                        KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    label = { Text(text = stringResource(R.string.rufox_cookies_password)) },
                    isError = password.isNotEmpty() && tooShort,
                    supportingText =
                        if (password.isNotEmpty() && tooShort) {
                            { Text(text = stringResource(R.string.rufox_cookies_password_short)) }
                        } else {
                            null
                        },
                )
                OutlinedTextField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions =
                        KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    label = { Text(text = stringResource(R.string.rufox_cookies_password_repeat)) },
                    isError = repeat.isNotEmpty() && mismatch,
                    supportingText =
                        if (repeat.isNotEmpty() && mismatch) {
                            { Text(text = stringResource(R.string.rufox_cookies_password_mismatch)) }
                        } else {
                            null
                        },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(password) },
                enabled = !tooShort && !mismatch,
            ) {
                Text(text = stringResource(R.string.rufox_cookies_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}

@Composable
private fun TransferUnlockDialog(
    wrongPassword: Boolean,
    onUnlock: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_cookies_import_password_title)) },
        text = {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions =
                    KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                label = { Text(text = stringResource(R.string.rufox_cookies_password)) },
                isError = wrongPassword,
                supportingText =
                    if (wrongPassword) {
                        { Text(text = stringResource(R.string.rufox_cookies_wrong_password)) }
                    } else {
                        null
                    },
            )
        },
        confirmButton = {
            TextButton(onClick = { onUnlock(password) }, enabled = password.isNotEmpty()) {
                Text(text = stringResource(R.string.rufox_cookies_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}

@Composable
private fun TransferSelectImportDialog(
    document: RufoxBackupDocument,
    selected: Set<RufoxBackupCategory>,
    onToggle: (RufoxBackupCategory) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val docStats = remember(document) { document.stats() }
    val available = remember(document) { RufoxBackupCategory.entries.filter { it in document.availableCategories } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_data_transfer_import_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.rufox_data_transfer_import_dialog_message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                available.forEach { category ->
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .toggleable(
                                    value = category in selected,
                                    role = Role.Checkbox,
                                    onValueChange = { onToggle(category) },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = category in selected, onCheckedChange = null)
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = stringResource(categoryTitle(category)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = categorySubtitle(category, docStats),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = selected.isNotEmpty()) {
                Text(text = stringResource(R.string.rufox_data_transfer_import_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}
