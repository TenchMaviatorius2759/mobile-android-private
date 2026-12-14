/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.banner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mozilla.components.ui.icons.R as iconsR
import mozilla.components.ui.tabcounter.TabCounter
import org.mozilla.fenix.R
import org.mozilla.fenix.tabstray.TabsTrayTestTag
import org.mozilla.fenix.tabstray.redux.state.Page
import org.mozilla.fenix.tabstray.ui.theme.LocalTabTrayModeMotion
import org.mozilla.fenix.tabstray.ui.theme.pageHighlightAmount
import org.mozilla.fenix.tabstray.ui.theme.tabTrayReadableColor
import org.mozilla.fenix.theme.FirefoxTheme

private val SwitcherHeight = 56.dp
private val SwitcherItemSize = 40.dp

/**
 * Large title above the tab grid. It leaves room at the top so the tabs start lower on the screen,
 * closer to the thumb, while the page switcher and actions live in the bottom toolbar.
 *
 * @param selectedPage The page that is currently shown.
 * @param tabCount The number of tabs on [selectedPage].
 */
@Composable
internal fun RufoxTabsHeader(
    selectedPage: Page,
    tabCount: Int,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(
                    start = FirefoxTheme.layout.space.static200,
                    end = FirefoxTheme.layout.space.static200,
                    top = 48.dp,
                    bottom = FirefoxTheme.layout.space.static200,
                ),
    ) {
        Text(
            text =
                stringResource(
                    when (selectedPage) {
                        Page.PrivateTabs -> R.string.rufox_tabs_title_private
                        Page.Containers -> R.string.rufox_containers_title
                        else -> R.string.rufox_tabs_title_normal
                    },
                ),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = pluralStringResource(R.plurals.rufox_tabs_count, tabCount, tabCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Pill for switching between private, normal, and container tabs, shown in the bottom toolbar.
 * Swiping the tab grid sideways switches pages too.
 *
 * @param selectedPage The page that is currently shown.
 * @param normalTabCount The number of normal tabs.
 * @param privateTabCount The number of private tabs.
 * @param hasTabDataLoaded Whether tab data has loaded, so the counter can show a number.
 * @param onPageClick Invoked with the page the user tapped.
 */
@Composable
internal fun RufoxTabPageSwitcher(
    selectedPage: Page,
    normalTabCount: Int,
    privateTabCount: Int,
    hasTabDataLoaded: Boolean,
    onPageClick: (Page) -> Unit,
) {
    val motion = LocalTabTrayModeMotion.current
    fun highlight(page: Page): Float =
        if (motion != null && motion.enabled) {
            pageHighlightAmount(page, motion.pagerState.currentPage, motion.pagerState.currentPageOffsetFraction)
        } else if (selectedPage == page) {
            1f
        } else {
            0f
        }

    Card(
        modifier = Modifier.height(SwitcherHeight),
        shape = CircleShape,
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 6.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .padding(horizontal = FirefoxTheme.layout.space.static100)
                    .height(SwitcherHeight)
                    .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(FirefoxTheme.layout.space.static50),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SwitcherItem(
                selected = selectedPage == Page.PrivateTabs,
                highlight = highlight(Page.PrivateTabs),
                testTag = TabsTrayTestTag.PRIVATE_TABS_PAGE_BUTTON,
                contentDescription =
                    stringResource(R.string.tabs_header_private_tabs_counter_title, privateTabCount.toString()),
                onClick = { onPageClick(Page.PrivateTabs) },
            ) {
                Icon(painterResource(R.drawable.rufox_ic_incognito_24), null)
            }

            SwitcherItem(
                selected = selectedPage == Page.NormalTabs,
                highlight = highlight(Page.NormalTabs),
                testTag = TabsTrayTestTag.NORMAL_TABS_PAGE_BUTTON,
                contentDescription =
                    stringResource(R.string.tabs_header_normal_tabs_counter_title, normalTabCount.toString()),
                onClick = { onPageClick(Page.NormalTabs) },
            ) {
                TabCounter(
                    tabCount = normalTabCount,
                    showTabCount = hasTabDataLoaded,
                    contentColor = LocalContentColor.current,
                )
            }

            SwitcherItem(
                selected = selectedPage == Page.Containers,
                highlight = highlight(Page.Containers),
                testTag = "CONTAINER_TABS_PAGE_BUTTON",
                contentDescription = stringResource(R.string.rufox_containers_title),
                onClick = { onPageClick(Page.Containers) },
            ) {
                Icon(painterResource(iconsR.drawable.mozac_ic_fingerprinter_24), null)
            }
        }
    }
}

@Composable
private fun SwitcherItem(
    selected: Boolean,
    highlight: Float,
    testTag: String,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background = scheme.secondaryContainer.copy(alpha = highlight)
    val contentColor = when (highlight) {
        0f -> scheme.onSurfaceVariant
        1f -> scheme.onSecondaryContainer
        else -> tabTrayReadableColor(
            lerp(scheme.onSurfaceVariant, scheme.onSecondaryContainer, highlight),
            background.compositeOver(scheme.surfaceContainerHighest),
        )
    }

    Box(
        modifier =
            Modifier
                .size(SwitcherItemSize)
                .clip(CircleShape)
                .background(background)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .testTag(testTag)
                .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}
