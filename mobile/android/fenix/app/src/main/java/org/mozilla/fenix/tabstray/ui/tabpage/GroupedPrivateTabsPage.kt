package org.mozilla.fenix.tabstray.ui.tabpage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import mozilla.components.compose.draggable.ItemInteractionHandler
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.tabgroups.AddToTabGroup
import org.mozilla.fenix.tabgroups.CloseLastTabAndDeleteTabGroupConfirmationDialog
import org.mozilla.fenix.tabgroups.DeleteTabGroupConfirmationDialog
import org.mozilla.fenix.tabgroups.EditTabGroup
import org.mozilla.fenix.tabgroups.ExpandedTabGroup
import org.mozilla.fenix.tabgroups.ExpandedTabGroupActions
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import org.mozilla.fenix.tabgroups.RufoxTabGroupName
import org.mozilla.fenix.tabgroups.UngroupTabGroupConfirmationDialog
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.redux.state.TabGroupFormState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.DragProcessingState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.Mode
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.PrivateBrowsingState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.TabsTrayConfig
import org.mozilla.fenix.tabstray.redux.state.initializeTabGroupForm
import org.mozilla.fenix.tabstray.redux.state.newTabGroupForm
import org.mozilla.fenix.utils.rufoxBottomSheetScrollGuard

internal sealed interface PrivateTabsCommand {
    data object EnterSelectMode : PrivateTabsCommand
    data object SelectAll : PrivateTabsCommand
    data object NewTabGroup : PrivateTabsCommand
}

private sealed interface PrivateGroupPanel {
    data class Choose(val ids: Set<String>) : PrivateGroupPanel

    data class Create(val ids: Set<String>) : PrivateGroupPanel

    data object CreateStarter : PrivateGroupPanel

    data class View(val groupId: String) : PrivateGroupPanel

    data class Edit(val groupId: String) : PrivateGroupPanel
}

private sealed interface PrivateGroupConfirmation {
    val groupId: String

    data class Delete(override val groupId: String) : PrivateGroupConfirmation

    data class Ungroup(override val groupId: String) : PrivateGroupConfirmation

    data class CloseLast(override val groupId: String, val tabId: String) : PrivateGroupConfirmation
}

@Suppress("LongParameterList", "LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GroupedPrivateTabsPage(
    state: PrivateBrowsingState,
    config: TabsTrayConfig,
    privateGroups: PrivateTabGroups,
    isSelected: Boolean,
    command: PrivateTabsCommand? = null,
    onCommandConsumed: () -> Unit = {},
    onSelectModeChanged: (Boolean) -> Unit = {},
    onMoveTabs: (List<String>, List<String>, Boolean) -> Unit,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onTabClick: (TabsTrayItem.Tab) -> Unit,
    onCloseGroupTabs: (String) -> Unit,
    onCloseSelectedTabs: (List<String>) -> Unit = {},
    onAddNewTabToGroup: (String) -> Unit,
    onCreateStarterGroup: (String, TabGroupTheme) -> Unit = { _, _ -> },
) {
    val storedGroups by privateGroups.groups.collectAsState()
    val tabs =
        remember(state.tabs) {
            state.tabs.filterIsInstance<TabsTrayItem.Tab>().filter { it.private }
        }
    val groups = remember(tabs, storedGroups) { displayGroups(tabs, storedGroups) }
    val groupsByTab =
        remember(groups) {
            groups.flatMap { group -> group.tabs.map { it.id to group } }.toMap()
        }
    val trayItems =
        remember(tabs, groupsByTab) {
            tabs.map { groupsByTab[it.id] ?: it }.distinctBy { it.id }
        }

    var selectedIds by remember(isSelected) { mutableStateOf<Set<String>?>(null) }
    var panel by remember(isSelected) { mutableStateOf<PrivateGroupPanel?>(null) }
    var confirmation by remember(isSelected) { mutableStateOf<PrivateGroupConfirmation?>(null) }
    var dragState by remember(isSelected) { mutableStateOf(DragProcessingState.UNINITIALIZED) }
    var confirmUngroup by remember { mutableStateOf(true) }
    val selected = selectedIds
    val selectedItems = trayItems.filter { it.id in selected.orEmpty() }
    val selection =
        if (selected == null) Mode.Normal
        else
            Mode.Select(
                selectedTabs = selectedItems.filterIsInstance<TabsTrayItem.Tab>().toSet(),
                selectedTabGroups = selectedItems.filterIsInstance<TabsTrayItem.TabGroup>().toSet(),
            )
    val displayedItems by rememberUpdatedState(trayItems)
    val moveTabs by rememberUpdatedState(onMoveTabs)
    val canInteract by
        rememberUpdatedState(
            isSelected && selected == null && panel == null && confirmation == null
        )

    LaunchedEffect(isSelected, selected != null) {
        onSelectModeChanged(isSelected && selected != null)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectModeChanged(false) }
    }

    LaunchedEffect(isSelected, command) {
        if (!isSelected || command == null) return@LaunchedEffect
        when (command) {
            PrivateTabsCommand.EnterSelectMode -> selectedIds = emptySet()
            PrivateTabsCommand.SelectAll -> selectedIds = displayedItems.map { it.id }.toSet()
            PrivateTabsCommand.NewTabGroup -> panel = PrivateGroupPanel.CreateStarter
        }
        onCommandConsumed()
    }

    val interactions =
        remember(isSelected, privateGroups) {
            object : ItemInteractionHandler {
                override fun onMove(sourceKey: Any, targetKey: Any?, placeAfter: Boolean) {
                    if (!canInteract || sourceKey == targetKey) return
                    val source = displayedItems.firstOrNull { it.id == sourceKey } ?: return
                    val target = displayedItems.firstOrNull { it.id == targetKey } ?: return
                    moveTabs(source.memberIds(), target.memberIds(), placeAfter)
                }

                override fun onDrop(sourceKey: Any, targetKey: Any) {
                    val source = displayedItems.firstOrNull { it.id == sourceKey }
                    val target = displayedItems.firstOrNull { it.id == targetKey }
                    if (
                        !canInteract || source == null || target == null || source.id == target.id
                    ) {
                        dragState = DragProcessingState.COMPLETED
                        return
                    }
                    if (source is TabsTrayItem.Tab && target is TabsTrayItem.Tab) {
                        panel = PrivateGroupPanel.Create(setOf(target.id, source.id))
                        dragState = DragProcessingState.EDIT_IN_PROGRESS
                        return
                    }
                    when {
                        source is TabsTrayItem.TabGroup && target is TabsTrayItem.TabGroup ->
                            privateGroups.mergeGroups(source.id, target.id)
                        target is TabsTrayItem.TabGroup ->
                            privateGroups.addToGroup(target.id, setOf(source.id))
                        source is TabsTrayItem.TabGroup ->
                            privateGroups.addToGroup(source.id, setOf(target.id))
                    }
                    dragState = DragProcessingState.COMPLETED
                }

                override fun onDragCancel() {
                    dragState = DragProcessingState.COMPLETED
                }

                override fun onDragStart(sourceKey: Any, preserveSelectMode: Boolean) {
                    dragState = DragProcessingState.DRAG_IN_PROGRESS
                }
            }
        }

    fun requestUngroup(id: String) {
        if (confirmUngroup) {
            confirmation = PrivateGroupConfirmation.Ungroup(id)
        } else {
            privateGroups.ungroup(id)
            panel = null
        }
    }

    BackHandler(enabled = isSelected && selected != null && panel == null) { selectedIds = null }

    Column {
        if (selected != null) {
            TopAppBar(
                title = {
                    Text(
                        if (selectedItems.isEmpty())
                            stringResource(R.string.tab_tray_multi_select_title_empty)
                        else
                            stringResource(
                                R.string.tab_tray_multi_select_title,
                                selectedItems.size,
                            ),
                        modifier = Modifier.testTag(TabsTrayTestTag.SELECTION_COUNTER),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { selectedIds = null }) {
                        Icon(
                            painterResource(iconsR.drawable.mozac_ic_back_24),
                            contentDescription =
                                stringResource(
                                    R.string.tab_tray_close_multiselect_content_description
                                ),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = selectedItems.isNotEmpty(),
                        onClick = {
                            val ids = selectedItems.flatMap { it.memberIds() }.toSet()
                            panel =
                                if (groups.isEmpty()) PrivateGroupPanel.Create(ids)
                                else PrivateGroupPanel.Choose(ids)
                        },
                    ) {
                        Icon(
                            painterResource(iconsR.drawable.mozac_ic_tab_group_24),
                            contentDescription =
                                stringResource(
                                    R.string.tab_manager_multiselect_menu_item_add_to_tab_group
                                ),
                        )
                    }
                    IconButton(
                        enabled = selectedItems.isNotEmpty(),
                        onClick = {
                            val ids = selectedItems.flatMap { it.memberIds() }.distinct()
                            selectedIds = null
                            if (ids.isNotEmpty()) {
                                onCloseSelectedTabs(ids)
                            }
                        },
                    ) {
                        Icon(
                            painterResource(iconsR.drawable.mozac_ic_delete_24),
                            contentDescription =
                                stringResource(
                                    R.string.tab_manager_multiselect_menu_item_close_content_description
                                ),
                        )
                    }
                },
            )
        }

        TabLayout(
            tabs = trayItems,
            displayTabsInGrid = config.displayTabsInGrid,
            dragAndDropEnabled = config.tabGroupsDragAndDropEnabled,
            dragProcessingState = dragState,
            displayTabGroupOnboarding = false,
            liveReorderEnabled = config.tabGroupsLiveReorderEnabled,
            reorderingEnabled = selected == null,
            selectedItemIndex = trayItems.indexOfFirst { it.isFocused }.coerceAtLeast(0),
            selectionMode = selection,
            focusEnabled = true,
            itemInteractionHandler = interactions,
            modifier = Modifier.weight(1f).testTag(TabsTrayTestTag.PRIVATE_TABS_LIST),
            onTabClose = onTabClose,
            onItemClick = {
                if (selected != null) {
                    selectedIds = if (it.id in selected) selected - it.id else selected + it.id
                } else {
                    when (it) {
                        is TabsTrayItem.Tab -> onTabClick(it)
                        is TabsTrayItem.TabGroup -> panel = PrivateGroupPanel.View(it.id)
                    }
                }
            },
            onItemLongClick = { selectedIds = selected.orEmpty() + it.id },
            onEditTabGroupClick = { panel = PrivateGroupPanel.Edit(it.id) },
            onCloseTabGroupClick = {},
            onShareTabGroupClick = {},
            onDeleteTabGroupClick = { confirmation = PrivateGroupConfirmation.Delete(it.id) },
            onUngroupTabGroupClick = { requestUngroup(it.id) },
            onTabGroupOnboardingDismiss = {},
        )
    }

    if (!isSelected) return
    PrivateGroupSheet(
        panel = panel,
        tabs = tabs,
        groups = groups,
        privateGroups = privateGroups,
        displayTabsInGrid = config.displayTabsInGrid,
        onTabClick = onTabClick,
        onTabClose = onTabClose,
        onAddNewTabToGroup = onAddNewTabToGroup.takeIf { config.homepageAsNewTabEnabled },
        onCreateStarterGroup = { title, theme ->
            panel = null
            dragState = DragProcessingState.COMPLETED
            onCreateStarterGroup(title, theme)
        },
        onRequestConfirmation = { confirmation = it },
        onUngroup = ::requestUngroup,
        setPanel = { panel = it },
        finishGrouping = { groupId ->
            dragState = DragProcessingState.COMPLETED
            selectedIds = null
            panel = groupId?.let { PrivateGroupPanel.View(it) }
        },
        onDismiss = {
            dragState = DragProcessingState.COMPLETED
            panel = null
        },
    )
    val request = confirmation ?: return
    val group = groups.firstOrNull { it.id == request.groupId } ?: return
    val cancel = { confirmation = null }
    when (request) {
        is PrivateGroupConfirmation.Delete ->
            DeleteTabGroupConfirmationDialog(
                onConfirmDelete = {
                    cancel()
                    panel = null
                    onCloseGroupTabs(group.id)
                },
                onCancel = cancel,
            )
        is PrivateGroupConfirmation.Ungroup ->
            UngroupTabGroupConfirmationDialog(
                onConfirmUngroup = { dontAskAgain ->
                    confirmUngroup = !dontAskAgain
                    cancel()
                    panel = null
                    privateGroups.ungroup(group.id)
                },
                onCancel = cancel,
            )
        is PrivateGroupConfirmation.CloseLast ->
            CloseLastTabAndDeleteTabGroupConfirmationDialog(
                onConfirmDelete = {
                    cancel()
                    group.tabs.find { it.id == request.tabId }?.let(onTabClose)
                },
                onCancel = cancel,
            )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EmptyPrivateStarterGroupSheet(
    onCreateStarterGroup: (String, TabGroupTheme) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.82f).rufoxBottomSheetScrollGuard()) {
            PrivateGroupForm(initial = newTabGroupForm(emptyList(), suggestedName = "")) { title, theme ->
                onDismiss()
                onCreateStarterGroup(title, theme)
            }
        }
    }
}

@Suppress("LongParameterList", "LongMethod")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrivateGroupSheet(
    panel: PrivateGroupPanel?,
    tabs: List<TabsTrayItem.Tab>,
    groups: List<TabsTrayItem.TabGroup>,
    privateGroups: PrivateTabGroups,
    displayTabsInGrid: Boolean,
    onTabClick: (TabsTrayItem.Tab) -> Unit,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onAddNewTabToGroup: ((String) -> Unit)?,
    onCreateStarterGroup: (String, TabGroupTheme) -> Unit,
    onRequestConfirmation: (PrivateGroupConfirmation) -> Unit,
    onUngroup: (String) -> Unit,
    setPanel: (PrivateGroupPanel?) -> Unit,
    finishGrouping: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentPanel = panel ?: return
    val groupId =
        when (currentPanel) {
            is PrivateGroupPanel.View -> currentPanel.groupId
            is PrivateGroupPanel.Edit -> currentPanel.groupId
            else -> null
        }
    val currentGroup = groups.firstOrNull { it.id == groupId }
    if (groupId != null && currentGroup == null) {
        LaunchedEffect(groupId) { onDismiss() }
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxHeight(0.82f).rufoxBottomSheetScrollGuard()) {
            when (currentPanel) {
                is PrivateGroupPanel.Choose ->
                    AddToTabGroup(
                        tabGroups = groups,
                        onAddToNewTabGroup = {
                            setPanel(PrivateGroupPanel.Create(currentPanel.ids))
                        },
                        onAddToExistingTabGroup = { group ->
                            privateGroups.addToGroup(group.id, currentPanel.ids)
                            finishGrouping(group.id)
                        },
                    )
                is PrivateGroupPanel.Create -> {
                    val tabsById = tabs.associateBy { it.id }
                    val suggestedName =
                        RufoxTabGroupName.fromUrls(currentPanel.ids.mapNotNull { tabsById[it]?.url }).orEmpty()
                    PrivateGroupForm(initial = newTabGroupForm(groups, suggestedName = suggestedName)) { title, theme ->
                        finishGrouping(privateGroups.create(title, theme, currentPanel.ids))
                    }
                }
                PrivateGroupPanel.CreateStarter -> {
                    PrivateGroupForm(initial = newTabGroupForm(groups, suggestedName = "")) { title, theme ->
                        onCreateStarterGroup(title, theme)
                    }
                }
                is PrivateGroupPanel.Edit -> {
                    currentGroup?.let { group ->
                        PrivateGroupForm(initial = group.initializeTabGroupForm()) { title, theme ->
                            privateGroups.edit(group.id, title, theme)
                            setPanel(PrivateGroupPanel.View(group.id))
                        }
                    }
                }
                is PrivateGroupPanel.View -> {
                    currentGroup?.let { group ->
                        val reorder =
                            remember(privateGroups, group.id) {
                                object : ItemInteractionHandler {
                                    override fun onMove(
                                        sourceKey: Any,
                                        targetKey: Any?,
                                        placeAfter: Boolean,
                                    ) {
                                        if (sourceKey is String && targetKey is String) {
                                            privateGroups.moveWithinGroup(
                                                group.id,
                                                sourceKey,
                                                targetKey,
                                                placeAfter,
                                            )
                                        }
                                    }

                                    override fun onDrop(sourceKey: Any, targetKey: Any) = Unit

                                    override fun onDragCancel() = Unit

                                    override fun onDragStart(
                                        sourceKey: Any,
                                        preserveSelectMode: Boolean,
                                    ) = Unit
                                }
                            }
                        ExpandedTabGroup(
                            group = group,
                            displayTabsInGrid = displayTabsInGrid,
                            itemInteractionHandler = reorder,
                            actions =
                                ExpandedTabGroupActions(
                                    onItemClick = { if (it is TabsTrayItem.Tab) onTabClick(it) },
                                    onTabClose = { tab ->
                                        if (group.tabs.size == 1) {
                                            onRequestConfirmation(
                                                PrivateGroupConfirmation.CloseLast(group.id, tab.id)
                                            )
                                        } else {
                                            onTabClose(tab)
                                        }
                                    },
                                    onDeleteTabGroupClick = {
                                        onRequestConfirmation(
                                            PrivateGroupConfirmation.Delete(group.id)
                                        )
                                    },
                                    onEditTabGroupClick = {
                                        setPanel(PrivateGroupPanel.Edit(group.id))
                                    },
                                    onCloseTabGroupClick = {},
                                    onUngroupTabGroupClick = { onUngroup(group.id) },
                                    onAddNewTabClick =
                                        onAddNewTabToGroup?.let { add -> { add(group.id) } },
                                    onShareTabGroupClick = {},
                                ),
                        )
                    }
                }
            }
        }
    }
}

private fun TabsTrayItem.memberIds(): List<String> =
    when (this) {
        is TabsTrayItem.Tab -> listOf(id)
        is TabsTrayItem.TabGroup -> tabs.map { it.id }
    }

private fun displayGroups(
    tabs: List<TabsTrayItem.Tab>,
    groups: List<PrivateTabGroups.Group>,
): List<TabsTrayItem.TabGroup> {
    val tabsById = tabs.associateBy { it.id }
    return groups.mapNotNull { group ->
        val members = group.tabIds.mapNotNull(tabsById::get)
        if (members.isEmpty()) return@mapNotNull null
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
    var form by remember(initial.tabGroupId, initial.name) { mutableStateOf(initial) }
    val defaultTitle =
        stringResource(R.string.create_tab_group_form_default_name, form.nextTabGroupNumber)
    EditTabGroup(
        formState = form,
        onTabGroupNameChange = { form = form.copy(name = it, edited = true) },
        onTabGroupThemeChange = { form = form.copy(theme = it) },
        onConfirmSave = {
            onSave(form.name.trim().ifBlank { initial.name.ifBlank { defaultTitle } }, form.theme)
        },
    )
}
