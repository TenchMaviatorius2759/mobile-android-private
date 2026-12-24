package org.mozilla.fenix.tabstray.ui.tabpage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.annotation.FlexibleWindowPreview
import mozilla.components.compose.base.theme.Theme
import mozilla.components.compose.draggable.ItemInteractionHandler
import org.mozilla.fenix.R
import org.mozilla.fenix.pbmlock.UnlockPrivateTabsTrayScreen
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.Mode
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.PrivateBrowsingState
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState.TabsTrayConfig
import org.mozilla.fenix.theme.FirefoxTheme

private val EmptyPageWidth = 190.dp

@Suppress("LongParameterList")
@Composable
internal fun PrivateTabsPage(
    state: PrivateBrowsingState,
    config: TabsTrayConfig,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onItemClick: (TabsTrayItem) -> Unit,
    onItemLongClick: (TabsTrayItem) -> Unit,
    itemInteractionHandler: ItemInteractionHandler,
    onUnlockPbmClick: () -> Unit,
    groups: PrivateTabGroups? = null,
    isSelected: Boolean = true,
    command: PrivateTabsCommand? = null,
    onCommandConsumed: () -> Unit = {},
    onSelectModeChanged: (Boolean) -> Unit = {},
    onCloseGroupTabs: (String) -> Unit = {},
    onCloseSelectedTabs: (List<String>) -> Unit = {},
    onAddNewTabToGroup: (String) -> Unit = {},
    onCreateStarterGroup: (String, TabGroupTheme) -> Unit = { _, _ -> },
    onMovePrivateTabs: (List<String>, List<String>, Boolean) -> Unit = { _, _, _ -> },
) {
    when {
        state.tabs.isEmpty() -> {
            var showStarterSheet by remember(isSelected) { mutableStateOf(false) }
            LaunchedEffect(isSelected, command) {
                if (isSelected && command != null) {
                    if (command is PrivateTabsCommand.NewTabGroup && config.tabGroupsEnabled) {
                        showStarterSheet = true
                    }
                    onCommandConsumed()
                }
            }
            EmptyPrivateTabsPage()
            if (isSelected && showStarterSheet) {
                EmptyPrivateStarterGroupSheet(
                    onCreateStarterGroup = onCreateStarterGroup,
                    onDismiss = { showStarterSheet = false },
                )
            }
        }

        state.isLocked -> {
            LaunchedEffect(isSelected, command) {
                if (isSelected && command != null) onCommandConsumed()
            }
            UnlockPrivateTabsTrayScreen { onUnlockPbmClick() }
        }

        config.tabGroupsEnabled && groups != null -> {
            GroupedPrivateTabsPage(
                state = state,
                config = config,
                privateGroups = groups,
                isSelected = isSelected,
                command = command,
                onCommandConsumed = onCommandConsumed,
                onSelectModeChanged = onSelectModeChanged,
                onMoveTabs = onMovePrivateTabs,
                onTabClose = onTabClose,
                onTabClick = onItemClick,
                onCloseGroupTabs = onCloseGroupTabs,
                onCloseSelectedTabs = onCloseSelectedTabs,
                onAddNewTabToGroup = onAddNewTabToGroup,
                onCreateStarterGroup = onCreateStarterGroup,
            )
        }

        else -> {
            LaunchedEffect(isSelected, command) {
                if (isSelected && command != null) onCommandConsumed()
            }
            TabLayout(
                tabs = state.tabs,
                displayTabsInGrid = config.displayTabsInGrid,
                itemInteractionHandler = itemInteractionHandler,
                selectedItemIndex = state.selectedItemIndex,
                selectionMode = Mode.Normal,
                modifier = Modifier.testTag(TabsTrayTestTag.PRIVATE_TABS_LIST),
                onTabClose = onTabClose,
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
                onEditTabGroupClick = {},
                onCloseTabGroupClick = {},
                onShareTabGroupClick = {},
                onDeleteTabGroupClick = {},
                onUngroupTabGroupClick = {},
                onTabGroupOnboardingDismiss = {},
                dragAndDropEnabled = false,
                displayTabGroupOnboarding = false,
                focusEnabled = true,
                liveReorderEnabled = true,
            )
        }
    }
}

@Composable
private fun EmptyPrivateTabsPage(modifier: Modifier = Modifier) {
    EmptyTabPage(modifier = modifier.testTag(TabsTrayTestTag.EMPTY_PRIVATE_TABS_LIST)) {
        Column(
            modifier = Modifier.width(EmptyPageWidth),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(id = R.drawable.rufox_ic_incognito_24),
                contentDescription = null,
                modifier = Modifier.size(72.dp),
            )

            Text(
                text = stringResource(id = R.string.tab_manager_empty_private_tabs_page_header),
                textAlign = TextAlign.Center,
                style = FirefoxTheme.typography.headline7,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text =
                    stringResource(
                        id = R.string.tab_manager_empty_private_tabs_page_description,
                        stringResource(id = R.string.app_name),
                    ),
                textAlign = TextAlign.Center,
                style = FirefoxTheme.typography.caption,
            )
        }
    }
}

@FlexibleWindowPreview
@Composable
private fun EmptyPrivateTabsPagePreview() {
    FirefoxTheme(theme = Theme.Private) {
        Surface {
            EmptyPrivateTabsPage()
        }
    }
}
