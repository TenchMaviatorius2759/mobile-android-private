/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups

import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import org.mozilla.fenix.tabstray.data.TabGroupTheme

/**
 * Process-only groups for open private tabs. Never pass these groups to TabDataCoordinator or Room.
 * The live ID check also protects against a dialog submitting after a tab has closed.
 */
internal class PrivateTabGroups(private val livePrivateTabIds: () -> Set<String>) {
    private val groupState = MutableStateFlow<List<Group>>(emptyList())
    val groups = groupState.asStateFlow()

    fun create(title: String, theme: TabGroupTheme, ids: Set<String>): String? {
        val id = UUID.randomUUID().toString()
        val updated = groupState.updateAndGet { current ->
            val groups = current.prune()
            val live = ids.intersect(livePrivateTabIds())
            if (live.isEmpty()) groups
            else groups.withoutMembers(live) + Group(id, title, theme, live.toList())
        }
        return id.takeIf { updated.any { group -> group.id == id } }
    }

    fun addToGroup(id: String, ids: Set<String>) {
        groupState.update { current ->
            val groups = current.prune()
            val target = groups.firstOrNull { it.id == id } ?: return@update groups
            val live = ids.intersect(livePrivateTabIds())
            groups
                .map { group ->
                    if (group.id == id) target.copy(tabIds = (target.tabIds + live).distinct())
                    else group.copy(tabIds = group.tabIds - live)
                }
                .filter { it.tabIds.isNotEmpty() }
        }
    }

    fun mergeGroups(sourceId: String, targetId: String) {
        if (sourceId == targetId) return
        groupState.update { current ->
            val groups = current.prune()
            val source = groups.firstOrNull { it.id == sourceId } ?: return@update groups
            if (groups.none { it.id == targetId }) return@update groups
            groups
                .filterNot { it.id == sourceId }
                .map {
                    if (it.id == targetId) it.copy(tabIds = it.tabIds + source.tabIds) else it
                }
        }
    }

    fun moveWithinGroup(id: String, source: String, target: String, placeAfter: Boolean) {
        groupState.update { current ->
            current.prune().map { group ->
                if (
                    group.id != id ||
                        source == target ||
                        source !in group.tabIds ||
                        target !in group.tabIds
                ) {
                    group
                } else {
                    val ordered = group.tabIds.toMutableList()
                    ordered.remove(source)
                    ordered.add(ordered.indexOf(target) + if (placeAfter) 1 else 0, source)
                    group.copy(tabIds = ordered)
                }
            }
        }
    }

    private fun List<Group>.withoutMembers(ids: Set<String>) = map {
        it.copy(tabIds = it.tabIds - ids)
    }
        .filter { it.tabIds.isNotEmpty() }

    fun edit(id: String, title: String, theme: TabGroupTheme) {
        groupState.update { current ->
            current.prune().map { if (it.id == id) it.copy(title = title, theme = theme) else it }
        }
    }

    fun ungroup(id: String) {
        groupState.update { current -> current.filterNot { it.id == id } }
    }

    fun liveMembers(id: String): List<String> {
        val live = livePrivateTabIds()
        return groups.value.firstOrNull { it.id == id }?.tabIds?.filter { it in live }.orEmpty()
    }

    fun pruneClosedTabs() {
        groupState.update { it.prune() }
    }

    private fun List<Group>.prune(): List<Group> {
        val live = livePrivateTabIds()
        return map { it.copy(tabIds = it.tabIds.filter { id -> id in live }) }
            .filter { it.tabIds.isNotEmpty() }
    }

    data class Group(
        val id: String,
        val title: String,
        val theme: TabGroupTheme,
        val tabIds: List<String>,
    )
}
