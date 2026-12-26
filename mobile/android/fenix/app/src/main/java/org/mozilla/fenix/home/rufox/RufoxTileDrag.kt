package org.mozilla.fenix.home.rufox

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.composed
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
import kotlin.math.abs
import org.mozilla.fenix.utils.RufoxMotion

private const val DRAGGED_SCALE = 1.06f
private const val MERGE_TARGET_SCALE = 1.09f
private const val SHORTCUT_MERGE_X_RATIO = 0.34f
private const val SHORTCUT_MERGE_Y_RATIO = 0.36f
private const val FOLDER_MERGE_X_RATIO = 0.42f
private const val FOLDER_MERGE_Y_RATIO = 0.42f
private const val MERGE_LOCK_HYSTERESIS_RATIO = 0.48f

internal class TileDragState {
    var dragged by mutableStateOf<String?>(null)
        private set

    var offset by mutableStateOf(Offset.Zero)
        private set

    var mergeTarget by mutableStateOf<String?>(null)
        private set

    internal val bounds = mutableMapOf<String, Rect>()
    private var slots: List<Rect> = emptyList()

    fun start(key: String, order: List<String>) {
        slots = order.map { bounds[it] ?: Rect.Zero }
        dragged = key
        offset = Offset.Zero
        mergeTarget = null
    }

    fun dragBy(
        delta: Offset,
        from: Int,
        order: List<String>,
        canMerge: (draggedKey: String, targetKey: String) -> Boolean,
    ): DragUpdate {
        offset += delta
        val draggedKey = dragged ?: return DragUpdate.None
        val slot = slots.getOrNull(from) ?: return DragUpdate.None
        val center = slot.center + offset
        val to = slots.indexOfFirst { it.contains(center) }
        if (to < 0 || to == from) {
            mergeTarget = null
            return DragUpdate.None
        }

        val targetKey = order.getOrNull(to)
        if (targetKey != null && canMerge(draggedKey, targetKey)) {
            val targetRect = slots[to]
            val dx = center.x - targetRect.center.x
            val dy = center.y - targetRect.center.y
            val isFolderTarget = targetKey.startsWith("f:")
            val lockedOnTarget = mergeTarget == targetKey
            val xRatio =
                when {
                    lockedOnTarget -> MERGE_LOCK_HYSTERESIS_RATIO
                    isFolderTarget -> FOLDER_MERGE_X_RATIO
                    else -> SHORTCUT_MERGE_X_RATIO
                }
            val yRatio =
                when {
                    lockedOnTarget -> MERGE_LOCK_HYSTERESIS_RATIO
                    isFolderTarget -> FOLDER_MERGE_Y_RATIO
                    else -> SHORTCUT_MERGE_Y_RATIO
                }
            val inCenter =
                abs(dx) <= targetRect.width * xRatio &&
                    abs(dy) <= targetRect.height * yRatio
            if (inCenter) {
                val changed = mergeTarget != targetKey
                mergeTarget = targetKey
                return if (changed) DragUpdate.MergeHover(targetKey) else DragUpdate.None
            }

            if (isFolderTarget) {
                val rowTol = targetRect.height * 0.5f
                val hasBeyondRight =
                    slots.any {
                        abs(it.center.y - targetRect.center.y) < rowTol &&
                            it.center.x > targetRect.center.x + targetRect.width * 0.5f
                    }
                val hasBeyondLeft =
                    slots.any {
                        abs(it.center.y - targetRect.center.y) < rowTol &&
                            it.center.x < targetRect.center.x - targetRect.width * 0.5f
                    }
                val hasBeyondTop =
                    slots.any { it.center.y < targetRect.center.y - targetRect.height * 0.5f }
                val overshotOuterEdge =
                    (dx > 0f && !hasBeyondRight) ||
                        (dx < 0f && !hasBeyondLeft) ||
                        (dy < 0f && !hasBeyondTop)
                if (overshotOuterEdge) {
                    val changed = mergeTarget != targetKey
                    mergeTarget = targetKey
                    return if (changed) DragUpdate.MergeHover(targetKey) else DragUpdate.None
                }
            }

            val approachingX =
                (slot.center.x < targetRect.center.x && dx < 0f) ||
                    (slot.center.x > targetRect.center.x && dx > 0f)
            val approachingY =
                (slot.center.y < targetRect.center.y && dy < 0f) ||
                    (slot.center.y > targetRect.center.y && dy > 0f)
            if (approachingX || approachingY) {
                if (!lockedOnTarget) {
                    mergeTarget = null
                }
                return DragUpdate.None
            }
        }

        mergeTarget = null
        offset += slot.topLeft - slots[to].topLeft
        return DragUpdate.Move(to)
    }

    fun end() {
        dragged = null
        offset = Offset.Zero
        mergeTarget = null
        slots = emptyList()
    }

    sealed interface DragUpdate {
        data object None : DragUpdate
        data class Move(val to: Int) : DragUpdate
        data class MergeHover(val targetKey: String) : DragUpdate
    }
}

internal fun Modifier.draggableTile(key: String, state: TileDragState): Modifier = composed {
    val isDragged = state.dragged == key
    val isMergeTarget = state.mergeTarget == key
    val targetScale =
        when {
            isDragged -> DRAGGED_SCALE
            isMergeTarget -> MERGE_TARGET_SCALE
            else -> 1f
        }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = RufoxMotion.fastSpatial(),
        label = "tileDragScale",
    )
    this
        .onGloballyPositioned { state.bounds[key] = it.boundsInRoot() }
        .zIndex(if (isDragged) 2f else if (isMergeTarget) 1f else 0f)
        .graphicsLayer {
            if (isDragged) {
                translationX = state.offset.x
                translationY = state.offset.y
            }
            scaleX = scale
            scaleY = scale
        }
}

@Composable
internal fun Modifier.tileGestures(
    key: String,
    state: TileDragState,
    order: () -> List<String>,
    canMerge: (draggedKey: String, targetKey: String) -> Boolean = { _, _ -> false },
    onMove: (from: Int, to: Int) -> Unit,
    onMerge: (draggedKey: String, targetKey: String) -> Unit = { _, _ -> },
    onDrop: () -> Unit,
    onTap: () -> Unit,
    onMenu: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val currentOrder by rememberUpdatedState(order)
    val currentCanMerge by rememberUpdatedState(canMerge)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnMerge by rememberUpdatedState(onMerge)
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
            down.consume()
            val longPress = awaitLongPressOrCancellation(down.id)
            if (longPress == null) {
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
                val orderNow = currentOrder()
                val from = orderNow.indexOf(key)
                when (val update = state.dragBy(delta, from, orderNow, currentCanMerge)) {
                    is TileDragState.DragUpdate.Move -> {
                        currentOnMove(from, update.to)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    is TileDragState.DragUpdate.MergeHover -> {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    TileDragState.DragUpdate.None -> Unit
                }
            }
            val mergeTarget = state.mergeTarget
            if (travelled < touchSlop) {
                state.end()
                if (finished) currentOnMenu()
            } else if (finished && mergeTarget != null) {
                state.end()
                currentOnMerge(key, mergeTarget)
            } else {
                currentOnDrop()
                state.end()
            }
        }
    }
}
