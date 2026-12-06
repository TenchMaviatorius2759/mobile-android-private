/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex

private const val DRAGGED_SCALE = 1.1f

/**
 * Rufox: dragging tiles of a grid into a new order. The grid's slots don't move while a tile is
 * dragged, so they're taken once at the start, and the tile jumps between them as the finger
 * crosses into another slot.
 */
internal class TileDragState {
    /** The tile being dragged, or null. */
    var dragged by mutableStateOf<Long?>(null)
        private set

    /** How far the dragged tile is drawn from its current slot. */
    var offset by mutableStateOf(Offset.Zero)
        private set

    internal val bounds = mutableMapOf<Long, Rect>()
    private var slots: List<Rect> = emptyList()

    fun start(key: Long, order: List<Long>) {
        slots = order.map { bounds[it] ?: Rect.Zero }
        dragged = key
        offset = Offset.Zero
    }

    /** Moves the tile in slot [from] by [delta]. Returns the slot it now belongs in, if it changed. */
    fun dragBy(delta: Offset, from: Int): Int? {
        offset += delta
        val slot = slots.getOrNull(from) ?: return null
        val center = slot.center + offset
        val to = slots.indexOfFirst { it.contains(center) }
        if (to < 0 || to == from) return null
        offset += slot.topLeft - slots[to].topLeft
        return to
    }

    fun end() {
        dragged = null
        offset = Offset.Zero
        slots = emptyList()
    }
}

/** Places the tile [key]: remembers its slot and draws it under the finger while it's dragged. */
internal fun Modifier.draggableTile(key: Long, state: TileDragState): Modifier {
    val isDragged = state.dragged == key
    return this
        .onGloballyPositioned { state.bounds[key] = it.boundsInRoot() }
        .zIndex(if (isDragged) 1f else 0f)
        .graphicsLayer {
            if (isDragged) {
                translationX = state.offset.x
                translationY = state.offset.y
                scaleX = DRAGGED_SCALE
                scaleY = DRAGGED_SCALE
            }
        }
}

/**
 * Taps, long presses and drags on the tile [key]. A tap calls [onTap]. A long press and release
 * calls [onMenu]. A long press and move drags the tile: [onMove] is called each time it crosses into
 * another slot, [onDrop] when it's let go.
 *
 * @param order Keys of the tiles in their current order.
 */
@Composable
internal fun Modifier.tileGestures(
    key: Long,
    state: TileDragState,
    order: () -> List<Long>,
    onMove: (from: Int, to: Int) -> Unit,
    onDrop: () -> Unit,
    onTap: () -> Unit,
    onMenu: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val currentOrder by rememberUpdatedState(order)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnMenu by rememberUpdatedState(onMenu)

    return semantics {
        onClick {
            currentOnTap()
            true
        }
        onLongClick {
            currentOnMenu()
            true
        }
    }.pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val longPress = awaitLongPressOrCancellation(down.id)
            if (longPress == null) {
                // Released before the long press: a tap, unless a scroll took the touch.
                val up = currentEvent.changes.firstOrNull { it.id == down.id }
                if (up != null && up.changedToUp() && !up.isConsumed) {
                    up.consume()
                    currentOnTap()
                }
                return@awaitEachGesture
            }

            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            state.start(key, currentOrder())
            var travelled = 0f
            val finished = drag(longPress.id) { change ->
                val delta = change.positionChange()
                change.consume()
                travelled += delta.getDistance()
                val from = currentOrder().indexOf(key)
                state.dragBy(delta, from)?.let { to ->
                    currentOnMove(from, to)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            if (travelled < touchSlop) {
                state.end()
                if (finished) currentOnMenu()
            } else {
                currentOnDrop()
                state.end()
            }
        }
    }
}
