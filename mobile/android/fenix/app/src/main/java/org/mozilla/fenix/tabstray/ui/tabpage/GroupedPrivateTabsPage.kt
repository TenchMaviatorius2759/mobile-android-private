/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.tabpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mozilla.components.compose.draggable.ItemInteractionHandler
import mozilla.components.compose.draggable.NoOpItemInteractionHandler
import org.mozilla.fenix.R
import org.mozilla.fenix.tabgroups.EditTabGroup
import org.mozilla.fenix.tabgroups.ExpandedTabGroup
import org.mozilla.fenix.tabgroups.ExpandedTabGroupActions
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.redux.state.TabGroupFormState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.Mode
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.PrivateBrowsingState
import org.mozilla.fenix.tabstray.redux.state.initializeTabGroupForm
import org.mozilla.fenix.tabstray.redux.state.newTabGroupForm
import org.mozilla.fenix.theme.FirefoxTheme

private sealed interface PrivateGroupPanel {
    data class PickTabs(val groupId: String? = null, val preselected: Set<String> = emptySet()) :
        PrivateGroupPanel

    data class Create(val ids: Set<String>) : PrivateGroupPanel

    data class View(val groupId: String) : PrivateGroupPanel

    data class Edit(val groupId: String) : PrivateGroupPanel
}

@Suppress("LongParameterList", "LongMethod")
@Composable
internal fun GroupedPrivateTabsPage(
    state: PrivateBrowsingState,
    displayTabsInGrid: Boolean,
    privateGroups: PrivateTabGroups,
    isSelected: Boolean,
    itemInteractionHandler: ItemInteractionHandler,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onTabClick: (TabsTrayItem.Tab) -> Unit,
    onCloseGroupTabs: (String) -> Unit,
) {
    val storedGroups by privateGroups.groups.collectAsState()
    val tabs =
        remember(state.tabs) {
            state.tabs.filterIsInstance<TabsTrayItem.Tab>().filter { it.private }
        }
    val groups = remember(tabs, storedGroups) { displayGroups(tabs, storedGroups) }
    val groupsByTab =
        remember(groups) { groups.flatMap { group -> group.tabs.map { it.id to group } }.toMap() }
    val trayItems =
        remember(tabs, groupsByTab) { tabs.map { groupsByTab[it.id] ?: it }.distinctBy { it.id } }
    val looseTabs = remember(tabs, groupsByTab) { tabs.filterNot { it.id in groupsByTab } }

    // Do not save private names, tab IDs, or open sheets into Android saved instance state.
    var panel by remember(isSelected) { mutableStateOf<PrivateGroupPanel?>(null) }
    var groupToClose by remember(isSelected) { mutableStateOf<String?>(null) }

    Column {
        if (looseTabs.isNotEmpty()) {
            OutlinedButton(
                onClick = { panel = PrivateGroupPanel.PickTabs() },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.rufox_private_group_create))
            }
        }

        TabLayout(
            tabs = trayItems,
            displayTabsInGrid = displayTabsInGrid,
            dragAndDropEnabled = false,
            displayTabGroupOnboarding = false,
            liveReorderEnabled = true,
            reorderingEnabled = groups.isEmpty(),
            selectedItemIndex = trayItems.indexOfFirst { it.isFocused }.coerceAtLeast(0),
            selectionMode = Mode.Normal,
            focusEnabled = true,
            itemInteractionHandler =
                if (groups.isEmpty()) itemInteractionHandler else NoOpItemInteractionHandler,
            modifier = Modifier.weight(1f).testTag(TabsTrayTestTag.PRIVATE_TABS_LIST),
            onTabClose = onTabClose,
            onItemClick = {
                when (it) {
                    is TabsTrayItem.Tab -> onTabClick(it)
                    is TabsTrayItem.TabGroup -> panel = PrivateGroupPanel.View(it.id)
                }
            },
            onItemLongClick = {
                if (it is TabsTrayItem.Tab) {
                    panel = PrivateGroupPanel.PickTabs(preselected = setOf(it.id))
                }
            },
            onEditTabGroupClick = { panel = PrivateGroupPanel.Edit(it.id) },
            onCloseTabGroupClick = {},
            onShareTabGroupClick = {},
            onDeleteTabGroupClick = { groupToClose = it.id },
            onUngroupTabGroupClick = { privateGroups.ungroup(it.id) },
            onTabGroupOnboardingDismiss = {},
        )
    }

    if (!isSelected) return
    PrivateGroupSheet(
        panel = panel,
        groups = groups,
        tabs = tabs,
        setPanel = { panel = it },
        privateGroups = privateGroups,
        displayTabsInGrid = displayTabsInGrid,
        onTabClick = onTabClick,
        onTabClose = onTabClose,
        onRequestClose = { groupToClose = it },
    )
    groups
        .firstOrNull { it.id == groupToClose }
        ?.let { group ->
            AlertDialog(
                onDismissRequest = { groupToClose = null },
                title = { Text(stringResource(R.string.rufox_private_group_close_title)) },
                text = {
                    Text(stringResource(R.string.rufox_private_group_close_body, group.title))
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            groupToClose = null
                            panel = null
                            onCloseGroupTabs(group.id)
                        }
                    ) {
                        Text(stringResource(R.string.rufox_private_group_close_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { groupToClose = null }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
        }
}

@Suppress("LongParameterList", "LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrivateGroupSheet(
    panel: PrivateGroupPanel?,
    groups: List<TabsTrayItem.TabGroup>,
    tabs: List<TabsTrayItem.Tab>,
    setPanel: (PrivateGroupPanel?) -> Unit,
    privateGroups: PrivateTabGroups,
    displayTabsInGrid: Boolean,
    onTabClick: (TabsTrayItem.Tab) -> Unit,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onRequestClose: (String) -> Unit,
) {
    val currentPanel = panel ?: return
    val groupId =
        when (currentPanel) {
            is PrivateGroupPanel.PickTabs -> currentPanel.groupId
            is PrivateGroupPanel.View -> currentPanel.groupId
            is PrivateGroupPanel.Edit -> currentPanel.groupId
            is PrivateGroupPanel.Create -> null
        }
    val currentGroup = groups.firstOrNull { it.id == groupId }
    if (groupId != null && currentGroup == null) return

    ModalBottomSheet(
        onDismissRequest = { setPanel(null) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.82f)) {
            when (currentPanel) {
                is PrivateGroupPanel.PickTabs -> {
                    val unavailable =
                        groups
                            .filterNot { it.id == groupId }
                            .flatMap { it.tabs }
                            .mapTo(mutableSetOf()) { it.id }
                    PrivateTabPicker(
                        candidates = tabs.filterNot { it.id in unavailable },
                        preselected = currentPanel.preselected,
                        editing = groupId != null,
                        onConfirm = { ids ->
                            if (groupId == null) {
                                setPanel(PrivateGroupPanel.Create(ids))
                            } else {
                                privateGroups.setMembers(groupId, ids)
                                setPanel(null)
                            }
                        },
                    )
                }

                is PrivateGroupPanel.Create -> {
                    PrivateGroupForm(initial = newTabGroupForm(groups)) { title, theme ->
                        privateGroups.create(title, theme, currentPanel.ids)
                        setPanel(null)
                    }
                }

                is PrivateGroupPanel.Edit -> {
                    currentGroup?.let { group ->
                        PrivateGroupForm(initial = group.initializeTabGroupForm()) { title, theme ->
                            privateGroups.edit(group.id, title, theme)
                            setPanel(null)
                        }
                    }
                }

                is PrivateGroupPanel.View -> {
                    currentGroup?.let { group ->
                        ExpandedTabGroup(
                            group = group,
                            displayTabsInGrid = displayTabsInGrid,
                            itemInteractionHandler = NoOpItemInteractionHandler,
                            actions =
                                ExpandedTabGroupActions(
                                    onItemClick = { if (it is TabsTrayItem.Tab) onTabClick(it) },
                                    onTabClose = { tab ->
                                        if (group.tabs.size == 1) setPanel(null)
                                        onTabClose(tab)
                                    },
                                    onDeleteTabGroupClick = { onRequestClose(group.id) },
                                    onEditTabGroupClick = {
                                        setPanel(PrivateGroupPanel.Edit(group.id))
                                    },
                                    onCloseTabGroupClick = {},
                                    onUngroupTabGroupClick = {
                                        privateGroups.ungroup(group.id)
                                        setPanel(null)
                                    },
                                    onAddNewTabClick = {
                                        setPanel(
                                            PrivateGroupPanel.PickTabs(
                                                groupId = group.id,
                                                preselected = group.tabs.map { it.id }.toSet(),
                                            )
                                        )
                                    },
                                    onShareTabGroupClick = {},
                                ),
                        )
                    }
                }
            }
        }
    }
}

private fun displayGroups(
    tabs: List<TabsTrayItem.Tab>,
    groups: List<PrivateTabGroups.Group>,
): List<TabsTrayItem.TabGroup> {
    val groupIdByTab = groups.flatMap { group -> group.tabIds.map { it to group.id } }.toMap()
    val tabsByGroup = tabs.groupBy { groupIdByTab[it.id] }
    return groups.mapNotNull { group ->
        val members = tabsByGroup[group.id] ?: return@mapNotNull null
        TabsTrayItem.TabGroup(
            id = group.id,
            title = group.title,
            theme = group.theme,
            tabs = members,
            isFocused = members.any { it.isFocused },
            initialScrollIndex = members.indexOfFirst { it.isFocused }.coerceAtLeast(0),
        )
    }
}

@Composable
private fun PrivateGroupForm(initial: TabGroupFormState, onSave: (String, TabGroupTheme) -> Unit) {
    var form by remember(initial.tabGroupId) { mutableStateOf(initial) }
    val defaultTitle =
        stringResource(R.string.create_tab_group_form_default_name, form.nextTabGroupNumber)
    EditTabGroup(
        formState = form,
        onTabGroupNameChange = { form = form.copy(name = it) },
        onTabGroupThemeChange = { form = form.copy(theme = it) },
        onConfirmSave = {
            onSave(form.name.trim().ifBlank { initial.name.ifBlank { defaultTitle } }, form.theme)
        },
    )
}

@Composable
private fun PrivateTabPicker(
    candidates: List<TabsTrayItem.Tab>,
    preselected: Set<String>,
    editing: Boolean,
    onConfirm: (Set<String>) -> Unit,
) {
    var selected by remember { mutableStateOf(preselected) }
    val liveSelected = selected.intersect(candidates.mapTo(mutableSetOf()) { it.id })
    Column(
        modifier = Modifier.fillMaxHeight().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text =
                stringResource(
                    if (editing) R.string.rufox_private_group_members
                    else R.string.rufox_private_group_create
                ),
            style = FirefoxTheme.typography.headline7,
        )
        Text(
            stringResource(R.string.rufox_private_group_session_only),
            style = FirefoxTheme.typography.caption,
        )
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(candidates, key = { it.id }) { tab ->
                val checked = tab.id in selected
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = {
                                    selected = if (it) selected + tab.id else selected - tab.id
                                },
                            )
                            .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(
                        text = tab.title.ifBlank { tab.url },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Button(
            enabled = liveSelected.isNotEmpty(),
            onClick = { onConfirm(liveSelected) },
            modifier = Modifier.align(Alignment.End).padding(bottom = 16.dp),
        ) {
            Text(
                stringResource(
                    if (editing) R.string.create_tab_group_save_button
                    else R.string.rufox_private_group_next
                )
            )
        }
    }
}
