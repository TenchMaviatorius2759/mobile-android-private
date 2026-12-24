package org.mozilla.fenix.tabstray.ui.tabstray

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import mozilla.components.browser.storage.sync.Tab as SyncTab
import mozilla.components.browser.storage.sync.TabEntry
import mozilla.components.compose.base.annotation.FlexibleWindowPreview
import mozilla.components.compose.base.snackbar.Snackbar
import mozilla.components.compose.base.snackbar.SnackbarVisuals
import mozilla.components.compose.base.snackbar.displaySnackbar
import mozilla.components.compose.draggable.ItemInteractionHandler
import mozilla.components.compose.draggable.NoOpItemInteractionHandler
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.data.createTab
import org.mozilla.fenix.tabstray.redux.action.TabGroupAction
import org.mozilla.fenix.tabstray.redux.action.TabsTrayAction
import org.mozilla.fenix.tabstray.redux.state.Page
import org.mozilla.fenix.tabstray.redux.state.TabsTrayState
import org.mozilla.fenix.tabstray.redux.store.TabsTrayStore
import org.mozilla.fenix.tabstray.syncedtabs.SyncedTabsListItem
import org.mozilla.fenix.tabstray.ui.banner.TabsTrayBanner
import org.mozilla.fenix.tabstray.ui.fab.TabManagerFloatingToolbar
import org.mozilla.fenix.tabstray.ui.syncedtabs.OnTabClick as OnSyncedTabClick
import org.mozilla.fenix.tabstray.ui.syncedtabs.OnTabCloseClick as OnSyncedTabClose
import org.mozilla.fenix.tabstray.ui.tabpage.ContainerTabsPage
import org.mozilla.fenix.tabstray.ui.tabpage.NormalTabsPage
import org.mozilla.fenix.tabstray.ui.tabpage.PrivateTabsCommand
import org.mozilla.fenix.tabstray.ui.tabpage.PrivateTabsPage
import org.mozilla.fenix.tabstray.ui.tabpage.SyncedTabsPage
import org.mozilla.fenix.tabstray.ui.tabpage.TabGroupsPage
import org.mozilla.fenix.tabstray.ui.theme.LocalTabTrayModeMotion
import org.mozilla.fenix.tabstray.ui.theme.TAB_TRAY_MODE_MOTION_MS
import org.mozilla.fenix.tabstray.ui.theme.TabManagerThemeProvider
import org.mozilla.fenix.tabstray.ui.theme.rememberTabTrayModeMotion
import org.mozilla.fenix.theme.FirefoxTheme

@Suppress("LongMethod", "LongParameterList")
@Composable
internal fun TabsTray(
    state: TabsTrayState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onAction: (TabsTrayAction) -> Unit,
    onTabPageClick: (Page) -> Unit,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onItemClick: (TabsTrayItem) -> Unit,
    onItemLongClick: (TabsTrayItem) -> Unit,
    onInactiveTabsHeaderClick: (Boolean) -> Unit,
    onDeleteAllInactiveTabsClick: () -> Unit,
    onInactiveTabsAutoCloseDialogShown: () -> Unit,
    onInactiveTabAutoCloseDialogCloseButtonClick: () -> Unit,
    onEnableInactiveTabAutoCloseClick: () -> Unit,
    onInactiveTabClick: (TabsTrayItem.Tab) -> Unit,
    onInactiveTabClose: (TabsTrayItem.Tab) -> Unit,
    onSyncedTabClick: OnSyncedTabClick,
    onSyncedTabClose: OnSyncedTabClose,
    onSignInClick: () -> Unit,
    onSaveToCollectionClick: () -> Unit,
    onShareSelectedTabsClick: () -> Unit,
    onTabSettingsClick: () -> Unit,
    onRecentlyClosedClick: () -> Unit,
    onAccountSettingsClick: () -> Unit,
    onDeleteAllTabsClick: () -> Unit,
    onBookmarkSelectedTabsClick: () -> Unit,
    onDeleteSelectedTabsClick: () -> Unit,
    onForceSelectedTabsAsInactiveClick: () -> Unit,
    onTabAutoCloseBannerViewOptionsClick: () -> Unit,
    onTabsTrayPbmLockedClick: () -> Unit,
    onTabsTrayPbmLockedDismiss: () -> Unit,
    onTabAutoCloseBannerDismiss: () -> Unit,
    onTabAutoCloseBannerShown: () -> Unit,
    itemInteractionHandler: ItemInteractionHandler,
    onInactiveTabsCFRShown: () -> Unit,
    onInactiveTabsCFRClick: () -> Unit,
    onInactiveTabsCFRDismiss: () -> Unit,
    onTabGroupOnboardingDismiss: () -> Unit,
    onTabGroupOnboardingShown: () -> Unit,
    onOpenNewNormalTabClicked: () -> Unit,
    onOpenNewPrivateTabClicked: () -> Unit,
    onSyncedTabsFabClicked: () -> Unit,
    onUnlockPbmClick: () -> Unit,
    onShareTabGroupClick: (TabsTrayItem.TabGroup) -> Unit,
    trackersBlockedCount: Int? = null,
    onPrivacyReportTapped: (() -> Unit)? = null,
    onManageContainers: () -> Unit = {},
    privateTabGroups: PrivateTabGroups? = null,
    onClosePrivateGroupTabs: (String) -> Unit = {},
    onCloseSelectedPrivateTabs: (List<String>) -> Unit = {},
    onAddNewPrivateTabToGroup: (String) -> Unit = {},
    onCreatePrivateStarterGroup: (String, TabGroupTheme) -> Unit = { _, _ -> },
    onMovePrivateTabs: (List<String>, List<String>, Boolean) -> Unit = { _, _, _ -> },
) {
    val shouldShowTabGroupsPage = state.config.tabGroupsEnabled
    val motion = LocalTabTrayModeMotion.current ?: rememberTabTrayModeMotion(state)
    val pagerState = motion.pagerState
    var isPrivateSelectMode by remember { mutableStateOf(false) }
    var privateCommand by remember { mutableStateOf<PrivateTabsCommand?>(null) }

    LaunchedEffect(state.selectedPage) {
        if (state.selectedPage != Page.PrivateTabs) {
            isPrivateSelectMode = false
            privateCommand = null
        }
    }

    LaunchedEffect(state.selectedPage, shouldShowTabGroupsPage, motion.enabled) {
        val target = Page.pageToPosition(
            page = state.selectedPage,
            shouldShowTabGroupsPage = shouldShowTabGroupsPage,
        )
        if (motion.enabled) {
            pagerState.animateScrollToPage(
                page = target,
                animationSpec = tween(TAB_TRAY_MODE_MOTION_MS, easing = FastOutSlowInEasing),
            )
        } else {
            pagerState.scrollToPage(target)
        }
    }

    val currentSelectedPage by rememberUpdatedState(state.selectedPage)
    val currentOnTabPageClick by rememberUpdatedState(onTabPageClick)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .collect { position ->
                val page = Page.positionToPage(position, shouldShowTabGroupsPage)
                if (page != currentSelectedPage) {
                    currentOnTabPageClick(page)
                }
            }
    }

    var toolbarTop by remember { mutableFloatStateOf(Float.NaN) }
    var contentBottom by remember { mutableFloatStateOf(Float.NaN) }
    val density = LocalDensity.current
    val blurHeight =
        if (toolbarTop.isNaN() || contentBottom.isNaN() || contentBottom <= toolbarTop) {
            0.dp
        } else {
            with(density) { (contentBottom - toolbarTop).toDp() }
        }

    Scaffold(
        modifier = modifier.testTag(TabsTrayTestTag.TABS_TRAY),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                snackbar = { snackbarData ->
                    Snackbar(snackbarData = snackbarData)
                },
            )
        },
        topBar = {
            if (!isPrivateSelectMode) {
                TabsTrayBanner(
                    state = state,
                    onAction = onAction,
                    onTabPageIndicatorClicked = onTabPageClick,
                    onSaveToCollectionClick = onSaveToCollectionClick,
                    onShareSelectedTabsClick = onShareSelectedTabsClick,
                    onDeleteSelectedTabsClick = onDeleteSelectedTabsClick,
                    onBookmarkSelectedTabsClick = onBookmarkSelectedTabsClick,
                    onForceSelectedTabsAsInactiveClick = onForceSelectedTabsAsInactiveClick,
                    onTabAutoCloseBannerViewOptionsClick = onTabAutoCloseBannerViewOptionsClick,
                    onTabsTrayPbmLockedClick = onTabsTrayPbmLockedClick,
                    onTabsTrayPbmLockedDismiss = onTabsTrayPbmLockedDismiss,
                    onTabAutoCloseBannerDismiss = onTabAutoCloseBannerDismiss,
                    onTabAutoCloseBannerShown = onTabAutoCloseBannerShown,
                )
            }
        },
        floatingActionButton = {
            TabManagerFloatingToolbar(
                state = state,
                isPrivateSelectMode = isPrivateSelectMode,
                modifier =
                    Modifier.onGloballyPositioned { coordinates ->
                        toolbarTop =
                            if (coordinates.size.height == 0) Float.NaN else coordinates.positionInWindow().y
                    },
                onAction = onAction,
                onPrivateEnterSelectMode = { privateCommand = PrivateTabsCommand.EnterSelectMode },
                onPrivateSelectAll = { privateCommand = PrivateTabsCommand.SelectAll },
                onPrivateNewTabGroup = { privateCommand = PrivateTabsCommand.NewTabGroup },
                onOpenNewNormalTabClicked = onOpenNewNormalTabClicked,
                onOpenNewPrivateTabClicked = onOpenNewPrivateTabClicked,
                onSyncedTabsFabClicked = onSyncedTabsFabClicked,
                onTabSettingsClick = onTabSettingsClick,
                onRecentlyClosedClick = onRecentlyClosedClick,
                onAccountSettingsClick = onAccountSettingsClick,
                onDeleteAllTabsClick = onDeleteAllTabsClick,
                onTabPageClick = onTabPageClick,
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
    ) { paddingValues ->
        AnimatedVisibility(
            visible = state.hasTabDataLoaded,
            enter = fadeIn(animationSpec = tween()),
            exit = fadeOut(animationSpec = tween()),
        ) {
            RufoxProgressiveBlurBox(
                blurHeight = blurHeight,
                modifier =
                    Modifier.padding(paddingValues).fillMaxSize().onGloballyPositioned { coordinates ->
                        contentBottom = coordinates.positionInWindow().y + coordinates.size.height
                    },
            ) {
                HorizontalPager(
                    modifier = Modifier.fillMaxSize(),
                    state = pagerState,
                    userScrollEnabled = state.mode is TabsTrayState.Mode.Normal && !isPrivateSelectMode,
                ) { position ->
                    when (Page.positionToPage(position, shouldShowTabGroupsPage)) {
                        Page.NormalTabs -> {
                            NormalTabsPage(
                                normalTabsState = state.normalTabsState,
                                inactiveTabsState = state.inactiveTabs,
                                selectionMode = state.mode,
                                tabsTrayConfig = state.config,
                                displayTabGroupOnboarding = state.shouldShowTabGroupOnboarding,
                                enteringGroupId = state.tabGroupState.enteringGroupId,
                                onTabClose = onTabClose,
                                shouldShowInactiveTabsAutoCloseDialog = state.inactiveTabs.showAutoCloseDialog,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                                onInactiveTabsHeaderClick = onInactiveTabsHeaderClick,
                                onDeleteAllInactiveTabsClick = onDeleteAllInactiveTabsClick,
                                onInactiveTabsAutoCloseDialogShown = onInactiveTabsAutoCloseDialogShown,
                                onInactiveTabAutoCloseDialogCloseButtonClick = onInactiveTabAutoCloseDialogCloseButtonClick,
                                onEnableInactiveTabAutoCloseClick = onEnableInactiveTabAutoCloseClick,
                                onInactiveTabClick = onInactiveTabClick,
                                onInactiveTabClose = onInactiveTabClose,
                                itemInteractionHandler = itemInteractionHandler,
                                shouldShowInactiveTabsCFR = state.inactiveTabs.showCFR,
                                onInactiveTabsCFRShown = onInactiveTabsCFRShown,
                                onInactiveTabsCFRClick = onInactiveTabsCFRClick,
                                onInactiveTabsCFRDismiss = onInactiveTabsCFRDismiss,
                                onEditTabGroupClick = { group ->
                                    onAction(TabGroupAction.EditTabGroupClicked(group = group))
                                },
                                onCloseTabGroupClick = { group ->
                                    onAction(TabGroupAction.CloseTabGroupClicked(group = group))
                                },
                                onShareTabGroupClick = onShareTabGroupClick,
                                onDeleteTabGroupClick = { group ->
                                    onAction(TabGroupAction.DeleteClicked(group))
                                },
                                onUngroupTabGroupClick = { group ->
                                    onAction(TabGroupAction.UngroupRequested(group = group))
                                },
                                onTabGroupOnboardingDismiss = onTabGroupOnboardingDismiss,
                                onTabGroupOnboardingShown = onTabGroupOnboardingShown,
                                trackersBlockedCount = trackersBlockedCount,
                                focusEnabled = state.normalTabsState.itemFocusIndicatorEnabled,
                                onPrivacyReportTapped = onPrivacyReportTapped,
                                onEnteringGroupAnimationPlayed = {
                                    onAction(TabGroupAction.NewGroupAnimationFinished)
                                },
                                dragProcessingState = state.tabGroupState.dragProcessingState,
                            )
                        }

                        Page.Containers -> {
                            ContainerTabsPage(
                                tabsByContainer = state.containerTabs,
                                displayTabsInGrid = state.config.displayTabsInGrid,
                                onItemClick = onItemClick,
                                onTabClose = onTabClose,
                                onManageContainers = onManageContainers,
                            )
                        }

                        Page.PrivateTabs -> {
                            PrivateTabsPage(
                                state = state.privateBrowsing,
                                config = state.config,
                                onTabClose = onTabClose,
                                onItemClick = onItemClick,
                                onItemLongClick = onItemLongClick,
                                itemInteractionHandler = itemInteractionHandler,
                                onUnlockPbmClick = onUnlockPbmClick,
                                groups = privateTabGroups,
                                isSelected = state.selectedPage == Page.PrivateTabs,
                                command = privateCommand,
                                onCommandConsumed = { privateCommand = null },
                                onSelectModeChanged = { isPrivateSelectMode = it },
                                onCloseGroupTabs = onClosePrivateGroupTabs,
                                onCloseSelectedTabs = onCloseSelectedPrivateTabs,
                                onAddNewTabToGroup = onAddNewPrivateTabToGroup,
                                onCreateStarterGroup = onCreatePrivateStarterGroup,
                                onMovePrivateTabs = onMovePrivateTabs,
                            )
                        }

                        Page.SyncedTabs -> {
                            SyncedTabsPage(
                                state = state.sync,
                                onTabClick = onSyncedTabClick,
                                onTabClose = onSyncedTabClose,
                                onSignInClick = onSignInClick,
                                onSectionExpansionToggled = { i ->
                                    onAction(TabsTrayAction.SyncedTabsHeaderToggled(i))
                                },
                            )
                        }

                        Page.TabGroups -> {
                            TabGroupsPage(
                                state = state.tabGroupState,
                                onTabGroupClick = { group ->
                                    onAction(TabGroupAction.OpenTabGroupClicked(group))
                                },
                                onEditTabGroupClick = { group ->
                                    onAction(TabGroupAction.EditTabGroupClicked(group = group))
                                },
                                onShareTabGroupClick = onShareTabGroupClick,
                                onDeleteTabGroupClick = { group ->
                                    onAction(TabGroupAction.DeleteClicked(group))
                                },
                                onCollectionsMigrationCardDismiss = {
                                    onAction(TabGroupAction.CollectionsMigrationCardDismissed)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@FlexibleWindowPreview
@Composable
@Suppress("LongMethod")
private fun TabsTrayPreview(
    @PreviewParameter(TabsTrayStateParameterProvider::class) tabTrayState: TabsTrayPreviewModel
) {
    var showInactiveTabsAutoCloseDialogState by remember {
        mutableStateOf(tabTrayState.showInactiveTabsAutoCloseDialog)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val store = remember {
        TabsTrayStore(
            initialState =
                TabsTrayState(
                    selectedPage = tabTrayState.selectedPage,
                    mode = tabTrayState.mode,
                    selectedTabId = tabTrayState.selectedTabId,
                    normalTabsState = TabsTrayState.NormalTabsState(items = tabTrayState.normalTabs),
                    inactiveTabs =
                        TabsTrayState.InactiveTabsState(
                            tabs = tabTrayState.inactiveTabs,
                            isExpanded = tabTrayState.inactiveTabsExpanded,
                            showAutoCloseDialog = true,
                        ),
                    privateBrowsing =
                        TabsTrayState.PrivateBrowsingState(
                            tabs = tabTrayState.privateTabs,
                            isLocked = tabTrayState.isPbmLocked,
                            showLockBanner = true,
                        ),
                    sync =
                        TabsTrayState.SyncState(
                            isSignedIn = tabTrayState.isSignedIn,
                            isSyncing = true,
                            syncedTabs = tabTrayState.syncedTabs,
                            expandedSyncedTabs = tabTrayState.expandedSyncedTabs,
                        ),
                    config =
                        TabsTrayState.TabsTrayConfig(
                            displayTabsInGrid = tabTrayState.displayTabsInGrid,
                            showTabAutoCloseBanner = tabTrayState.showTabAutoCloseBanner,
                        ),
                    hasTabDataLoaded = true,
                )
        )
    }
    val state by store.stateFlow.collectAsState(initial = store.state)

    FirefoxTheme(theme = TabManagerThemeProvider(selectedPage = state.selectedPage).provideTheme()) {
        TabsTray(
            state = state,
            snackbarHostState = snackbarHostState,
            onAction = store::dispatch,
            onTabPageClick = { page ->
                store.dispatch(TabsTrayAction.PageSelected(page))
            },
            itemInteractionHandler = NoOpItemInteractionHandler,
            onTabClose = { _ ->
                scope.launch {
                    snackbarHostState.displaySnackbar(visuals = SnackbarVisuals(message = "Tab closed"))
                }
            },
            onItemClick = { item ->
                val isSelected = store.state.mode.contains(item)
                when (item) {
                    is TabsTrayItem.Tab ->
                        if (isSelected) {
                            store.dispatch(TabsTrayAction.RemoveSelectTab(item))
                        } else if (store.state.mode is TabsTrayState.Mode.Select) {
                            store.dispatch(TabsTrayAction.AddSelectTab(item))
                        } else {
                            store.dispatch(TabsTrayAction.UpdateSelectedTabId(tabId = item.id))
                        }

                    is TabsTrayItem.TabGroup -> {
                        store.dispatch(TabGroupAction.TabGroupClicked(group = item))
                    }
                }
            },
            onItemLongClick = {},
            onInactiveTabsHeaderClick = { expanded ->
                store.dispatch(TabsTrayAction.UpdateInactiveExpanded(expanded))
            },
            onDeleteAllInactiveTabsClick = {
                scope.launch {
                    snackbarHostState.displaySnackbar(visuals = SnackbarVisuals(message = "Tabs closed"))
                }
            },
            onInactiveTabsAutoCloseDialogShown = {},
            onInactiveTabAutoCloseDialogCloseButtonClick = {
                showInactiveTabsAutoCloseDialogState = !showInactiveTabsAutoCloseDialogState
            },
            onEnableInactiveTabAutoCloseClick = {
                showInactiveTabsAutoCloseDialogState = !showInactiveTabsAutoCloseDialogState
            },
            onInactiveTabClick = {},
            onInactiveTabClose = { _ ->
                scope.launch {
                    snackbarHostState.displaySnackbar(visuals = SnackbarVisuals(message = "Tab closed"))
                }
            },
            onSyncedTabClick = {},
            onSyncedTabClose = { _, _ ->
                scope.launch {
                    snackbarHostState.displaySnackbar(visuals = SnackbarVisuals(message = "Tab closed"))
                }
            },
            onSignInClick = {},
            onSaveToCollectionClick = {},
            onShareSelectedTabsClick = {},
            onTabSettingsClick = {},
            onRecentlyClosedClick = {},
            onAccountSettingsClick = {},
            onDeleteAllTabsClick = {},
            onDeleteSelectedTabsClick = {},
            onBookmarkSelectedTabsClick = {},
            onForceSelectedTabsAsInactiveClick = {},
            onTabAutoCloseBannerViewOptionsClick = {},
            onTabsTrayPbmLockedClick = {},
            onTabsTrayPbmLockedDismiss = {},
            onTabAutoCloseBannerDismiss = {},
            onTabAutoCloseBannerShown = {},
            onInactiveTabsCFRShown = {},
            onInactiveTabsCFRClick = {},
            onInactiveTabsCFRDismiss = {},
            onTabGroupOnboardingDismiss = {},
            onTabGroupOnboardingShown = {},
            onOpenNewNormalTabClicked = {},
            onOpenNewPrivateTabClicked = {},
            onSyncedTabsFabClicked = {
                val newSyncedTabList = store.state.sync.syncedTabs + generateFakeSyncedTabsList()
                store.dispatch(TabsTrayAction.UpdateSyncedTabs(newSyncedTabList))
            },
            onUnlockPbmClick = {},
            onShareTabGroupClick = {},
        )
    }
}

private class TabsTrayStateParameterProvider : PreviewParameterProvider<TabsTrayPreviewModel> {
    val tabs = generateFakeTabsList()
    override val values =
        sequenceOf(
            TabsTrayPreviewModel(
                displayTabsInGrid = false,
                selectedTabId = tabs[0].id,
                normalTabs = tabs,
                privateTabs =
                    generateFakeTabsList(
                        tabCount = 7,
                        isPrivate = true,
                    ),
                syncedTabs = generateFakeSyncedTabsList(),
            ),
            TabsTrayPreviewModel(
                selectedTabId = tabs[0].id,
                mode = TabsTrayState.Mode.Select(tabs.take(4).toSet()),
                normalTabs = tabs,
            ),
            TabsTrayPreviewModel(
                normalTabs = generateFakeTabsList(tabCount = 3),
                inactiveTabs = generateFakeTabsList(),
                inactiveTabsExpanded = true,
                showInactiveTabsAutoCloseDialog = true,
            ),
            TabsTrayPreviewModel(
                selectedPage = Page.PrivateTabs,
                privateTabs = generateFakeTabsList(isPrivate = true),
            ),
            TabsTrayPreviewModel(
                selectedPage = Page.SyncedTabs,
                syncedTabs = generateFakeSyncedTabsList(deviceCount = 3),
            ),
            TabsTrayPreviewModel(
                normalTabs = generateFakeTabsList(),
                showTabAutoCloseBanner = true,
            ),
            TabsTrayPreviewModel(
                privateTabs = generateFakeTabsList(isPrivate = true),
                selectedPage = Page.PrivateTabs,
                isPbmLocked = true,
            ),
        )
}

private data class TabsTrayPreviewModel(
    val displayTabsInGrid: Boolean = true,
    val selectedPage: Page = Page.NormalTabs,
    val selectedTabId: String? = null,
    val mode: TabsTrayState.Mode = TabsTrayState.Mode.Normal,
    val normalTabs: List<TabsTrayItem> = emptyList(),
    val inactiveTabs: List<TabsTrayItem.Tab> = emptyList(),
    val privateTabs: List<TabsTrayItem> = emptyList(),
    val syncedTabs: List<SyncedTabsListItem> = emptyList(),
    val inactiveTabsExpanded: Boolean = false,
    val showInactiveTabsAutoCloseDialog: Boolean = false,
    val shouldShowAddToTabGroupButton: Boolean = false,
    val showTabAutoCloseBanner: Boolean = false,
    val isPbmLocked: Boolean = false,
    val isSignedIn: Boolean = true,
    val expandedSyncedTabs: List<Boolean> = emptyList(),
)

private fun generateFakeTabsList(
    tabCount: Int = 10,
    isPrivate: Boolean = false,
): List<TabsTrayItem.Tab> =
    List(tabCount) { index ->
        createTab(
            id = "tabId$index-$isPrivate",
            url = "www.mozilla.com",
            private = isPrivate,
        )
    }

private fun generateFakeSyncedTabsList(deviceCount: Int = 1): List<SyncedTabsListItem> =
    List(deviceCount) { index ->
        SyncedTabsListItem.DeviceSection(
            displayName = "Device $index",
            tabs =
                listOf(
                    generateFakeSyncedTab("Mozilla", "www.mozilla.org"),
                    generateFakeSyncedTab("Google", "www.google.com"),
                    generateFakeSyncedTab("", "www.google.com"),
                ),
        )
    }

private fun generateFakeSyncedTab(
    tabName: String,
    tabUrl: String,
    action: SyncedTabsListItem.Tab.Action = SyncedTabsListItem.Tab.Action.None,
): SyncedTabsListItem.Tab =
    SyncedTabsListItem.Tab(
        tabName.ifEmpty { tabUrl },
        tabUrl,
        action,
        SyncTab(
            history = listOf(TabEntry(tabName, tabUrl, null)),
            active = 0,
            lastUsed = 0L,
            inactive = false,
        ),
    )
