/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.menu.ui.customize

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/** Key of the "Hidden sections" heading in the list of things that move while a section is dragged. */
internal const val HIDDEN_HEADER_KEY = "mozac.customize.hidden_sections_header"

private const val DRAGGED_SCALE = 1.03f

/**
 * The order of the menu sections while one of them is dragged.
 *
 * The screen is one list: the shown sections, the "Hidden sections" heading, then the hidden sections. Dropping a
 * section below the heading hides it, dropping it above shows it.
 */
internal class SectionDragState {
    /** Where every section and the heading were laid out, before any drag offset. */
    val bounds = mutableStateMapOf<String, Rect>()

    /** The id of the section being dragged, or `null`. */
    var dragged by mutableStateOf<String?>(null)

    /** How far the dragged section was moved, in pixels. */
    var offsetY by mutableFloatStateOf(0f)

    /** The final position of the dragged section among the other [keys], if it were dropped now. */
    fun targetIndex(keys: List<String>): Int? {
        val id = dragged ?: return null
        val start = bounds[id] ?: return null
        val y = start.center.y + offsetY
        return keys.filter { it != id }.count { key -> bounds[key]?.let { anchorY(key, it) < y } == true }
    }

    // A section dropped anywhere under the top of the heading becomes hidden.
    private fun anchorY(key: String, rect: Rect) = if (key == HIDDEN_HEADER_KEY) rect.top else rect.center.y

    /** [keys] in the order they would have if the dragged section were dropped now. */
    fun reordered(keys: List<String>): List<String> {
        val id = dragged ?: return keys
        val target = targetIndex(keys) ?: return keys
        return keys.filter { it != id }.toMutableList().also { it.add(target.coerceIn(0, it.size), id) }
    }

    /** How many slots [key] moves to make room for the dragged section: -1, 0 or 1. */
    fun slotShift(key: String, keys: List<String>): Int {
        val id = dragged ?: return 0
        if (key == id) return 0
        val from = keys.indexOf(key)
        val to = reordered(keys).indexOf(key)
        return if (from == -1 || to == -1) 0 else to - from
    }
}

/**
 * Lays out one element of the reorderable list: records its bounds, follows the finger while it is dragged and
 * slides out of the way while another element is dragged past it.
 *
 * @param key The id of this element in [keys].
 * @param keys Every element of the list, in their current order.
 * @param state The [SectionDragState] shared by the list.
 * @param gap The space between two elements of the list.
 */
@Composable
internal fun Modifier.reorderable(key: String, keys: List<String>, state: SectionDragState, gap: Dp): Modifier {
    val isDragged = state.dragged == key
    val draggedHeight = state.dragged?.let { state.bounds[it]?.height } ?: 0f
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val target = state.slotShift(key, keys) * (draggedHeight + gapPx)

    val shift = remember { Animatable(0f) }
    LaunchedEffect(target, state.dragged) {
        if (state.dragged == null) shift.snapTo(0f) else shift.animateTo(target)
    }

    return this
        .onGloballyPositioned { state.bounds[key] = it.boundsInRoot() }
        .zIndex(if (isDragged) 1f else 0f)
        .graphicsLayer {
            translationY = if (isDragged) state.offsetY else shift.value
            val scale = if (isDragged) DRAGGED_SCALE else 1f
            scaleX = scale
            scaleY = scale
        }
}

/**
 * Starts dragging the section [key] right away (for its drag handle) or after a long press (for the whole section).
 *
 * @param key The id of the section.
 * @param state The [SectionDragState] shared by the list.
 * @param afterLongPress Whether the drag starts after a long press.
 * @param onDrop Called when the finger is lifted, while [SectionDragState.dragged] is still set.
 */
@Composable
internal fun Modifier.dragSection(
    key: String,
    state: SectionDragState,
    afterLongPress: Boolean,
    onDrop: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentOnDrop by rememberUpdatedState(onDrop)
    return pointerInput(key, afterLongPress) {
        val onStart: (Offset) -> Unit = {
            state.dragged = key
            state.offsetY = 0f
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val onDrag: (PointerInputChange, Offset) -> Unit = { change, amount ->
            change.consume()
            state.offsetY += amount.y
        }
        val onEnd: () -> Unit = {
            currentOnDrop()
            state.dragged = null
            state.offsetY = 0f
        }
        val onCancel: () -> Unit = {
            state.dragged = null
            state.offsetY = 0f
        }
        if (afterLongPress) {
            detectDragGesturesAfterLongPress(
                onDragStart = onStart,
                onDragEnd = onEnd,
                onDragCancel = onCancel,
                onDrag = onDrag,
            )
        } else {
            detectDragGestures(onDragStart = onStart, onDragEnd = onEnd, onDragCancel = onCancel, onDrag = onDrag)
        }
    }
}
