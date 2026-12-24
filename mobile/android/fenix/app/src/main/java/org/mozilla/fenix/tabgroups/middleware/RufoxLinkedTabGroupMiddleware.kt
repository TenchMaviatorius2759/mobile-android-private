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
import org.mozilla.fenix.containers.rufoxContainerContextId
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import org.mozilla.fenix.tabgroups.RufoxPendingTabGroup
import org.mozilla.fenix.tabgroups.RufoxTabGroupName
import org.mozilla.fenix.tabstray.data.TabGroupTheme
import org.mozilla.fenix.utils.Settings

class RufoxLinkedTabGroupMiddleware(
    private val coordinator: () -> TabDataCoordinator,
    private val settings: Settings,
    private val scope: CoroutineScope,
    private val privateGroups: (() -> PrivateTabGroups)? = null,
) : Middleware<BrowserState, BrowserAction> {

    private val logger = Logger("RufoxLinkedTabGroup")
    private val mutex = Mutex()
    private val createdForParent = mutableMapOf<String, Pair<String, Long>>()
    private val closedTabGroups = LinkedHashMap<String, String>()
    private val closedPrivateTabGroups = LinkedHashMap<String, String>()

    override fun invoke(
        store: Store<BrowserState, BrowserAction>,
        next: (BrowserAction) -> Unit,
        action: BrowserAction,
    ) {
        when (action) {
            is TabListAction.RemoveTabAction -> rememberGroups(listOf(action.tabId))
            is TabListAction.RemoveTabsAction -> rememberGroups(action.tabIds)
            else -> Unit
        }

        next(action)

        when (action) {
            is TabListAction.RemoveTabAction,
            is TabListAction.RemoveTabsAction,
            is TabListAction.RemoveAllPrivateTabsAction,
            is TabListAction.RemoveAllTabsAction,
            -> {
                privateGroups?.invoke()?.pruneClosedTabs()
                if (action is TabListAction.RemoveAllPrivateTabsAction || action is TabListAction.RemoveAllTabsAction) {
                    closedPrivateTabGroups.clear()
                }
                return
            }
            is TabListAction.RestoreAction -> {
                regroupRestored(action.tabs.map { it.state.id to it.state.private })
                return
            }
            is TabListAction.SelectTabAction -> {
                RufoxPendingTabGroup.clear()
                return
            }
            is TabListAction.AddTabAction -> Unit
            else -> return
        }

        val tab = action.tab
        val pendingGroup = RufoxPendingTabGroup.take(private = tab.content.private)
        if (pendingGroup != null && settings.tabGroupsEnabled) {
            if (tab.content.private) {
                privateGroups?.invoke()?.addToGroup(pendingGroup, setOf(tab.id))
            } else {
                scope.launch {
                    mutex.withLock {
                        runCatching { coordinator().addTabsToTabGroup(tabGroupId = pendingGroup, tabIds = listOf(tab.id)) }
                            .onFailure { logger.warn("Could not add the new tab to its group", it) }
                    }
                }
            }
            return
        }

        if (!settings.rufoxAutoGroupLinkedTabs || !settings.tabGroupsEnabled) return

        val parentId = tab.parentId ?: return
        if (tab.content.url.isInternal()) return
        val parent = store.state.findTab(parentId) ?: return
        if (parent.content.url.isInternal()) return
        if (parent.content.private != tab.content.private) return
        if (parent.contextId.rufoxContainerContextId != tab.contextId.rufoxContainerContextId) return
        if (tab.contextId.rufoxContainerContextId != null) return

        val title = parent.content.url.siteName()
        if (tab.content.private) {
            groupPrivate(tabId = tab.id, parentId = parentId, title = title)
        } else {
            scope.launch {
                mutex.withLock {
                    runCatching { group(tabId = tab.id, parentId = parentId, title = title) }
                        .onFailure { logger.warn("Could not group a linked tab", it) }
                }
            }
        }
    }

    private fun rememberGroups(tabIds: List<String>) {
        val groups = runCatching { coordinator().tabsSnapshot.value?.tabGroups }.getOrNull().orEmpty()
        tabIds.forEach { tabId ->
            groups.firstOrNull { tabId in it.tabIds }?.let { closedTabGroups[tabId] = it.id }
        }
        while (closedTabGroups.size > MAX_REMEMBERED) closedTabGroups.remove(closedTabGroups.keys.first())

        val privGroups = privateGroups?.invoke()?.groups?.value.orEmpty()
        tabIds.forEach { tabId ->
            privGroups.firstOrNull { tabId in it.tabIds }?.let { closedPrivateTabGroups[tabId] = it.id }
        }
        while (closedPrivateTabGroups.size > MAX_REMEMBERED) {
            closedPrivateTabGroups.remove(closedPrivateTabGroups.keys.first())
        }
    }

    private fun regroupRestored(tabs: List<Pair<String, Boolean>>) {
        val normalByGroup =
            tabs.filterNot { it.second }
                .mapNotNull { (id, _) -> closedTabGroups.remove(id)?.let { id to it } }
                .groupBy({ it.second }, { it.first })
        if (normalByGroup.isNotEmpty()) {
            scope.launch {
                mutex.withLock {
                    normalByGroup.forEach { (groupId, ids) ->
                        runCatching { coordinator().addTabsToTabGroup(tabGroupId = groupId, tabIds = ids) }
                            .onFailure { logger.warn("Could not return a restored tab to its group", it) }
                    }
                }
            }
        }

        val priv = privateGroups?.invoke() ?: return
        val privateByGroup =
            tabs.filter { it.second }
                .mapNotNull { (id, _) -> closedPrivateTabGroups.remove(id)?.let { id to it } }
                .groupBy({ it.second }, { it.first })
        privateByGroup.forEach { (groupId, ids) ->
            priv.addToGroup(groupId, ids.toSet())
        }
    }

    private fun groupPrivate(tabId: String, parentId: String, title: String) {
        val priv = privateGroups?.invoke() ?: return
        val groups = priv.groups.value
        val parentGroup = groups.firstOrNull { parentId in it.tabIds }
        if (parentGroup != null) {
            priv.addToGroup(parentGroup.id, setOf(tabId))
            return
        }
        val used = groups.map { it.theme }.toSet()
        val theme = TabGroupTheme.entries.firstOrNull { it !in used }
            ?: TabGroupTheme.entries[groups.size % TabGroupTheme.entries.size]
        priv.create(title = title, theme = theme, ids = setOf(parentId, tabId))
    }

    private suspend fun group(tabId: String, parentId: String, title: String) {
        val tabData = coordinator()
        val groups = tabData.tabsSnapshot.value?.tabGroups.orEmpty()
        val parentGroup = groups.firstOrNull { parentId in it.tabIds }
        if (parentGroup?.closed == true) return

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
