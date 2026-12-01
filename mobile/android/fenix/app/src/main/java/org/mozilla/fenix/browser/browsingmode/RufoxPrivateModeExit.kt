/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.browsingmode

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mozilla.components.browser.state.selector.normalTabs
import mozilla.components.browser.state.selector.privateTabs
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.lib.state.ext.flow
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.tabstray.redux.state.Page

/**
 * Leaves private mode once the last private tab is gone: closed one by one, all at once from the
 * tabs tray or from the notification. The user lands on the normal tabs, or on the normal home page
 * if there are none, instead of an empty private screen.
 *
 * Opening private mode on purpose with no private tabs yet is left alone: only a drop from some
 * private tabs to none counts.
 *
 * @param store The browser store with the tabs.
 * @param browsingModeManager Switches the mode, which recreates the activity with the normal theme.
 * @param navController Used to show the normal tabs or the home page.
 */
class RufoxPrivateModeExit(
    private val store: BrowserStore,
    private val browsingModeManager: BrowsingModeManager,
    private val navController: () -> NavController,
) {
    /** Starts watching the private tabs for the lifetime of [owner]. */
    fun start(owner: LifecycleOwner) {
        owner.lifecycleScope.launch {
            var previous = -1
            store.flow()
                .map { it.privateTabs.size }
                .distinctUntilChanged()
                .collect { count ->
                    if (previous > 0 && count == 0 && browsingModeManager.mode.isPrivate) {
                        leavePrivateMode()
                    }
                    previous = count
                }
        }
    }

    private fun leavePrivateMode() {
        val controller = navController()
        val hasNormalTabs = store.state.normalTabs.isNotEmpty()
        runCatching {
            if (controller.currentDestination?.id == R.id.tabManagementFragment) {
                controller.popBackStack()
            }
            controller.navigate(
                if (hasNormalTabs) {
                    NavGraphDirections.actionGlobalTabManagementFragment(page = Page.NormalTabs)
                } else {
                    NavGraphDirections.actionGlobalHome()
                },
            )
        }
        browsingModeManager.mode = BrowsingMode.Normal
    }
}
