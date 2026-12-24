package mozilla.components.browser.state.reducer

import kotlin.math.max
import mozilla.components.browser.state.action.TabListAction
import mozilla.components.browser.state.selector.findTab
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.state.recover.toTabSessionStates

internal object TabListReducer {
    @Suppress("LongMethod", "CognitiveComplexMethod")
    fun reduce(state: BrowserState, action: TabListAction): BrowserState {
        return when (action) {
            is TabListAction.AddTabAction -> {
                requireUniqueTab(state, action.tab)

                val updatedTabList =
                    if (action.tab.parentId != null) {
                        val parentIndex = state.tabs.indexOfFirst { it.id == action.tab.parentId }
                        require(parentIndex != -1) {
                            "The parent does not exist"
                        }

                        val childIndex = parentIndex + 1
                        state.tabs.subList(0, childIndex) + action.tab + state.tabs.subList(childIndex, state.tabs.size)
                    } else {
                        state.tabs + action.tab
                    }

                state.copy(
                    tabs = updatedTabList,
                    selectedTabId =
                        if (action.select || state.selectedTabId == null) {
                            action.tab.id
                        } else {
                            state.selectedTabId
                        },
                )
            }

            is TabListAction.AddMultipleTabsAction -> {
                action.tabs.forEach { requireUniqueTab(state, it) }

                action.tabs
                    .find { tab -> tab.parentId != null }
                    ?.let {
                        throw IllegalArgumentException("Adding multiple tabs with a parent id is not supported")
                    }

                state.copy(
                    tabs = state.tabs + action.tabs,
                    selectedTabId =
                        if (state.selectedTabId == null) {
                            action.tabs.find { tab -> !tab.content.private }?.id
                        } else {
                            state.selectedTabId
                        },
                )
            }

            is TabListAction.MoveTabsAction -> {
                val tabTarget = state.findTab(action.targetTabId)
                if (tabTarget == null) {
                    state
                } else {
                    val targetPosition = state.tabs.indexOf(tabTarget) + (if (action.placeAfter) 1 else 0)
                    val positionOffset =
                        state.tabs
                            .filterIndexed { index, tab ->
                                (index < targetPosition && tab.id in action.tabIds)
                            }
                            .count()
                    val finalPos = targetPosition - positionOffset
                    val (movedTabs, unmovedTabs) = state.tabs.partition { it.id in action.tabIds }
                    val updatedTabList =
                        unmovedTabs.subList(0, finalPos) + movedTabs + unmovedTabs.subList(finalPos, unmovedTabs.size)

                    state.copy(tabs = updatedTabList)
                }
            }

            is TabListAction.SelectTabAction -> {
                state.copy(selectedTabId = action.tabId)
            }

            is TabListAction.RemoveTabAction -> {
                val tabToRemove = state.findTab(action.tabId)

                if (tabToRemove == null) {
                    state
                } else {
                    val updatedTabList =
                        (state.tabs - tabToRemove).map {
                            if (it.parentId == tabToRemove.id) it.copy(parentId = tabToRemove.parentId) else it
                        }
                    val removedTabWasSelected = tabToRemove.id == state.selectedTabId

                    val parentTab = tabToRemove.parentId?.let { state.findTab(it) }
                    val canSelectParent =
                        parentTab != null &&
                            parentTab.content.private == tabToRemove.content.private &&
                            parentTab.contextId == tabToRemove.contextId

                    val updatedSelection =
                        when {
                            removedTabWasSelected && action.selectParentIfExists && canSelectParent -> {
                                tabToRemove.parentId
                            }
                            removedTabWasSelected -> {
                                val previousIndex = state.tabs.indexOf(tabToRemove)
                                findNewSelectedTabId(
                                    tabs = updatedTabList,
                                    isPrivate = tabToRemove.content.private,
                                    contextId = tabToRemove.contextId,
                                    previousIndex = previousIndex,
                                    excludedTabIds = action.excludedFallbackTabIds,
                                )
                            }
                            else -> {
                                state.selectedTabId
                            }
                        }

                    state.copy(
                        tabs = updatedTabList,
                        selectedTabId = updatedSelection,
                    )
                }
            }

            is TabListAction.RemoveTabsAction -> {
                val tabsToRemove = action.tabIds.mapNotNull { state.findTab(it) }

                if (tabsToRemove.isNullOrEmpty()) {
                    state
                } else {
                    val updatedTabList =
                        (state.tabs - tabsToRemove).map { tabState ->
                            tabsToRemove
                                .firstOrNull { removedTab -> tabState.parentId == removedTab.id }
                                ?.let { tabState.copy(parentId = findNewParentId(it, tabsToRemove)) } ?: tabState
                        }

                    val updatedSelection =
                        if (action.tabIds.contains(state.selectedTabId)) {
                            val removedSelectedTab = tabsToRemove.first { it.id == state.selectedTabId }
                            val previousIndex = state.tabs.indexOf(removedSelectedTab)
                            findNewSelectedTabId(
                                tabs = updatedTabList,
                                isPrivate = removedSelectedTab.content.private,
                                contextId = removedSelectedTab.contextId,
                                previousIndex = previousIndex,
                                excludedTabIds = action.excludedFallbackTabIds,
                            )
                        } else {
                            state.selectedTabId
                        }

                    state.copy(
                        tabs = updatedTabList,
                        selectedTabId = updatedSelection,
                    )
                }
            }

            is TabListAction.RestoreAction -> {
                val restoredTabs = action.tabs.toTabSessionStates()
                restoredTabs.forEach { requireUniqueTab(state, it) }

                val combinedTabList: List<TabSessionState> =
                    when (action.restoreLocation) {
                        TabListAction.RestoreAction.RestoreLocation.BEGINNING -> restoredTabs + state.tabs
                        TabListAction.RestoreAction.RestoreLocation.END -> state.tabs + restoredTabs
                        TabListAction.RestoreAction.RestoreLocation.AT_INDEX ->
                            mutableListOf<TabSessionState>().apply {
                                addAll(state.tabs)
                                restoredTabs.forEachIndexed { index, restoredTab ->
                                    val tabIndex = action.tabs[index].state.index
                                    val restoreIndex =
                                        if (tabIndex > size || tabIndex < 0) {
                                            size
                                        } else {
                                            tabIndex
                                        }
                                    add(restoreIndex, restoredTab)
                                }
                            }
                    }

                state.copy(
                    tabs = combinedTabList,
                    selectedTabId =
                        if (action.selectedTabId != null && state.selectedTabId == null) {
                            action.selectedTabId
                        } else {
                            state.selectedTabId
                        },
                )
            }

            is TabListAction.RemoveAllTabsAction -> {
                state.copy(
                    tabs = emptyList(),
                    selectedTabId = null,
                )
            }

            is TabListAction.RemoveAllPrivateTabsAction -> {
                val selectionAffected = state.selectedTab?.content?.private == true
                val partition = state.tabs.partition { it.content.private }
                val normalTabs = partition.second
                state.copy(
                    tabs = normalTabs,
                    selectedTabId =
                        if (selectionAffected) {
                            null
                        } else {
                            state.selectedTabId
                        },
                )
            }

            is TabListAction.RemoveAllNormalTabsAction -> {
                val selectionAffected = state.selectedTab?.content?.private == false
                val partition = state.tabs.partition { it.content.private }
                val privateTabs = partition.first
                state.copy(
                    tabs = privateTabs,
                    selectedTabId =
                        if (selectionAffected) {
                            null
                        } else {
                            state.selectedTabId
                        },
                )
            }
        }
    }
}

private fun findNewParentId(
    tabToFindNewParent: TabSessionState,
    tabsToBeRemoved: List<TabSessionState>,
): String? {
    return if (tabsToBeRemoved.map { it.id }.contains(tabToFindNewParent.parentId)) {
        findNewParentId(
            tabsToBeRemoved.first { tabToFindNewParent.parentId == it.id },
            tabsToBeRemoved,
        )
    } else {
        tabToFindNewParent.parentId
    }
}

private fun findNewSelectedTabId(
    tabs: List<TabSessionState>,
    isPrivate: Boolean,
    contextId: String?,
    previousIndex: Int,
    excludedTabIds: Set<String> = emptySet(),
): String? {
    if (tabs.isEmpty()) {
        return null
    }

    val predicate: (TabSessionState) -> Boolean = { tab ->
        tab.content.private == isPrivate &&
            tab.contextId == contextId &&
            !excludedTabIds.contains(tab.id)
    }

    if (previousIndex <= tabs.lastIndex && predicate(tabs[previousIndex])) {
        return tabs[previousIndex].id
    }

    val nearbyTab = findNearbyTab(tabs, previousIndex, predicate)

    return when {
        nearbyTab != null -> nearbyTab.id

        else -> null
    }
}

private fun findNearbyTab(
    tabs: List<TabSessionState>,
    index: Int,
    predicate: (TabSessionState) -> Boolean,
): TabSessionState? {
    val maxSteps = max(tabs.lastIndex - index, index)
    if (maxSteps < 0) {
        return null
    }

    for (steps in 1..maxSteps) {
        listOf(index - steps, index + steps).forEach { current ->
            if (current in 0..tabs.lastIndex && predicate(tabs[current])) {
                return tabs[current]
            }
        }
    }

    return null
}

private fun requireUniqueTab(state: BrowserState, tab: TabSessionState) {
    require(state.tabs.find { it.id == tab.id } == null) {
        "Tab with same ID already exists"
    }
}
