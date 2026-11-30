/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.menu

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.menu.data.MenuItem
import mozilla.components.compose.menu.data.MenuItemTitle
import mozilla.components.compose.menu.data.StandardMenuItem
import mozilla.components.compose.menu.store.MenuEvent
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.feature.tabs.TabsUseCases
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.MenuHost
import org.mozilla.fenix.components.menu.MenuItemProvider
import org.mozilla.fenix.components.menu.MenuTarget

/** Menu event for opening the source of the current page. */
internal data object ViewSourceRequested : MenuEvent

/**
 * [MenuItemProvider] for "View page source", a small developer tool: it opens `view-source:` of the
 * current page in a new tab next to it, with Gecko's syntax highlighting. Only offered for http(s)
 * pages, the new tab keeps the private mode and container of the page.
 *
 * @param browserStore [BrowserStore] used to get the current page.
 * @param target [MenuTarget] for which this menu item would be shown for.
 * @param tabsUseCases [TabsUseCases] used to open the new tab.
 */
class ViewSourceMenuItemProvider(
    private val browserStore: BrowserStore,
    private val target: MenuTarget,
    private val tabsUseCases: TabsUseCases,
) : MenuItemProvider {
    override val itemsFlow: StateFlow<List<MenuItem>> =
        MutableStateFlow(
            when {
                target == MenuTarget.CustomizeMenu -> listOf(DEFAULT_MENU_ITEM)
                currentUrl()?.isWebUrl() == true -> listOf(DEFAULT_MENU_ITEM.copy(onClickEvent = ViewSourceRequested))
                else -> emptyList()
            }
        )

    override fun handles(event: MenuEvent) = event == ViewSourceRequested

    override fun onEvent(event: MenuEvent, menu: MenuHost) {
        val session = target.browserSessionFrom(browserStore.state) ?: return
        val url = session.content.url
        if (!url.isWebUrl()) return

        menu.dismiss()
        tabsUseCases.addTab(
            url = "view-source:$url",
            selectTab = true,
            parentId = session.id,
            private = session.content.private,
            contextId = session.contextId,
        )
    }

    private fun currentUrl(): String? = target.browserSessionFrom(browserStore.state)?.content?.url

    private fun String.isWebUrl() = startsWith("https://") || startsWith("http://")

    companion object {
        private val DEFAULT_MENU_ITEM =
            StandardMenuItem(
                title = MenuItemTitle(Text.Resource(R.string.rufox_view_source)),
                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_tool_24),
            )
    }
}
