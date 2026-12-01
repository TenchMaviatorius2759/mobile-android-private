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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import mozilla.components.browser.state.selector.normalTabs
import mozilla.components.browser.state.state.selectedOrDefaultSearchEngine
import mozilla.components.feature.search.ext.buildSearchUrl
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.support.ktx.kotlin.toNormalizedUrl
import mozilla.components.support.ktx.util.URLStringUtils
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.containers.RufoxContainerBadge
import org.mozilla.fenix.containers.RufoxContainers
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Settings → Privacy and security → Containers. Lists the containers with their open tabs and
 * lets the user open a new tab in one, close its tabs or wipe its cookies and site data.
 */
class RufoxContainersFragment : Fragment(), SystemInsetsPaddedFragment {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    val tabCounts by requireComponents.core.store.observeAsComposableState { state ->
                        state.normalTabs.groupingBy { it.contextId }.eachCount()
                    }
                    RufoxContainersScreen(
                        tabCounts = tabCounts,
                        onOpen = ::openTab,
                        onCloseTabs = ::closeTabs,
                        onClear = ::clearData,
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_containers_title))
    }

    private fun openTab(container: RufoxContainers.Container, input: String) {
        val url = urlFor(input) ?: return
        requireComponents.useCases.tabsUseCases.addTab(
            url = url,
            selectTab = true,
            startLoading = true,
            contextId = container.contextId,
        )
        findNavController().navigate(NavGraphDirections.actionGlobalBrowser())
    }

    /**
     * Turns what the user typed into a page address. Only http and https addresses are opened
     * as typed; anything else, including javascript: and file: links, becomes a search.
     */
    private fun urlFor(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (URLStringUtils.isURLLike(text)) {
            val url = text.toNormalizedUrl()
            if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                return url
            }
        }
        return requireComponents.core.store.state.search.selectedOrDefaultSearchEngine?.buildSearchUrl(text)
    }

    private fun closeTabs(container: RufoxContainers.Container) {
        val store = requireComponents.core.store
        val ids = store.state.normalTabs.filter { it.contextId == container.contextId }.map { it.id }
        if (ids.isNotEmpty()) requireComponents.useCases.tabsUseCases.removeTabs(ids)
    }

    private fun clearData(container: RufoxContainers.Container) {
        requireComponents.core.geckoRuntime.storageController.clearDataForSessionContext(container.contextId)
        Toast.makeText(requireContext(), R.string.rufox_containers_cleared, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun RufoxContainersScreen(
    tabCounts: Map<String?, Int>,
    onOpen: (RufoxContainers.Container, String) -> Unit,
    onCloseTabs: (RufoxContainers.Container) -> Unit,
    onClear: (RufoxContainers.Container) -> Unit,
) {
    var newTabFor by remember { mutableStateOf<RufoxContainers.Container?>(null) }
    var clearFor by remember { mutableStateOf<RufoxContainers.Container?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "intro") {
            Text(
                text = stringResource(R.string.rufox_containers_intro),
                modifier =
                    Modifier
                        .padding(16.dp)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        items(RufoxContainers.all, key = { it.contextId }) { container ->
            ContainerRow(
                container = container,
                tabCount = tabCounts[container.contextId] ?: 0,
                onNewTab = { newTabFor = container },
                onCloseTabs = { onCloseTabs(container) },
                onClear = { clearFor = container },
            )
        }
    }

    newTabFor?.let { container ->
        NewTabDialog(
            container = container,
            onOpen = { input ->
                newTabFor = null
                onOpen(container, input)
            },
            onDismiss = { newTabFor = null },
        )
    }

    clearFor?.let { container ->
        AlertDialog(
            onDismissRequest = { clearFor = null },
            title = {
                Text(text = stringResource(R.string.rufox_containers_clear_title, stringResource(container.nameRes)))
            },
            text = { Text(text = stringResource(R.string.rufox_containers_clear_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearFor = null
                        onClear(container)
                    },
                ) {
                    Text(text = stringResource(R.string.rufox_containers_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearFor = null }) {
                    Text(text = stringResource(R.string.rufox_containers_cancel))
                }
            },
        )
    }
}

@Composable
private fun ContainerRow(
    container: RufoxContainers.Container,
    tabCount: Int,
    onNewTab: () -> Unit,
    onCloseTabs: () -> Unit,
    onClear: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RufoxContainerBadge(container = container, size = 32.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = stringResource(container.nameRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        if (tabCount > 0) {
                            pluralStringResource(R.plurals.rufox_tabs_count, tabCount, tabCount)
                        } else {
                            stringResource(R.string.rufox_containers_no_tabs)
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(modifier = Modifier.padding(start = 40.dp)) {
            TextButton(onClick = onNewTab) { Text(text = stringResource(R.string.rufox_containers_new_tab)) }
            if (tabCount > 0) {
                TextButton(onClick = onCloseTabs) { Text(text = stringResource(R.string.rufox_containers_close_tabs)) }
            }
            TextButton(onClick = onClear) { Text(text = stringResource(R.string.rufox_containers_clear)) }
        }
    }
}

@Composable
private fun NewTabDialog(
    container: RufoxContainers.Container,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { RufoxContainerBadge(container = container, size = 32.dp) },
        title = {
            Text(text = stringResource(R.string.rufox_containers_new_tab_title, stringResource(container.nameRes)))
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                placeholder = { Text(text = stringResource(R.string.rufox_containers_new_tab_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (input.isNotBlank()) onOpen(input) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onOpen(input) }, enabled = input.isNotBlank()) {
                Text(text = stringResource(R.string.rufox_containers_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}
