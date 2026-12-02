/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.debuglog

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.ext.packageManagerCompatHelper
import org.mozilla.fenix.BuildConfig
import org.mozilla.fenix.R
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.geckoview.BuildConfig as GeckoViewBuildConfig

/**
 * Settings → Advanced → Debug log: turn the log on or off, watch it live, add a mark before
 * reproducing a bug, share the report or wipe it.
 */
class RufoxDebugLogFragment : Fragment(), SystemInsetsPaddedFragment {

    private var sharing by mutableStateOf(false)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    RufoxDebugLogScreen(sharing = sharing, onShare = ::share)
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_debug_log_title))
    }

    private fun share() {
        val context = requireContext()
        sharing = true
        viewLifecycleOwner.lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { RufoxDebugLog.buildReport(context, header()) } }
            sharing = false
            file.onSuccess {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
                val intent =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .putExtra(Intent.EXTRA_SUBJECT, it.name)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(intent, getString(R.string.rufox_debug_log_share)))
            }.onFailure {
                Toast.makeText(context, R.string.rufox_debug_log_share_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun header(): String {
        val context = requireContext()
        val info =
            runCatching {
                context.packageManagerCompatHelper.getPackageInfoCompat(context.packageName, 0)
            }.getOrNull()
        val build = info?.let(PackageInfoCompat::getLongVersionCode)
        return listOf(
            "${getString(R.string.app_name)} ${info?.versionName} (#$build)",
            "GeckoView ${GeckoViewBuildConfig.MOZ_APP_VERSION}-${GeckoViewBuildConfig.MOZ_APP_BUILDID}",
            "Commit ${BuildConfig.VCS_HASH}",
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
        ).joinToString("\n")
    }
}

@Composable
private fun RufoxDebugLogScreen(sharing: Boolean, onShare: () -> Unit) {
    val context = LocalContext.current
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var size by remember { mutableStateOf(0L) }
    var filter by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        while (true) {
            val (newLines, newSize) =
                withContext(Dispatchers.IO) { RufoxDebugLog.tail(VIEWER_LINES) to RufoxDebugLog.size() }
            val grew = newLines.size != lines.size || newLines.lastOrNull() != lines.lastOrNull()
            lines = newLines
            size = newSize
            if (grew && newLines.isNotEmpty()) listState.scrollToItem(newLines.size - 1)
            delay(REFRESH_MS)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        SwitchRow(R.string.rufox_debug_log_enable, RufoxDebugLog.enabled, RufoxDebugLog::updateEnabled)
        SwitchRow(R.string.rufox_debug_log_logcat, RufoxDebugLog.includeLogcat, RufoxDebugLog::updateIncludeLogcat)
        Text(
            text = stringResource(R.string.rufox_debug_log_note, Formatter.formatShortFileSize(context, size)),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onShare, enabled = !sharing && size > 0) {
                Text(text = stringResource(R.string.rufox_debug_log_share))
            }
            OutlinedButton(
                onClick = {
                    RufoxDebugLog.event("Mark", "----- ${context.getString(R.string.rufox_debug_log_mark)} -----")
                },
                enabled = RufoxDebugLog.enabled,
            ) {
                Text(text = stringResource(R.string.rufox_debug_log_mark))
            }
            TextButton(onClick = RufoxDebugLog::clear) { Text(text = stringResource(R.string.rufox_debug_log_clear)) }
        }
        OutlinedTextField(
            value = filter,
            onValueChange = { filter = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            singleLine = true,
            placeholder = { Text(text = stringResource(R.string.rufox_debug_log_filter)) },
        )
        val shown = if (filter.isBlank()) lines else lines.filter { it.contains(filter.trim(), ignoreCase = true) }
        SelectionContainer(
            modifier =
                Modifier
                    .padding(16.dp)
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(8.dp),
            ) {
                if (shown.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.rufox_debug_log_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(shown) { line ->
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = lineColor(line),
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun lineColor(line: String) =
    when (line.getOrNull(LEVEL_INDEX)) {
        'E' -> MaterialTheme.colorScheme.error
        'W' -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }

@Composable
private fun SwitchRow(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(label),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

private const val VIEWER_LINES = 400
private const val REFRESH_MS = 1000L

// "MM-dd HH:mm:ss.SSS L/..." — the level letter follows the 18-character timestamp and a space.
private const val LEVEL_INDEX = 19
