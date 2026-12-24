package org.mozilla.fenix.tabgroups.strip.redux

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.feature.tabdata.coordinator.TabDataCoordinator
import mozilla.components.feature.tabdata.coordinator.data.TabsSnapshot
import mozilla.components.lib.state.Middleware
import mozilla.components.lib.state.Store
import mozilla.components.lib.state.ext.flow
import org.mozilla.fenix.tabgroups.PrivateTabGroups

class TabGroupsStripMiddleware(
    private val tabDataCoordinator: TabDataCoordinator,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val closeTab: (String) -> Unit = {},
    private val addTab: (groupId: String) -> String? = { null },
    private val onFocusedTabClick: (String) -> Unit = {},
    private val browserStore: BrowserStore? = null,
    private val privateTabGroups: PrivateTabGroups? = null,
    private val selectTab: (String) -> Unit = { tabDataCoordinator.selectTab(it) },
) : Middleware<TabGroupsStripState, TabGroupsStripAction> {
    override fun invoke(
        store: Store<TabGroupsStripState, TabGroupsStripAction>,
        next: (TabGroupsStripAction) -> Unit,
        action: TabGroupsStripAction,
    ) {
        val visibleState = store.state as? TabGroupsStripState.TabGroupStripVisible

        next(action)

        when (action) {
            is TabGroupsStripAction.InitializeDataObservation -> observeTabData(store)
            is TabGroupsStripAction.TabClicked ->
                if (action.tabId != visibleState?.focusedTabId) {
                    selectTab(action.tabId)
                } else {
                    onFocusedTabClick(action.tabId)
                }
            is TabGroupsStripAction.CloseTabClicked -> closeTab(action.tabId)
            is TabGroupsStripAction.AddTabClicked -> visibleState?.let { addTabToGroup(it.groupId) }
            is TabGroupsStripAction.TabGroupChanged,
            is TabGroupsStripAction.TabGroupCleared,
            is TabGroupsStripAction.ExpandGroupClicked -> Unit
        }
    }

    private fun addTabToGroup(groupId: String) {
        val tabId = addTab(groupId) ?: return
        val priv = privateTabGroups
        val bStore = browserStore
        val isPrivateGroup = priv?.groups?.value?.any { it.id == groupId } == true
        if (isPrivateGroup && priv != null && bStore != null) {
            scope.launch(dispatcher) {
                val ready =
                    withTimeoutOrNull(PRIVATE_TAB_WAIT_MS) {
                        bStore.flow().first { state -> state.tabs.any { it.id == tabId && it.content.private } }
                    }
                if (ready != null) {
                    priv.addToGroup(groupId, setOf(tabId))
                }
            }
        } else {
            scope.launch(dispatcher) { tabDataCoordinator.addTabsToTabGroup(groupId, listOf(tabId)) }
        }
    }

    private fun observeTabData(store: Store<TabGroupsStripState, TabGroupsStripAction>) {
        val bStore = browserStore
        val priv = privateTabGroups
        scope.launch(dispatcher) {
            if (bStore != null && priv != null) {
                combine(tabDataCoordinator.tabsSnapshot, bStore.flow(), priv.groups) { snapshot, browserState, groups ->
                    resolveStripAction(snapshot, browserState, groups)
                }.collect { action ->
                    store.dispatch(action)
                }
            } else {
                tabDataCoordinator.tabsSnapshot.collect { snapshot ->
                    store.dispatch(snapshot.toTabGroupAction())
                }
            }
        }
    }

    private companion object {
        const val PRIVATE_TAB_WAIT_MS = 2_000L
    }
}

private fun resolveStripAction(
    snapshot: TabsSnapshot?,
    browserState: BrowserState,
    privateGroups: List<PrivateTabGroups.Group>,
): TabGroupsStripAction {
    val selected = browserState.selectedTab
    if (selected?.content?.private == true) {
        val group = privateGroups.firstOrNull { selected.id in it.tabIds } ?: return TabGroupsStripAction.TabGroupCleared
        val privateTabsById = browserState.tabs.filter { it.content.private }.associateBy { it.id }
        val tabs =
            group.tabIds
                .mapNotNull { privateTabsById[it] }
                .map { tab ->
                    TabGroupsStripState.Tab(
                        id = tab.id,
                        url = tab.content.url,
                        title = tab.content.title,
                        isFocused = tab.id == selected.id,
                    )
                }
        if (tabs.isEmpty()) return TabGroupsStripAction.TabGroupCleared
        return TabGroupsStripAction.TabGroupChanged(groupId = group.id, groupTitle = group.title, tabs = tabs)
    }
    return snapshot.toTabGroupAction()
}

private fun TabsSnapshot?.toTabGroupAction(): TabGroupsStripAction {
    val snapshot = this ?: return TabGroupsStripAction.TabGroupCleared

    val selectedTab = snapshot.selectedTab
    val group = selectedTab?.tabGroupId?.let { groupId -> snapshot.openTabGroups.find { it.id == groupId } }

    if (selectedTab == null || group == null) {
        return TabGroupsStripAction.TabGroupCleared
    }

    val tabsById = snapshot.normalTabs.associateBy { it.id }
    val tabs =
        group.tabIds
            .mapNotNull { tabsById[it] }
            .map { tab ->
                TabGroupsStripState.Tab(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    isFocused = tab.id == selectedTab.id,
                )
            }
    return TabGroupsStripAction.TabGroupChanged(groupId = group.id, groupTitle = group.title, tabs = tabs)
}
