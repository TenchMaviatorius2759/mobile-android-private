/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.menu.ui.customize

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex

/** Key of the "Hidden sections" heading in the list of things that move while a section is dragged. */
internal const val HIDDEN_HEADER_KEY = "mozac.customize.hidden_sections_header"

private const val DRAGGED_SCALE = 1.03f

// Between Spring.StiffnessMedium and StiffnessHigh: neighbours make room quickly, without a jump.
private const val SLIDE_STIFFNESS = 3000f
private val slideSpring = spring<Float>(dampingRatio = 0.85f, stiffness = SLIDE_STIFFNESS)
private val settleSpring = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
private const val PICK_UP_MS = 220L
private val scaleSpring = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)

/**
 * The order of the menu sections while one of them is dragged.
 *
 * The screen is one list: the shown sections, the "Hidden sections" heading, then the hidden sections. Dropping a
 * section below the heading hides it, dropping it above shows it.
 */
internal class SectionDragState {
    /** Where every section and the heading were laid out, before any drag offset. */
    val bounds = mutableStateMapOf<String, Rect>()

    /** Where the drag handle of every section was laid out. */
    val handleBounds = mutableMapOf<String, Rect>()

    /** The id of the section being dragged, or `null`. */
    var dragged by mutableStateOf<String?>(null)

    /** How far the dragged section was moved, in pixels, the scrolling done meanwhile included. */
    var offsetY by mutableFloatStateOf(0f)

    /** Where the scrolling list is on screen, for scrolling it while a section is dragged to its edge. */
    var viewport: Rect? = null

    /** Where the finger is, in the root, or `null` while nothing is dragged. */
    var fingerY by mutableStateOf<Float?>(null)

    /** Height of the "Hidden sections" title, the top part of [HIDDEN_HEADER_KEY]. Nothing is dropped onto it. */
    var headerTitleHeight = 0f

    /**
     * Where the dragged section goes among the others if dropped now, or `null` before the first move. Updated by
     * [updateTarget].
     */
    var target by mutableStateOf<Int?>(null)

    // A dropped section glides from where the finger let it go to its place in the new order.
    private val settleFrom = mutableStateMapOf<String, Float>()
    private val settleProgress = mutableStateMapOf<String, Float>()

    /** How far to scroll the list in one frame: negative upwards, 0 when the finger is away from its edges. */
    fun autoScrollStep(edge: Float, maxStep: Float): Float {
        val view = viewport ?: return 0f
        val y = fingerY ?: return 0f
        return when {
            y < view.top + edge -> -maxStep * ((view.top + edge - y) / edge).coerceIn(0f, 1f)
            y > view.bottom - edge -> maxStep * ((y - view.bottom + edge) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }

    /** Starts gliding the dragged section to its place. Call before [dragged] is cleared. */
    fun startSettle(): String? {
        val id = dragged ?: return null
        val start = bounds[id] ?: return null
        settleFrom[id] = start.top + offsetY
        settleProgress[id] = 1f
        return id
    }

    /** Moves the settle of [key] on: 1 is where the finger let go, 0 is its place. */
    fun updateSettle(key: String, progress: Float) {
        if (progress <= 0f) {
            settleFrom.remove(key)
            settleProgress.remove(key)
        } else {
            settleProgress[key] = progress
        }
    }

    /** Whether [key] is gliding to its place. */
    fun isSettling(key: String) = key in settleFrom

    /** How far [key] is still drawn from its place while it glides there. */
    fun settleOffset(key: String): Float {
        val from = settleFrom[key] ?: return 0f
        val top = bounds[key]?.top ?: return 0f
        return (from - top) * (settleProgress[key] ?: 0f)
    }

    /**
     * Moves [target] after the finger.
     *
     * The sections are laid out as they are drawn now: the dragged one is taken out, a gap of its height is left at
     * [target] and the rest close up around it. The finger moves the gap one section at a time: up once it is above the
     * middle of the section over the gap, down once it is below the middle of the section under it. So the place
     * follows the finger and doesn't flicker on a border, and a gap between two sections is always a place to drop.
     *
     * The "Hidden sections" title is a dead zone: over it the place doesn't change, and the gap only moves past it when
     * the finger has left it on the other side.
     *
     * @param keys Every element of the list, in their current order.
     * @param gapPx The space between two sections.
     * @param canHide Whether the dragged section may go below the "Hidden sections" heading.
     */
    fun updateTarget(keys: List<String>, gapPx: Float, canHide: Boolean) {
        val id = dragged ?: return
        val y = fingerY ?: return
        val draggedBounds = bounds[id] ?: return
        val draggedIndex = keys.indexOf(id).takeIf { it != -1 } ?: return
        val room = draggedBounds.height + gapPx
        // Where the others are with the dragged section taken out of the list.
        val others =
            keys
                .filter { it != id }
                .map { key ->
                    val box = bounds[key] ?: return
                    if (keys.indexOf(key) > draggedIndex) box.translate(0f, -room) else box
                }
        val otherKeys = keys.filter { it != id }
        val header = otherKeys.indexOf(HIDDEN_HEADER_KEY)
        val last = if (canHide || header == -1) otherKeys.size else header

        // Above the gap the others are where they would be; below it they are pushed down by its height.
        fun upThreshold(i: Int) = if (i == header) others[i].top else others[i].center.y

        fun downThreshold(i: Int) = room + if (i == header) others[i].top + headerTitleHeight else others[i].center.y

        var t = (target ?: draggedIndex).coerceIn(0, last)
        val start = t
        while (t > 0 && y < upThreshold(t - 1)) t--
        if (t == start) {
            while (t < last && y > downThreshold(t)) t++
        }
        target = t
    }

    /** [keys] in the order they would have if the dragged section were dropped now. */
    fun reordered(keys: List<String>): List<String> {
        val id = dragged ?: return keys
        val t = target ?: return keys
        return keys.filter { it != id }.toMutableList().also { it.add(t.coerceIn(0, it.size), id) }
    }
}

/**
 * Lays out one element of the reorderable list: records its bounds, follows the finger while it is dragged and slides
 * out of the way while another element is dragged past it.
 *
 * @param key The id of this element in [keys].
 * @param keys Every element of the list, in their current order.
 * @param preview Every element of the list, in the order they would have if dropped now.
 * @param state The [SectionDragState] shared by the list.
 * @param gap The space between two elements of the list.
 */
@Composable
internal fun Modifier.reorderable(
    key: String,
    keys: List<String>,
    preview: List<String>,
    state: SectionDragState,
    gap: Dp,
): Modifier {
    val isDragged = state.dragged == key
    val draggedHeight = state.dragged?.let { state.bounds[it]?.height } ?: 0f
    val gapPx = with(LocalDensity.current) { gap.toPx() }
    val from = keys.indexOf(key)
    val to = preview.indexOf(key)
    val slots = if (isDragged || from == -1 || to == -1) 0 else to - from
    val target = slots * (draggedHeight + gapPx)

    val shift = remember { Animatable(0f) }
    LaunchedEffect(target, state.dragged) {
        if (state.dragged == null) shift.snapTo(0f) else shift.animateTo(target, slideSpring)
    }
    val settling = state.isSettling(key)
    LaunchedEffect(settling) {
        if (settling) animate(1f, 0f, animationSpec = settleSpring) { value, _ -> state.updateSettle(key, value) }
    }
    val scale by animateFloatAsState(if (isDragged) DRAGGED_SCALE else 1f, animationSpec = scaleSpring, label = "scale")

    return this.onGloballyPositioned { state.bounds[key] = it.boundsInRoot() }
        .zIndex(if (isDragged || settling) 1f else 0f)
        .graphicsLayer {
            translationY =
                when {
                    isDragged -> state.offsetY
                    settling -> state.settleOffset(key)
                    else -> shift.value
                }
            scaleX = scale
            scaleY = scale
        }
}

/**
 * Waits for the finger to rest on the section for [PICK_UP_MS], shorter than a system long press so picking a section
 * up doesn't feel sluggish. Returns null if the finger moved first, so the list scrolls instead, or was lifted.
 */
private suspend fun AwaitPointerEventScope.awaitShortPress(down: PointerInputChange): PointerInputChange? {
    var current = down
    val interrupted =
        withTimeoutOrNull(PICK_UP_MS) {
            var moved = false
            while (!moved) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change != null) current = change
                moved =
                    change == null ||
                        !change.pressed ||
                        change.isConsumed ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            }
            true
        }
    return current.takeIf { interrupted == null }
}

/** Records where the drag handle of the section [key] is, so a touch there starts a drag at once. */
internal fun Modifier.sectionHandle(key: String, state: SectionDragState): Modifier = onGloballyPositioned {
    state.handleBounds[key] = it.boundsInRoot()
}

private sealed interface HandlePress {
    data class Drag(val change: PointerInputChange) : HandlePress

    data object Cancelled : HandlePress
}

/**
 * Drags the section [key]: right away when the touch starts on its handle, after a long press anywhere else on it.
 *
 * One detector handles both. Two nested ones (on the section and on its handle) both moved the section during one drag,
 * so it travelled twice as far as the finger and ended up at the bottom or among the hidden sections.
 *
 * @param key The id of the section.
 * @param state The [SectionDragState] shared by the list.
 * @param onDrop Called when the finger is lifted, while [SectionDragState.dragged] is still set.
 * @param onHandleLongPress Opens the section actions if the handle is held without dragging.
 */
@Composable
internal fun Modifier.dragSection(
    key: String,
    state: SectionDragState,
    onDrop: () -> Unit,
    onHandleLongPress: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentOnHandleLongPress by rememberUpdatedState(onHandleLongPress)
    return pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val section = state.bounds[key]
            val onHandle = section != null && state.handleBounds[key]?.contains(section.topLeft + down.position) == true
            val start =
                if (onHandle) {
                    when (
                        val press =
                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                                    ?.let { HandlePress.Drag(it) } ?: HandlePress.Cancelled
                            }
                    ) {
                        null -> {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnHandleLongPress()
                            null
                        }
                        HandlePress.Cancelled -> null
                        is HandlePress.Drag -> press.change
                    }
                } else {
                    awaitShortPress(down)
                } ?: return@awaitEachGesture

            state.target = null
            state.dragged = key
            state.offsetY = 0f
            state.fingerY = (state.bounds[key]?.top ?: 0f) + start.position.y
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val dropped =
                verticalDrag(start.id) { change ->
                    state.offsetY += change.positionChange().y
                    state.fingerY = (state.bounds[key]?.top ?: 0f) + change.position.y
                    change.consume()
                }
            state.startSettle()
            if (dropped) currentOnDrop()
            state.dragged = null
            state.target = null
            state.offsetY = 0f
            state.fingerY = null
        }
    }
}
