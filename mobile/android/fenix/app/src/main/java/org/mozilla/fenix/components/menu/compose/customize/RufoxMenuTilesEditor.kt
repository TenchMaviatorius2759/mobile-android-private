/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose.customize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.text.value
import mozilla.components.compose.menu.data.MenuItem
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.configuration.RufoxMenuTiles

/**
 * What a tile looks like in the editor.
 *
 * @property id The id the tile is stored under in [RufoxMenuTiles].
 * @property item The menu item the tile's provider offers, for its title and icon.
 */
internal data class RufoxTilePreview(val id: String, val item: MenuItem?)

/**
 * Lets the user pick the tiles of the browser menu: tap a tile to replace it, move it or take it
 * out, or add one while there is room.
 *
 * @param tileIds Ids of the tiles shown now, in order.
 * @param previews Every tile that can be picked, in the order to offer them.
 * @param onTilesChange Called with the new ids of the tiles to show.
 * @param modifier The [Modifier] for the editor.
 */
@Composable
internal fun RufoxMenuTilesEditor(
    tileIds: List<String>,
    previews: List<RufoxTilePreview>,
    onTilesChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val byId = remember(previews) { previews.associateBy { it.id } }
    var editedIndex by remember { mutableStateOf<Int?>(null) }
    var pickingFor by remember { mutableStateOf<Int?>(null) }

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.rufox_menu_tiles_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.rufox_menu_tiles_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            tileIds.forEachIndexed { index, id ->
                TileCell(
                    preview = byId[id],
                    position = index,
                    count = tileIds.size + if (tileIds.size < RufoxMenuTiles.MAX_TILES) 1 else 0,
                    onClick = { editedIndex = index },
                    modifier = Modifier.weight(1f),
                )
            }
            if (tileIds.size < RufoxMenuTiles.MAX_TILES) {
                TileCell(
                    preview = null,
                    position = tileIds.size,
                    count = tileIds.size + 1,
                    onClick = { pickingFor = tileIds.size },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        TextButton(
            onClick = { onTilesChange(RufoxMenuTiles.defaultIds) },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(stringResource(R.string.rufox_menu_tiles_reset))
        }
    }

    editedIndex?.let { index ->
        TileActionsDialog(
            title = byId[tileIds[index]]?.item?.title?.text?.value.orEmpty(),
            canMoveLeft = index > 0,
            canMoveRight = index < tileIds.lastIndex,
            canRemove = tileIds.size > 1,
            onReplace = {
                editedIndex = null
                pickingFor = index
            },
            onMoveLeft = {
                editedIndex = null
                onTilesChange(tileIds.swap(index, index - 1))
            },
            onMoveRight = {
                editedIndex = null
                onTilesChange(tileIds.swap(index, index + 1))
            },
            onRemove = {
                editedIndex = null
                onTilesChange(tileIds.filterIndexed { i, _ -> i != index })
            },
            onDismiss = { editedIndex = null },
        )
    }

    pickingFor?.let { index ->
        TilePickerDialog(
            choices = previews.filter { it.id !in tileIds && it.item != null },
            onPick = { picked ->
                pickingFor = null
                val updated = tileIds.toMutableList()
                if (index < updated.size) updated[index] = picked else updated.add(picked)
                onTilesChange(updated)
            },
            onDismiss = { pickingFor = null },
        )
    }
}

@Composable
private fun TileCell(
    preview: RufoxTilePreview?,
    position: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outer = 20.dp
    val inner = 4.dp
    val shape =
        RoundedCornerShape(
            topStart = if (position == 0) outer else inner,
            bottomStart = if (position == 0) outer else inner,
            topEnd = if (position == count - 1) outer else inner,
            bottomEnd = if (position == count - 1) outer else inner,
        )
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.heightIn(min = 76.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
        ) {
            if (preview == null) {
                Icon(painterResource(iconsR.drawable.mozac_ic_plus_24), contentDescription = null)
                Spacer(Modifier.height(6.dp))
                TileLabel(stringResource(R.string.rufox_menu_tiles_add))
            } else {
                TileIcon(preview.item)
                Spacer(Modifier.height(6.dp))
                TileLabel(preview.item?.title?.text?.value ?: preview.id)
            }
        }
    }
}

@Composable
private fun TileIcon(item: MenuItem?) {
    val icon = item?.icon as? MenuItemIconRes
    Icon(
        painter = painterResource(icon?.iconRes ?: iconsR.drawable.mozac_ic_more_horizontal_round_24),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
private fun TileLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Suppress("LongParameterList")
@Composable
private fun TileActionsDialog(
    title: String,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    canRemove: Boolean,
    onReplace: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                ActionRow(iconsR.drawable.mozac_ic_arrow_clockwise_24, R.string.rufox_menu_tiles_replace, true, onReplace)
                ActionRow(iconsR.drawable.mozac_ic_back_24, R.string.rufox_menu_tiles_move_left, canMoveLeft, onMoveLeft)
                ActionRow(iconsR.drawable.mozac_ic_forward_24, R.string.rufox_menu_tiles_move_right, canMoveRight, onMoveRight)
                ActionRow(iconsR.drawable.mozac_ic_delete_24, R.string.rufox_menu_tiles_remove, canRemove, onRemove)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.rufox_menu_tiles_close)) }
        },
    )
}

@Composable
private fun ActionRow(icon: Int, label: Int, enabled: Boolean, onClick: () -> Unit) {
    val color =
        if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = color)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(label), color = color, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun TilePickerDialog(
    choices: List<RufoxTilePreview>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rufox_menu_tiles_pick)) },
        text = {
            if (choices.isEmpty()) {
                Text(stringResource(R.string.rufox_menu_tiles_none_left))
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    choices.forEach { choice ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) { onPick(choice.id) }
                                    .padding(vertical = 12.dp),
                        ) {
                            TileIcon(choice.item)
                            Spacer(Modifier.width(16.dp))
                            Text(
                                text = choice.item?.title?.text?.value ?: choice.id,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.rufox_menu_tiles_close)) }
        },
    )
}

private fun List<String>.swap(a: Int, b: Int): List<String> =
    toMutableList().also {
        val tmp = it[a]
        it[a] = it[b]
        it[b] = tmp
    }
