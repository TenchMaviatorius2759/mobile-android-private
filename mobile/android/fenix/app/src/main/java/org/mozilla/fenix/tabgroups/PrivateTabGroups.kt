/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups

import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.mozilla.fenix.tabstray.data.TabGroupTheme

/**
 * Process-only groups for open private tabs. Never pass these groups to TabDataCoordinator or Room.
 * The live ID check also protects against a dialog submitting after a tab has closed.
 */
internal class PrivateTabGroups(private val livePrivateTabIds: () -> Set<String>) {
    private val groupState = MutableStateFlow<List<Group>>(emptyList())
    val groups = groupState.asStateFlow()

    fun create(title: String, theme: TabGroupTheme, ids: Set<String>) {
        val id = UUID.randomUUID().toString()
        groupState.update { current ->
            val groups = current.prune()
            val available =
                ids.intersect(livePrivateTabIds()) - groups.flatMap { it.tabIds }.toSet()
            if (available.isEmpty()) groups else groups + Group(id, title, theme, available)
        }
    }

    fun edit(id: String, title: String, theme: TabGroupTheme) {
        groupState.update { current ->
            current.prune().map { if (it.id == id) it.copy(title = title, theme = theme) else it }
        }
    }

    fun setMembers(id: String, ids: Set<String>) {
        groupState.update { current ->
            val groups = current.prune()
            val otherIds = groups.filterNot { it.id == id }.flatMap { it.tabIds }.toSet()
            val available = ids.intersect(livePrivateTabIds()) - otherIds
            groups
                .map { if (it.id == id) it.copy(tabIds = available) else it }
                .filter { it.tabIds.isNotEmpty() }
        }
    }

    fun ungroup(id: String) {
        groupState.update { current -> current.filterNot { it.id == id } }
    }

    fun liveMembers(id: String): List<String> =
        groups.value
            .firstOrNull { it.id == id }
            ?.tabIds
            ?.intersect(livePrivateTabIds())
            .orEmpty()
            .toList()

    fun pruneClosedTabs() {
        groupState.update { it.prune() }
    }

    private fun List<Group>.prune(): List<Group> {
        val live = livePrivateTabIds()
        return map { it.copy(tabIds = it.tabIds.intersect(live)) }.filter { it.tabIds.isNotEmpty() }
    }

    data class Group(
        val id: String,
        val title: String,
        val theme: TabGroupTheme,
        val tabIds: Set<String>,
    )
}
