/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose.customize

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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

/** Where a dragged tile came from: a tile in the row, or an item from the list of tiles to add. */
private sealed interface DragSource {
    data class Tile(val index: Int) : DragSource
    data class Candidate(val id: String) : DragSource
}

private const val CANDIDATES_PER_ROW = 4
private const val DRAGGED_SCALE = 1.08f
private const val DRAGGED_ALPHA = 0.92f

/**
 * Lets the user pick the tiles of the browser menu with drags only: drag a tile onto another to
 * swap them, drag a tile down to take it out, drag an item from the list below onto a tile to
 * replace it or onto "+" to add it.
 *
 * @param tileIds Ids of the tiles shown now, in order.
 * @param previews Every tile that can be picked, in the order to offer them.
 * @param onTilesChange Called with the new ids of the tiles to show.
 * @param modifier The [Modifier] for the editor.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun RufoxMenuTilesEditor(
    tileIds: List<String>,
    previews: List<RufoxTilePreview>,
    onTilesChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val byId = remember(previews) { previews.associateBy { it.id } }
    val candidates = previews.filter { it.id !in tileIds && it.item != null }
    val canAdd = tileIds.size < RufoxMenuTiles.MAX_TILES

    val tileBounds = remember { mutableStateMapOf<Int, Rect>() }
    val candidateBounds = remember { mutableStateMapOf<String, Rect>() }
    var addBounds by remember { mutableStateOf<Rect?>(null) }
    var rowBounds by remember { mutableStateOf<Rect?>(null) }

    var source by remember { mutableStateOf<DragSource?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val currentIds by rememberUpdatedState(tileIds)
    val currentChange by rememberUpdatedState(onTilesChange)

    fun dropPoint(): Offset? {
        val start =
            when (val s = source) {
                is DragSource.Tile -> tileBounds[s.index]
                is DragSource.Candidate -> candidateBounds[s.id]
                null -> null
            } ?: return null
        return start.center + dragOffset
    }

    fun hoveredTile(): Int? {
        val point = dropPoint() ?: return null
        return tileBounds.entries.firstOrNull { (index, rect) ->
            rect.contains(point) && source != DragSource.Tile(index)
        }?.key
    }

    fun isOverAdd(): Boolean {
        val point = dropPoint() ?: return false
        return currentIds.size < RufoxMenuTiles.MAX_TILES && addBounds?.contains(point) == true
    }

    fun isRemoving(): Boolean {
        val point = dropPoint() ?: return false
        val row = rowBounds ?: return false
        return source is DragSource.Tile && point.y > row.bottom + row.height * 0.25f
    }

    fun drop() {
        val ids = currentIds
        val target = hoveredTile()
        when (val s = source) {
            is DragSource.Tile ->
                when {
                    target != null -> currentChange(ids.swap(s.index, target))
                    isRemoving() && ids.size > 1 -> currentChange(ids.filterIndexed { i, _ -> i != s.index })
                }
            is DragSource.Candidate ->
                when {
                    target != null -> currentChange(ids.toMutableList().also { it[target] = s.id })
                    isOverAdd() -> currentChange(ids + s.id)
                }
            null -> Unit
        }
        source = null
        dragOffset = Offset.Zero
    }

    fun Modifier.draggable(from: DragSource): Modifier =
        pointerInput(from) {
            detectDragGestures(
                onDragStart = {
                    source = from
                    dragOffset = Offset.Zero
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragOffset += amount
                },
                onDragEnd = { drop() },
                onDragCancel = {
                    source = null
                    dragOffset = Offset.Zero
                },
            )
        }

    fun Modifier.followDrag(from: DragSource): Modifier =
        if (source == from) {
            zIndex(1f).graphicsLayer {
                translationX = dragOffset.x
                translationY = dragOffset.y
                scaleX = DRAGGED_SCALE
                scaleY = DRAGGED_SCALE
                alpha = DRAGGED_ALPHA
            }
        } else {
            this
        }

    val hovered = hoveredTile()
    val removing = isRemoving()

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.rufox_menu_tiles_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(if (removing) R.string.rufox_menu_tiles_release_to_remove else R.string.rufox_menu_tiles_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (removing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )

        val cells = tileIds.size + if (canAdd) 1 else 0
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .zIndex(if (source is DragSource.Tile) 1f else 0f)
                    .onGloballyPositioned { rowBounds = it.boundsInRoot() },
        ) {
            tileIds.forEachIndexed { index, id ->
                val from = DragSource.Tile(index)
                TileCell(
                    preview = byId[id],
                    position = index,
                    count = cells,
                    highlighted = hovered == index,
                    modifier =
                        Modifier
                            .weight(1f)
                            .onGloballyPositioned { tileBounds[index] = it.boundsInRoot() }
                            .draggable(from)
                            .followDrag(from),
                )
            }
            if (canAdd) {
                TileCell(
                    preview = null,
                    position = tileIds.size,
                    count = cells,
                    highlighted = isOverAdd(),
                    modifier = Modifier.weight(1f).onGloballyPositioned { addBounds = it.boundsInRoot() },
                )
            }
        }
        // Drop stale bounds of tiles that are gone, so a drop can't land on them.
        SideEffect { tileBounds.keys.filter { it >= tileIds.size }.forEach { tileBounds.remove(it) } }

        if (candidates.isNotEmpty()) {
            Text(
                text = stringResource(R.string.rufox_menu_tiles_available),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
            candidates.chunked(CANDIDATES_PER_ROW).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                ) {
                    row.forEach { candidate ->
                        val from = DragSource.Candidate(candidate.id)
                        CandidateCell(
                            preview = candidate,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .onGloballyPositioned { candidateBounds[candidate.id] = it.boundsInRoot() }
                                    .draggable(from)
                                    .followDrag(from),
                        )
                    }
                    repeat(CANDIDATES_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        TextButton(
            onClick = { onTilesChange(RufoxMenuTiles.defaultIds) },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(stringResource(R.string.rufox_menu_tiles_reset))
        }
    }
}

@Composable
private fun TileCell(
    preview: RufoxTilePreview?,
    position: Int,
    count: Int,
    highlighted: Boolean,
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
        shape = shape,
        color =
            if (highlighted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        border = if (highlighted) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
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
private fun CandidateCell(preview: RufoxTilePreview, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 68.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
        ) {
            TileIcon(preview.item)
            Spacer(Modifier.height(4.dp))
            TileLabel(preview.item?.title?.text?.value ?: preview.id)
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

private fun List<String>.swap(a: Int, b: Int): List<String> =
    toMutableList().also {
        val tmp = it[a]
        it[a] = it[b]
        it[b] = tmp
    }
