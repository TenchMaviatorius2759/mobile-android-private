package org.mozilla.fenix.browser.tabstrip

import android.graphics.Bitmap
import mozilla.components.browser.state.selector.getNormalOrPrivateTabs
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.feature.tabdata.coordinator.data.TabsSnapshot
import org.mozilla.fenix.containers.rufoxContainerContextId
import org.mozilla.fenix.containers.rufoxOrderedByGroups
import org.mozilla.fenix.tabgroups.PrivateTabGroups

private const val MAX_TABS_WITH_CLOSE_BUTTON_VISIBLE = 7

data class TabStripState(
    val tabs: List<TabStripItem>,
    val isPrivateMode: Boolean,
    val tabCounterMenuItems: List<TabCounterMenuItem>,
) {

    val menuItems
        get() = tabCounterMenuItems.map { it.toMenuItem() }

    companion object {
        val initial =
            TabStripState(
                tabs = emptyList(),
                isPrivateMode = false,
                tabCounterMenuItems = emptyList(),
            )
    }
}

data class TabStripItem(
    val id: String,
    val title: String,
    val url: String,
    val icon: Bitmap? = null,
    val isPrivate: Boolean,
    val isSelected: Boolean,
    val isCloseButtonVisible: Boolean = true,
)

internal fun BrowserState.toTabStripState(
    isSelectDisabled: Boolean,
    isPossiblyPrivateMode: Boolean,
    addTab: () -> Unit,
    closeTab: (isPrivate: Boolean, numberOfTabs: Int) -> Unit,
    snapshot: TabsSnapshot? = null,
    privateGroups: List<PrivateTabGroups.Group> = emptyList(),
): TabStripState {
    val isPrivateMode =
        if (isSelectDisabled) {
            isPossiblyPrivateMode
        } else {
            selectedTab?.content?.private == true
        }

    val activeContainerId =
        if (isSelectDisabled || isPrivateMode) {
            null
        } else {
            selectedTab?.contextId.rufoxContainerContextId
        }

    val scopedTabs =
        if (isPrivateMode) {
            getNormalOrPrivateTabs(private = true)
        } else {
            getNormalOrPrivateTabs(private = false).filter {
                it.contextId.rufoxContainerContextId == activeContainerId
            }
        }
    val tabs =
        scopedTabs.rufoxOrderedByGroups(
            private = isPrivateMode,
            containerContextId = activeContainerId,
            snapshot = snapshot,
            privateGroups = privateGroups,
        )

    return TabStripState(
        tabs =
            tabs.map {
                it.toTabStripItem(
                    isSelectDisabled = isSelectDisabled,
                    selectedTabId = selectedTabId,
                    showCloseButtonOnUnselectedTabs = tabs.size <= MAX_TABS_WITH_CLOSE_BUTTON_VISIBLE,
                )
            },
        isPrivateMode = isPrivateMode,
        tabCounterMenuItems =
            mapToMenuItems(
                isSelectEnabled = !isSelectDisabled,
                isPrivateMode = isPrivateMode,
                addTab = addTab,
                closeTab = closeTab,
                numberOfTabs = tabs.size,
            ),
    )
}

private fun mapToMenuItems(
    isSelectEnabled: Boolean,
    isPrivateMode: Boolean,
    addTab: () -> Unit,
    closeTab: (isPrivate: Boolean, numberOfTabs: Int) -> Unit,
    numberOfTabs: Int,
): List<TabCounterMenuItem> = buildList {
    if (isSelectEnabled || isPrivateMode) {
        add(TabCounterMenuItem.IconItem.NewTab(onClick = addTab))
    }

    if (isSelectEnabled) {
        add(TabCounterMenuItem.Divider)
        add(TabCounterMenuItem.IconItem.CloseTab(onClick = { closeTab(isPrivateMode, numberOfTabs) }))
    }
}

private fun TabSessionState.toTabStripItem(
    isSelectDisabled: Boolean,
    selectedTabId: String?,
    showCloseButtonOnUnselectedTabs: Boolean,
): TabStripItem {
    val isSelected = !isSelectDisabled && id == selectedTabId
    return TabStripItem(
        id = id,
        title = content.title.ifBlank { content.url },
        url = content.url,
        icon = content.icon,
        isPrivate = content.private,
        isSelected = isSelected,
        isCloseButtonVisible = showCloseButtonOnUnselectedTabs || isSelected,
    )
}
