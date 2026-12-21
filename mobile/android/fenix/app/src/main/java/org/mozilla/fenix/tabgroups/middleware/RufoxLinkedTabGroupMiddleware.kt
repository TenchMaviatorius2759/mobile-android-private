/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups.middleware

import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mozilla.components.browser.state.action.BrowserAction
import mozilla.components.browser.state.action.TabListAction
import mozilla.components.browser.state.selector.findTab
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.feature.tabdata.coordinator.TabDataCoordinator
import mozilla.components.lib.state.Middleware
import mozilla.components.lib.state.Store
import mozilla.components.support.base.log.logger.Logger
import org.mozilla.fenix.tabgroups.RufoxPendingTabGroup
import org.mozilla.fenix.tabgroups.RufoxTabGroupName
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.utils.Settings

/**
 * Rufox: groups tabs the way Chrome does. A link opened in a new tab joins the group of the tab it
 * was opened from; if that tab has no group yet, the two tabs start one, named after the site.
 * Private tabs and pages like the home page are left alone.
 *
 * @param coordinator Provides the [TabDataCoordinator]. Lazy, because the coordinator itself needs
 *   the store this middleware is part of.
 * @param settings Whether the feature and tab groups are turned on.
 * @param scope Where group storage is updated.
 */
class RufoxLinkedTabGroupMiddleware(
    private val coordinator: () -> TabDataCoordinator,
    private val settings: Settings,
    private val scope: CoroutineScope,
) : Middleware<BrowserState, BrowserAction> {

    private val logger = Logger("RufoxLinkedTabGroup")
    private val mutex = Mutex()

    // Groups created here, until the coordinator's snapshot catches up. Several links opened quickly
    // from one tab must land in one group, not in a group each. Parent tab ID -> group ID and when
    // it was created.
    private val createdForParent = mutableMapOf<String, Pair<String, Long>>()

    // Closed tab ID -> its group, for undo. Insertion-ordered, so the oldest entries go first.
    private val closedTabGroups = LinkedHashMap<String, String>()

    override fun invoke(
        store: Store<BrowserState, BrowserAction>,
        next: (BrowserAction) -> Unit,
        action: BrowserAction,
    ) {
        // Group storage forgets a tab as soon as it's closed. Remember its group first, so undoing
        // the close puts the tab back where it was.
        when (action) {
            is TabListAction.RemoveTabAction -> rememberGroups(listOf(action.tabId))
            is TabListAction.RemoveTabsAction -> rememberGroups(action.tabIds)
            else -> Unit
        }

        next(action)

        if (action is TabListAction.RestoreAction) {
            regroupRestored(action.tabs.map { it.state.id })
            return
        }
        if (action is TabListAction.SelectTabAction) {
            // Another tab was chosen instead of opening something from the group's "+".
            RufoxPendingTabGroup.clear()
            return
        }
        if (action !is TabListAction.AddTabAction) return

        val tab = action.tab
        val pendingGroup = RufoxPendingTabGroup.take()
        if (pendingGroup != null && !tab.content.private && settings.tabGroupsEnabled) {
            scope.launch {
                mutex.withLock {
                    runCatching { coordinator().addTabsToTabGroup(tabGroupId = pendingGroup, tabIds = listOf(tab.id)) }
                        .onFailure { logger.warn("Could not add the new tab to its group", it) }
                }
            }
            return
        }

        if (!settings.rufoxAutoGroupLinkedTabs || !settings.tabGroupsEnabled) return

        val parentId = tab.parentId ?: return
        if (tab.content.private || tab.content.url.isInternal()) return
        val parent = store.state.findTab(parentId) ?: return
        if (parent.content.private || parent.content.url.isInternal()) return

        val title = parent.content.url.siteName()
        scope.launch {
            mutex.withLock {
                runCatching { group(tabId = tab.id, parentId = parentId, title = title) }
                    .onFailure { logger.warn("Could not group a linked tab", it) }
            }
        }
    }

    private fun rememberGroups(tabIds: List<String>) {
        val groups = runCatching { coordinator().tabsSnapshot.value?.tabGroups }.getOrNull().orEmpty()
        tabIds.forEach { tabId ->
            groups.firstOrNull { tabId in it.tabIds }?.let { closedTabGroups[tabId] = it.id }
        }
        while (closedTabGroups.size > MAX_REMEMBERED) closedTabGroups.remove(closedTabGroups.keys.first())
    }

    private fun regroupRestored(tabIds: List<String>) {
        val byGroup = tabIds.mapNotNull { id -> closedTabGroups.remove(id)?.let { id to it } }.groupBy({ it.second }, { it.first })
        if (byGroup.isEmpty()) return
        scope.launch {
            mutex.withLock {
                byGroup.forEach { (groupId, ids) ->
                    runCatching { coordinator().addTabsToTabGroup(tabGroupId = groupId, tabIds = ids) }
                        .onFailure { logger.warn("Could not return a restored tab to its group", it) }
                }
            }
        }
    }

    private suspend fun group(tabId: String, parentId: String, title: String) {
        val tabData = coordinator()
        val groups = tabData.tabsSnapshot.value?.tabGroups.orEmpty()
        val parentGroup = groups.firstOrNull { parentId in it.tabIds }
        if (parentGroup?.closed == true) return

        // A group created moments ago may not be in the snapshot yet. After that, the snapshot is
        // the truth: if the parent isn't in a group any more, the user took it out.
        val groupId = parentGroup?.id
            ?: createdForParent[parentId]
                ?.takeIf { (_, createdAt) -> SystemClock.elapsedRealtime() - createdAt < SNAPSHOT_LAG_MS }
                ?.first
        if (groupId != null) {
            tabData.addTabsToTabGroup(tabGroupId = groupId, tabIds = listOf(tabId))
            return
        }

        val used = groups.map { it.theme }.toSet()
        val theme = TabGroupTheme.entries.firstOrNull { it.name !in used }
            ?: TabGroupTheme.entries[groups.size % TabGroupTheme.entries.size]
        val createdId = tabData.createTabGroup(
            title = title,
            theme = theme.name,
            tabIds = listOf(parentId, tabId),
            anchorTabId = parentId,
        )
        createdForParent[parentId] = createdId to SystemClock.elapsedRealtime()
        if (createdForParent.size > MAX_REMEMBERED) createdForParent.remove(createdForParent.keys.first())
    }

    private fun String.isInternal(): Boolean =
        isBlank() || startsWith("about:") || startsWith("moz-extension:") || startsWith("resource:")

    private fun String.siteName(): String =
        RufoxTabGroupName.fromUrl(this)
            ?: runCatching { Uri.parse(this).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
            ?: take(MAX_TITLE_LENGTH)

    private companion object {
        const val MAX_REMEMBERED = 64
        const val SNAPSHOT_LAG_MS = 5_000L
        const val MAX_TITLE_LENGTH = 40
    }
}
