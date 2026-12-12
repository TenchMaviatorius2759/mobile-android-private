/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose.customize

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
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

/** What is being dragged: a tile of the row, or an item from the list of tiles to add. */
private sealed interface DragSource {
    val id: String

    data class Tile(override val id: String) : DragSource

    data class Candidate(override val id: String) : DragSource
}

/** What happens if the dragged thing is let go now. */
private sealed interface DropTarget {
    /** Goes into the row at [index], counted without the dragged tile. */
    data class Insert(val index: Int) : DropTarget

    /** Takes the place of the tile at [index]: the row is full. */
    data class Replace(val index: Int) : DropTarget

    /** The dragged tile leaves the row. */
    data object Remove : DropTarget

    /** Nothing changes. */
    data object None : DropTarget
}

private const val CANDIDATES_PER_ROW = 4
private const val CLICK_AFTER_DRAG_MS = 400L
private const val DRAGGED_SCALE = 1.1f
private const val REMOVING_ALPHA = 0.45f

// How far above and below the row a dragged thing still counts as being in it, in row heights.
private const val ROW_REACH_ABOVE = 0.7f
private const val ROW_REACH_BELOW = 0.45f

private val settleSpring = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
// Between Spring.StiffnessMedium and StiffnessHigh: neighbours make room quickly, without a jump.
private const val SLIDE_STIFFNESS = 3000f
private val slideSpring = spring<Float>(dampingRatio = 0.85f, stiffness = SLIDE_STIFFNESS)

/** Positions of everything in the editor and what is being dragged. Coordinates are in the root. */
private class TilesDragState {
    val tileBounds = mutableStateMapOf<String, Rect>()
    val candidateBounds = mutableStateMapOf<String, Rect>()
    var rowBounds by mutableStateOf<Rect?>(null)

    var source by mutableStateOf<DragSource?>(null)
    var offset by mutableStateOf(Offset.Zero)

    // A long press that started a drag of an item must not also add it when the finger is lifted.
    var dragEndedAt = 0L

    // A dropped tile flies from where the finger let it go to its new place.
    val settleFrom = mutableStateMapOf<String, Offset>()
    val settleProgress = mutableStateMapOf<String, Float>()

    // Where the finger first touched the dragged cell, in the cell's own coordinates.
    var grab by mutableStateOf(Offset.Zero)

    private fun startBounds(): Rect? =
        when (val s = source) {
            is DragSource.Tile -> tileBounds[s.id]
            is DragSource.Candidate -> candidateBounds[s.id]
            null -> null
        }

    fun dragCenter(): Offset? = startBounds()?.let { it.center + offset }

    /** Where the finger is now. The drop place follows the finger, not the middle of the cell it holds. */
    fun finger(): Offset? = startBounds()?.let { it.topLeft + grab + offset }

    fun target(ids: List<String>): DropTarget {
        val s = source ?: return DropTarget.None
        val p = finger() ?: return DropTarget.None
        val row = rowBounds ?: return DropTarget.None
        val inRow = p.y in (row.top - row.height * ROW_REACH_ABOVE)..(row.bottom + row.height * ROW_REACH_BELOW)
        val others = if (s is DragSource.Tile) ids - s.id else ids
        val insertAt = others.count { id -> tileBounds[id]?.let { it.center.x < p.x } == true }
        return when (s) {
            is DragSource.Tile ->
                when {
                    inRow -> DropTarget.Insert(insertAt)
                    p.y > row.bottom -> DropTarget.Remove
                    else -> DropTarget.None
                }
            is DragSource.Candidate ->
                when {
                    !inRow -> DropTarget.None
                    ids.size < RufoxMenuTiles.MAX_TILES -> DropTarget.Insert(insertAt)
                    else -> {
                        val nearest =
                            ids.indices.minByOrNull { i ->
                                tileBounds[ids[i]]?.let { kotlin.math.abs(it.center.x - p.x) } ?: Float.MAX_VALUE
                            }
                        nearest?.let { DropTarget.Replace(it) } ?: DropTarget.None
                    }
                }
        }
    }

    /** How far the cell of [id] is moved by a drag that is under way. */
    fun settleOffset(id: String, bounds: Rect?): Offset {
        val from = settleFrom[id] ?: return Offset.Zero
        val progress = settleProgress[id] ?: return Offset.Zero
        val center = bounds?.center ?: return Offset.Zero
        return (from - center) * progress
    }
}

/**
 * Lets the user pick the tiles of the browser menu and their order.
 *
 * A tile is dragged along the row to move it, or down to take it out. An item from the list below is added by a tap or
 * dragged into the row after a long press; in a full row it takes the place of the tile it is dropped on. Tapping a
 * tile opens a menu that does the same without dragging, and screen readers get the same actions.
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

    val state = remember { TilesDragState() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val gapPx = with(LocalDensity.current) { TILE_GAP.toPx() }

    val currentIds by rememberUpdatedState(tileIds)
    val currentChange by rememberUpdatedState(onTilesChange)
    var menuFor by remember { mutableStateOf<String?>(null) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var rowFullNotice by remember { mutableStateOf(false) }

    // Derived, so the editor recomposes only when the drop place changes, not on every frame of the drag.
    val target by remember(tileIds) { derivedStateOf { state.target(tileIds) } }
    LaunchedEffect(target) {
        if (state.source != null && target != DropTarget.None) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    fun settle(id: String, from: Offset) {
        state.settleFrom[id] = from
        state.settleProgress[id] = 1f
        scope.launch {
            animate(1f, 0f, animationSpec = settleSpring) { value, _ -> state.settleProgress[id] = value }
            state.settleFrom.remove(id)
            state.settleProgress.remove(id)
        }
    }

    fun drop() {
        state.dragEndedAt = SystemClock.uptimeMillis()
        val ids = currentIds
        val s = state.source
        val from = state.dragCenter()
        val newIds =
            when (val t = state.target(ids)) {
                is DropTarget.Insert ->
                    (if (s is DragSource.Tile) ids - s.id else ids).toMutableList().also { list ->
                        s?.let { list.add(t.index.coerceIn(0, list.size), it.id) }
                    }
                is DropTarget.Replace -> ids.toMutableList().also { list -> s?.let { list[t.index] = it.id } }
                DropTarget.Remove -> ids.filterNot { it == s?.id }
                DropTarget.None -> ids
            }
        state.source = null
        state.offset = Offset.Zero
        if (s != null && from != null && s.id in newIds) settle(s.id, from)
        if (s is DragSource.Candidate && s.id !in newIds && from != null) settle(s.id, from)
        if (newIds != ids) currentChange(newIds)
    }

    fun cancel() {
        state.dragEndedAt = SystemClock.uptimeMillis()
        val s = state.source
        val from = state.dragCenter()
        state.source = null
        state.offset = Offset.Zero
        if (s != null && from != null) settle(s.id, from)
    }

    fun begin(from: DragSource, grab: Offset) {
        menuFor = null
        addMenuOpen = false
        state.source = from
        state.grab = grab
        state.offset = Offset.Zero
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun move(id: String, by: Int) {
        val ids = currentIds
        val index = ids.indexOf(id)
        if (index == -1) return
        val to = (index + by).coerceIn(0, ids.lastIndex)
        if (to == index) return
        currentChange(ids.toMutableList().also { it.add(to, it.removeAt(index)) })
    }

    fun add(id: String) {
        if (currentIds.size >= RufoxMenuTiles.MAX_TILES) {
            rowFullNotice = true
            return
        }
        rowFullNotice = false
        currentChange(currentIds + id)
    }

    val removing = target == DropTarget.Remove
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(R.string.rufox_menu_tiles_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val hint =
            when {
                removing -> R.string.rufox_menu_tiles_release_to_remove
                rowFullNotice && !canAdd -> R.string.rufox_menu_tiles_row_full
                else -> R.string.rufox_menu_tiles_hint
            }
        Text(
            text = stringResource(hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (removing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )

        val insertColor = MaterialTheme.colorScheme.primary
        val cells = tileIds.size + if (canAdd) 1 else 0
        Row(
            horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
            modifier =
                Modifier.fillMaxWidth()
                    .zIndex(if (state.source is DragSource.Tile) 1f else 0f)
                    .onGloballyPositioned { state.rowBounds = it.boundsInRoot() }
                    .drawWithContent {
                        drawContent()
                        // Where an item from the list will land.
                        val t = target as? DropTarget.Insert ?: return@drawWithContent
                        if (state.source !is DragSource.Candidate) return@drawWithContent
                        val row = state.rowBounds ?: return@drawWithContent
                        val x =
                            when {
                                tileIds.isEmpty() -> 0f
                                t.index == 0 ->
                                    (state.tileBounds[tileIds.first()]?.left ?: row.left) - row.left - gapPx / 2
                                else ->
                                    (state.tileBounds[tileIds[t.index - 1]]?.right ?: row.left) - row.left + gapPx / 2
                            }
                        val width = 4.dp.toPx()
                        drawRoundRect(
                            color = insertColor,
                            topLeft = Offset((x - width / 2).coerceIn(0f, size.width - width), 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(width / 2),
                        )
                    },
        ) {
            val draggedTile = (state.source as? DragSource.Tile)?.id
            val dragFrom = draggedTile?.let { tileIds.indexOf(it) } ?: -1
            val slotWidth = (draggedTile?.let { state.tileBounds[it]?.width } ?: 0f) + gapPx
            val insert = target as? DropTarget.Insert
            val reordered =
                if (draggedTile != null && insert != null) {
                    (tileIds - draggedTile).toMutableList().also {
                        it.add(insert.index.coerceIn(0, it.size), draggedTile)
                    }
                } else {
                    tileIds
                }
            tileIds.forEachIndexed { index, id ->
                key(id) {
                    val isDragged = draggedTile == id
                    val shiftSlots = if (dragFrom >= 0 && !isDragged) reordered.indexOf(id) - index else 0
                    val shift = remember { Animatable(0f) }
                    LaunchedEffect(shiftSlots, draggedTile) {
                        if (draggedTile == null) shift.snapTo(0f)
                        else shift.animateTo(shiftSlots * slotWidth, slideSpring)
                    }
                    DisposableEffect(id) { onDispose { state.tileBounds.remove(id) } }
                    val replacing =
                        (target as? DropTarget.Replace)?.index == index && state.source is DragSource.Candidate
                    val scale by animateFloatAsState(if (isDragged) DRAGGED_SCALE else 1f, label = "tileScale")
                    val moveLeft = stringResource(R.string.rufox_menu_tiles_move_left)
                    val moveRight = stringResource(R.string.rufox_menu_tiles_move_right)
                    val removeLabel = stringResource(R.string.rufox_menu_tiles_remove)
                    Box(
                        modifier =
                            Modifier.weight(1f)
                                .zIndex(if (isDragged) 1f else 0f)
                                .onGloballyPositioned { state.tileBounds[id] = it.boundsInRoot() }
                                .pointerInput(id) {
                                    detectDragGestures(
                                        onDragStart = { begin(DragSource.Tile(id), it) },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            state.offset += amount
                                        },
                                        onDragEnd = { drop() },
                                        onDragCancel = { cancel() },
                                    )
                                }
                                .graphicsLayer {
                                    val settle = state.settleOffset(id, state.tileBounds[id])
                                    translationX = if (isDragged) state.offset.x else shift.value + settle.x
                                    translationY = if (isDragged) state.offset.y else settle.y
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = if (isDragged && removing) REMOVING_ALPHA else 1f
                                }
                                .semantics {
                                    customActions =
                                        listOfNotNull(
                                            CustomAccessibilityAction(moveLeft) {
                                                    move(id, -1)
                                                    true
                                                }
                                                .takeIf { index > 0 },
                                            CustomAccessibilityAction(moveRight) {
                                                    move(id, 1)
                                                    true
                                                }
                                                .takeIf { index < tileIds.lastIndex },
                                            CustomAccessibilityAction(removeLabel) {
                                                currentChange(currentIds - id)
                                                true
                                            },
                                        )
                                }
                    ) {
                        TileCell(
                            preview = byId[id],
                            position = index,
                            count = cells,
                            highlighted = replacing,
                            danger = isDragged && removing,
                            onClick = { menuFor = id },
                        )
                        DropdownMenu(expanded = menuFor == id, onDismissRequest = { menuFor = null }) {
                            if (index > 0) {
                                DropdownMenuItem(
                                    text = { Text(moveLeft) },
                                    onClick = {
                                        menuFor = null
                                        move(id, -1)
                                    },
                                )
                            }
                            if (index < tileIds.lastIndex) {
                                DropdownMenuItem(
                                    text = { Text(moveRight) },
                                    onClick = {
                                        menuFor = null
                                        move(id, 1)
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(removeLabel, color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuFor = null
                                    currentChange(currentIds - id)
                                },
                            )
                        }
                    }
                }
            }
            if (canAdd) {
                Box(modifier = Modifier.weight(1f)) {
                    TileCell(
                        preview = null,
                        position = tileIds.size,
                        count = cells,
                        highlighted =
                            state.source is DragSource.Candidate &&
                                (target as? DropTarget.Insert)?.index == tileIds.size,
                        danger = false,
                        onClick = { addMenuOpen = candidates.isNotEmpty() },
                    )
                    DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                        candidates.forEach { candidate ->
                            DropdownMenuItem(
                                text = { Text(candidate.item?.title?.text?.value ?: candidate.id) },
                                leadingIcon = { TileIcon(candidate.item) },
                                onClick = {
                                    addMenuOpen = false
                                    add(candidate.id)
                                },
                            )
                        }
                    }
                }
            }
        }

        if (candidates.isNotEmpty()) {
            Text(
                text = stringResource(R.string.rufox_menu_tiles_available),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
            )
            candidates.chunked(CANDIDATES_PER_ROW).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TILE_GAP),
                    modifier = Modifier.fillMaxWidth().padding(bottom = TILE_GAP),
                ) {
                    row.forEach { candidate ->
                        key(candidate.id) {
                            val id = candidate.id
                            val isDragged = state.source == DragSource.Candidate(id)
                            val scale by
                                animateFloatAsState(if (isDragged) DRAGGED_SCALE else 1f, label = "candidateScale")
                            DisposableEffect(id) { onDispose { state.candidateBounds.remove(id) } }
                            CandidateCell(
                                preview = candidate,
                                onClick = {
                                    if (SystemClock.uptimeMillis() - state.dragEndedAt > CLICK_AFTER_DRAG_MS) add(id)
                                },
                                modifier =
                                    Modifier.weight(1f)
                                        .zIndex(if (isDragged) 1f else 0f)
                                        .onGloballyPositioned { state.candidateBounds[id] = it.boundsInRoot() }
                                        .pointerInput(id) {
                                            // A long press first, so a swipe over the list still scrolls the screen.
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { begin(DragSource.Candidate(id), it) },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    state.offset += amount
                                                },
                                                onDragEnd = { drop() },
                                                onDragCancel = { cancel() },
                                            )
                                        }
                                        .graphicsLayer {
                                            val settle = state.settleOffset(id, state.candidateBounds[id])
                                            translationX = if (isDragged) state.offset.x else settle.x
                                            translationY = if (isDragged) state.offset.y else settle.y
                                            scaleX = scale
                                            scaleY = scale
                                        },
                            )
                        }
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

private val TILE_GAP = 4.dp

@Composable
private fun TileCell(
    preview: RufoxTilePreview?,
    position: Int,
    count: Int,
    highlighted: Boolean,
    danger: Boolean,
    onClick: () -> Unit,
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
    val colors = MaterialTheme.colorScheme
    val container by
        animateColorAsState(
            when {
                danger -> colors.errorContainer
                highlighted -> colors.secondaryContainer
                else -> colors.surfaceContainerHighest
            },
            label = "tileColor",
        )
    Surface(
        onClick = onClick,
        shape = shape,
        color = container,
        border = if (highlighted) BorderStroke(2.dp, colors.primary) else null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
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
private fun CandidateCell(preview: RufoxTilePreview, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.heightIn(min = 68.dp).clickable(onClick = onClick),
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
