/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.menu.data.MenuItem
import mozilla.components.compose.menu.data.MenuItemTitle
import mozilla.components.compose.menu.data.StandardMenuItem
import mozilla.components.compose.menu.store.MenuEvent
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.feature.session.SessionUseCases
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.MenuHost
import org.mozilla.fenix.components.menu.MenuItemProvider
import org.mozilla.fenix.components.menu.MenuTarget

/** Menu event for turning forced dark mode on or off for the current site. */
internal data object SiteDarkModeToggled : MenuEvent

/**
 * [MenuItemProvider] for "Dark theme on this site" / "Light theme on this site". Shown while sites
 * are made dark, it adds or removes the current host from the exceptions and reloads.
 *
 * @param browserStore [BrowserStore] used to get the current page.
 * @param target [MenuTarget] for which this menu item would be shown for.
 * @param controller The dark mode settings.
 * @param reload Used to reload the page so the change shows at once.
 */
class SiteDarkModeMenuItemProvider(
    private val browserStore: BrowserStore,
    private val target: MenuTarget,
    private val controller: RufoxDarkModeController,
    private val reload: SessionUseCases.ReloadUrlUseCase,
) : MenuItemProvider {
    override val itemsFlow: StateFlow<List<MenuItem>> = MutableStateFlow(listOfNotNull(item()))

    private fun item(): MenuItem? {
        if (target == MenuTarget.CustomizeMenu) return menuItem(excluded = false)
        if (!controller.requestsDarkSites()) return null
        val host = currentHost() ?: return null
        return menuItem(excluded = controller.isExcluded(host))
            .copy(onClickEvent = SiteDarkModeToggled)
    }

    private fun menuItem(excluded: Boolean) =
        StandardMenuItem(
            title =
                MenuItemTitle(
                    Text.Resource(
                        if (excluded) R.string.rufox_dark_mode_site_enable
                        else R.string.rufox_dark_mode_site_disable
                    )
                ),
            icon = MenuItemIconRes(iconsR.drawable.mozac_ic_globe_24),
        )

    override fun handles(event: MenuEvent) = event == SiteDarkModeToggled

    override fun onEvent(event: MenuEvent, menu: MenuHost) {
        val session = target.browserSessionFrom(browserStore.state) ?: return
        val url = session.content.url
        val host = RufoxDarkModeController.hostFromUrl(url) ?: return
        menu.dismiss()
        controller.setExcluded(host, excluded = !controller.isExcluded(host)) {
            val current = target.browserSessionFrom(browserStore.state)
            if (current != null && current.id == session.id && current.content.url == url) {
                reload(session.id)
            }
        }
    }

    private fun currentHost(): String? {
        val url = target.browserSessionFrom(browserStore.state)?.content?.url ?: return null
        return RufoxDarkModeController.hostFromUrl(url)
    }
}
