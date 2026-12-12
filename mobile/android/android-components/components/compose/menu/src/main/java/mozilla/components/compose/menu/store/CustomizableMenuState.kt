/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.menu.store

import mozilla.components.compose.menu.data.MenuItemsGroup
import mozilla.components.compose.menu.store.CustomizableMenuAction.MenuStructureChanged
import mozilla.components.lib.state.State

/**
 * The state of the screen allowing users to customize the menu.
 *
 * @property menuGroups All the menu groups of the screen: the ones shown in the menu in the order they are shown in,
 *   then the ones the user removed from the menu.
 * @property mandatoryGroupIds Ids of the [menuGroups] which cannot be removed from the menu.
 * @property hiddenGroupIds Ids of the [menuGroups] removed from the menu.
 * @property isCustomized Whether the menu structure differs from the default one.
 */
data class CustomizableMenuState(
    val menuGroups: List<MenuItemsGroup>,
    val mandatoryGroupIds: Set<String> = emptySet(),
    val hiddenGroupIds: Set<String> = emptySet(),
    val isCustomized: Boolean = false,
) : State

internal fun CustomizableMenuState.toggleGroupVisibility(groupId: String): MenuStructureChanged? {
    if (groupId in mandatoryGroupIds) return null
    val group = menuGroups.firstOrNull { it.id == groupId } ?: return null
    val (hidden, shown) = menuGroups.filterNot { it.id == groupId }.partition { it.id in hiddenGroupIds }
    return if (groupId in hiddenGroupIds) {
        MenuStructureChanged(shown + group + hidden, hiddenGroupIds - groupId)
    } else {
        MenuStructureChanged(shown + hidden + group, hiddenGroupIds + groupId)
    }
}

internal enum class MenuGroupReorderAction {
    MOVE_UP,
    MOVE_DOWN,
    HIDE,
    SHOW,
}

internal fun CustomizableMenuState.reorderGroup(
    groupId: String,
    action: MenuGroupReorderAction,
): MenuStructureChanged? {
    val group = menuGroups.firstOrNull { it.id == groupId } ?: return null
    if (groupId in hiddenGroupIds) {
        return if (action == MenuGroupReorderAction.SHOW) toggleGroupVisibility(groupId) else null
    }

    val (hidden, shown) = menuGroups.partition { it.id in hiddenGroupIds }
    return when (action) {
        MenuGroupReorderAction.HIDE -> {
            if (groupId in mandatoryGroupIds) return null
            MenuStructureChanged(shown - group + group + hidden, hiddenGroupIds + groupId)
        }
        MenuGroupReorderAction.SHOW -> null
        MenuGroupReorderAction.MOVE_UP,
        MenuGroupReorderAction.MOVE_DOWN -> {
            val current = shown.indexOf(group)
            val direction = if (action == MenuGroupReorderAction.MOVE_UP) -1 else 1
            val target = current + direction
            if (target !in shown.indices) return null
            val moved = shown.toMutableList()
            moved.removeAt(current)
            moved.add(target, group)
            MenuStructureChanged(moved + hidden, hiddenGroupIds)
        }
    }
}
