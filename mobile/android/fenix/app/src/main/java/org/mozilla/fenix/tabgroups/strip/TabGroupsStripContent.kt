/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups.strip

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.button.IconButton
import mozilla.components.compose.base.theme.ThemedValue
import mozilla.components.compose.base.theme.ThemedValueProvider
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.tabgroups.TabGroupsTestTag
import org.mozilla.fenix.tabgroups.strip.redux.TabGroupsStripAction
import org.mozilla.fenix.tabgroups.strip.redux.TabGroupsStripState
import org.mozilla.fenix.tabgroups.strip.redux.TabGroupsStripStore
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * A horizontal strip of the active group's tabs, each shown as a favicon circle, followed by an add tab button and an
 * button that closes the current tab.
 *
 * @param state The [TabGroupsStripState] to render.
 * @param onTabClick Invoked with a tab's ID when its favicon is tapped.
 * @param onAddTabClick Invoked when the add tab button is tapped.
 * @param onCloseTabClick Invoked with the active tab's ID when the cross on it is tapped.
 * @param showAsOpen Whether a tab is drawn as the open one, with its close cross.
 * @param modifier The [Modifier] to be applied to the strip.
 */
@Composable
internal fun TabGroupsStripContent(
    state: TabGroupsStripState.TabGroupStripVisible,
    onTabClick: (String) -> Unit,
    onAddTabClick: () -> Unit,
    onCloseTabClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    showAsOpen: (TabGroupsStripState.Tab) -> Boolean = { it.isFocused },
) {
    val edgePadding = FirefoxTheme.layout.space.static100
    val itemSpacing = FirefoxTheme.layout.space.static100
    val itemSize = FirefoxTheme.layout.size.static600
    // Rufox: the cross sits on the active tab itself, so no button is pinned at the end.
    val expandButtonWidth = 0.dp

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().testTag(TabGroupsTestTag.TAB_GROUPS_STRIP),
        contentAlignment = Alignment.CenterStart,
    ) {
        val tabsOverflowing =
            remember(state.tabs.size, maxWidth) {
                areTabsOverflowing(
                    tabCount = state.tabs.size,
                    availableWidth = maxWidth,
                    itemSize = itemSize,
                    itemSpacing = itemSpacing,
                    edgePadding = edgePadding,
                    expandButtonWidth = expandButtonWidth,
                    extraWidth = if (state.tabs.any(showAsOpen)) FOCUSED_TAB_EXTRA_WIDTH else 0.dp,
                )
            }

        // The tabs live in their own LazyRow so screen readers announce them as a list.
        // The add and expand buttons are kept outside it so they read as "out of list".
        val tabItems: LazyListScope.() -> Unit = {
            items(items = state.tabs, key = { it.id }) { tab ->
                if (showAsOpen(tab)) {
                    FocusedTabPill(
                        tab = tab,
                        onClick = { onTabClick(tab.id) },
                        onClose = { onCloseTabClick(tab.id) },
                    )
                } else {
                    TabFaviconCircle(tab = tab, onClick = { onTabClick(tab.id) })
                }
            }
        }

        if (tabsOverflowing) {
            OverflowingTabsStrip(
                tabItems = tabItems,
                onAddTabClick = onAddTabClick,
                itemSpacing = itemSpacing,
                itemSize = itemSize,
                edgePadding = edgePadding,
                expandButtonWidth = expandButtonWidth,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = expandButtonWidth + edgePadding),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    modifier = Modifier.weight(weight = 1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                    contentPadding = PaddingValues(start = edgePadding),
                    verticalAlignment = Alignment.CenterVertically,
                    content = tabItems,
                )
                AddTabButton(onClick = onAddTabClick)
            }
        }
    }
}

/**
 * Whether there are too many tabs in the group to fit before the pinned expand button, and the tabs should scroll
 * behind it.
 *
 * @param tabCount The number of tabs in the strip.
 * @param availableWidth The total width available to the strip.
 * @param itemSize The width of a single tab favicon and of the add tab button.
 * @param itemSpacing The spacing between tabs.
 * @param edgePadding The padding at each end of the strip.
 * @param expandButtonWidth The width of the pinned expand button.
 */
@VisibleForTesting
internal fun areTabsOverflowing(
    tabCount: Int,
    availableWidth: Dp,
    itemSize: Dp,
    itemSpacing: Dp,
    edgePadding: Dp,
    expandButtonWidth: Dp,
    extraWidth: Dp = 0.dp,
): Boolean {
    if (tabCount == 0) return false

    val addButtonWidth = itemSize
    val tabsWidth = itemSize * tabCount + itemSpacing * (tabCount - 1) + extraWidth
    val requiredWidth = edgePadding + tabsWidth + itemSpacing + addButtonWidth
    val widthForContent = availableWidth - expandButtonWidth - edgePadding

    return requiredWidth > widthForContent
}

@Composable
private fun BoxScope.OverflowingTabsStrip(
    tabItems: LazyListScope.() -> Unit,
    onAddTabClick: () -> Unit,
    itemSpacing: Dp,
    itemSize: Dp,
    edgePadding: Dp,
    expandButtonWidth: Dp,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        contentPadding =
            PaddingValues(
                start = edgePadding,
                end = gradientWidth + itemSize + expandButtonWidth + edgePadding,
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = tabItems,
    )

    OverflowTrailingButtons(
        onAddTabClick = onAddTabClick,
        endPadding = edgePadding,
        modifier = Modifier.align(Alignment.CenterEnd),
    )
}

@Composable
private fun OverflowTrailingButtons(
    onAddTabClick: () -> Unit,
    endPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        GradientScrim()
        Row(
            modifier = Modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surface).padding(end = endPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AddTabButton(onClick = onAddTabClick)
        }
    }
}

/** The width of the gradient scrim that fades the tabs out behind the pinned trailing buttons. */
private val gradientWidth: Dp
    @Composable get() = FirefoxTheme.layout.space.static200

@Composable
private fun GradientScrim() {
    Box(
        modifier =
            Modifier.fillMaxHeight()
                .width(gradientWidth)
                .background(
                    Brush.horizontalGradient(colors = listOf(Color.Transparent, MaterialTheme.colorScheme.surface))
                )
    )
}

/** How much wider the active tab is than the others: it carries its own close cross. */
private val FOCUSED_TAB_EXTRA_WIDTH = 32.dp
private val FOCUSED_TAB_ICON_WIDTH = 44.dp
private val FOCUSED_TAB_CLOSE_WIDTH = 36.dp

/**
 * Rufox: the active tab is a pill with its favicon and a cross, as in Chrome, instead of a separate
 * close button at the end of the strip. Both halves keep a full-height touch area.
 */
@Composable
private fun FocusedTabPill(
    tab: TabGroupsStripState.Tab,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val pillShape = RoundedCornerShape(percent = 50)
    Box(
        modifier =
            Modifier.height(FirefoxTheme.layout.size.static600)
                .width(FOCUSED_TAB_ICON_WIDTH + FOCUSED_TAB_CLOSE_WIDTH)
                .testTag(TabGroupsTestTag.TAB_GROUPS_STRIP_TAB),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(FirefoxTheme.layout.size.static400)
                    .clip(pillShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(FirefoxTheme.layout.border.heavy, MaterialTheme.colorScheme.primary, pillShape),
        )
        Row(modifier = Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier =
                    Modifier.fillMaxHeight()
                        .width(FOCUSED_TAB_ICON_WIDTH)
                        .clip(RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50))
                        .clickable(onClick = onClick, onClickLabel = tab.title, role = Role.Button)
                        .padding(start = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Favicon(url = tab.url, size = FirefoxTheme.layout.size.static300, shape = CircleShape)
            }
            Box(
                modifier =
                    Modifier.fillMaxHeight()
                        .width(FOCUSED_TAB_CLOSE_WIDTH)
                        .clip(RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50))
                        .clickable(
                            onClick = onClose,
                            onClickLabel = stringResource(R.string.rufox_tab_groups_strip_close_tab),
                            role = Role.Button,
                        )
                        .padding(end = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_cross_20),
                    contentDescription = stringResource(R.string.rufox_tab_groups_strip_close_tab),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TabFaviconCircle(
    tab: TabGroupsStripState.Tab,
    onClick: () -> Unit,
) {
    val focusedBorder =
        if (tab.isFocused) {
            Modifier.border(FirefoxTheme.layout.border.heavy, MaterialTheme.colorScheme.primary, CircleShape)
        } else {
            Modifier
        }

    Box(
        modifier =
            Modifier.size(FirefoxTheme.layout.size.static600)
                .clip(CircleShape)
                .clickable(onClick = onClick, onClickLabel = tab.title, role = Role.Button)
                .testTag(TabGroupsTestTag.TAB_GROUPS_STRIP_TAB),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.size(FirefoxTheme.layout.size.static400)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .then(focusedBorder),
            contentAlignment = Alignment.Center,
        ) {
            Favicon(url = tab.url, size = FirefoxTheme.layout.size.static300, shape = CircleShape)
        }
    }
}

@Composable
private fun AddTabButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        contentDescription = stringResource(R.string.add_tab),
        modifier = Modifier.testTag(TabGroupsTestTag.TAB_GROUPS_STRIP_ADD_BUTTON),
    ) {
        Box(
            modifier =
                Modifier.size(FirefoxTheme.layout.size.static400)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painter = painterResource(iconsR.drawable.mozac_ic_plus_24), contentDescription = null)
        }
    }
}

@Composable
@Preview
private fun TabGroupsStripContentPreview(
    @PreviewParameter(TabGroupsStripStatePreviewParameterProvider::class)
    themedState: ThemedValue<TabGroupsStripState.TabGroupStripVisible>
) {
    val store = remember { TabGroupsStripStore(initialState = themedState.value) }
    val state by store.stateFlow.collectAsState()

    FirefoxTheme(theme = themedState.theme) {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
            TabGroupsStripContent(
                state = state as TabGroupsStripState.TabGroupStripVisible,
                onTabClick = { store.dispatch(TabGroupsStripAction.TabClicked(it)) },
                onAddTabClick = { store.dispatch(TabGroupsStripAction.AddTabClicked) },
                onCloseTabClick = { store.dispatch(TabGroupsStripAction.CloseTabClicked(it)) },
                modifier = Modifier.height(FirefoxTheme.layout.size.static600),
            )
        }
    }
}

private class TabGroupsStripStatePreviewParameterProvider :
    ThemedValueProvider<TabGroupsStripState.TabGroupStripVisible>(
        baseValues = tabGroupsStripPreviewStates.map { it.second }.asSequence(),
        getDisplayName = { index, _ -> tabGroupsStripPreviewStates[index].first },
    )

private const val FILLED_STRIP_TAB_COUNT = 15

private val tabGroupsStripPreviewStates: List<Pair<String, TabGroupsStripState.TabGroupStripVisible>> =
    listOf(
        "Few tabs" to
            TabGroupsStripState.TabGroupStripVisible(
                groupId = "1",
                groupTitle = "Group",
                tabs =
                    listOf(
                        TabGroupsStripState.Tab(
                            id = "1",
                            url = "https://mozilla.org",
                            title = "Mozilla",
                            isFocused = true,
                        ),
                        TabGroupsStripState.Tab(
                            id = "2",
                            url = "https://github.com",
                            title = "GitHub",
                            isFocused = false,
                        ),
                        TabGroupsStripState.Tab(
                            id = "3",
                            url = "https://wikipedia.org",
                            title = "Wikipedia",
                            isFocused = false,
                        ),
                    ),
            ),
        "Filled strip" to
            TabGroupsStripState.TabGroupStripVisible(
                groupId = "1",
                groupTitle = "Group",
                tabs =
                    List(FILLED_STRIP_TAB_COUNT) { index ->
                        TabGroupsStripState.Tab(
                            id = index.toString(),
                            url = "https://example.com/$index",
                            title = "Tab $index",
                            isFocused = index == 0,
                        )
                    },
            ),
    )
