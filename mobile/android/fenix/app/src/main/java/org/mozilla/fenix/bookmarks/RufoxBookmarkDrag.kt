package org.mozilla.fenix.bookmarks

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal sealed interface BookmarkDropTarget {
    data class InsertAt(val visualIndex: Int) : BookmarkDropTarget
    data class IntoFolder(val folderGuid: String) : BookmarkDropTarget
}

internal class BookmarkDragState(val listState: LazyListState) {
    var draggedGuid by mutableStateOf<String?>(null)
        private set

    var draggedOffsetY by mutableFloatStateOf(0f)
        private set

    var pointerYInViewport by mutableFloatStateOf(Float.NaN)
        private set

    var dropTarget by mutableStateOf<BookmarkDropTarget?>(null)
        private set

    private var initialItemTop = 0f

    fun start(guid: String, pointerOffsetInItemY: Float, initialOffsetY: Float = 0f) {
        val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == guid }
        initialItemTop = itemInfo?.offset?.toFloat() ?: 0f
        draggedGuid = guid
        draggedOffsetY = initialOffsetY
        pointerYInViewport = initialItemTop + pointerOffsetInItemY
        dropTarget = null
    }

    fun updateBy(
        deltaY: Float,
        editableItems: List<BookmarkItem>,
    ): Boolean {
        val activeGuid = draggedGuid ?: return false
        draggedOffsetY += deltaY
        pointerYInViewport += deltaY
        val nextTarget = computeTarget(activeGuid, pointerYInViewport, editableItems)
        val changed = nextTarget != dropTarget
        dropTarget = nextTarget
        return changed
    }

    fun updateAfterScroll(
        scrolledBy: Float,
        editableItems: List<BookmarkItem>,
    ) {
        val activeGuid = draggedGuid ?: return
        draggedOffsetY += scrolledBy
        dropTarget = computeTarget(activeGuid, pointerYInViewport, editableItems)
    }

    fun finish(): BookmarkDropTarget? {
        val result = dropTarget
        draggedGuid = null
        draggedOffsetY = 0f
        pointerYInViewport = Float.NaN
        dropTarget = null
        return result
    }

    private fun computeTarget(
        activeGuid: String,
        y: Float,
        editableItems: List<BookmarkItem>,
    ): BookmarkDropTarget? {
        if (editableItems.isEmpty() || y.isNaN()) return null
        val indexByGuid = editableItems.withIndex().associate { (index, item) -> item.guid to index }
        val fromIndex = indexByGuid[activeGuid] ?: return null
        val visibleEditable =
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                val guid = info.key as? String ?: return@mapNotNull null
                val editableIndex = indexByGuid[guid] ?: return@mapNotNull null
                Triple(info, editableIndex, editableItems[editableIndex])
            }
        if (visibleEditable.isEmpty()) return null

        fun nonNoOpInsert(visualIndex: Int): BookmarkDropTarget? =
            if (visualIndex == fromIndex || visualIndex == fromIndex + 1) {
                null
            } else {
                BookmarkDropTarget.InsertAt(visualIndex)
            }

        val first = visibleEditable.first()
        if (y < first.first.offset) {
            return nonNoOpInsert(first.second)
        }

        val last = visibleEditable.last()
        if (y > last.first.offset + last.first.size) {
            return nonNoOpInsert(last.second + 1)
        }

        val hovered =
            visibleEditable.firstOrNull { (info, _, _) ->
                y >= info.offset && y <= info.offset + info.size
            } ?: visibleEditable.minByOrNull { (info, _, _) ->
                kotlin.math.abs(y - (info.offset + info.size / 2f))
            } ?: return null

        val (info, editableIndex, item) = hovered
        val height = info.size.coerceAtLeast(1).toFloat()
        val fraction = ((y - info.offset) / height).coerceIn(0f, 1f)

        return if (item is BookmarkItem.Folder && item.guid != activeGuid) {
            when {
                fraction < FOLDER_EDGE_ZONE -> nonNoOpInsert(editableIndex)
                fraction > 1f - FOLDER_EDGE_ZONE -> nonNoOpInsert(editableIndex + 1)
                else -> BookmarkDropTarget.IntoFolder(item.guid)
            }
        } else {
            if (fraction < 0.5f) {
                nonNoOpInsert(editableIndex)
            } else {
                nonNoOpInsert(editableIndex + 1)
            }
        }
    }

    private companion object {
        const val FOLDER_EDGE_ZONE = 0.25f
    }
}

@Composable
internal fun BookmarkDragAutoScroll(
    dragState: BookmarkDragState,
    editableItems: List<BookmarkItem>,
) {
    val edgePx = with(LocalDensity.current) { AUTO_SCROLL_EDGE_DP.dp.toPx() }
    val maxSpeedPx = with(LocalDensity.current) { AUTO_SCROLL_STEP_DP.dp.toPx() }
    val currentItems by rememberUpdatedState(editableItems)

    LaunchedEffect(dragState.draggedGuid) {
        while (dragState.draggedGuid != null) {
            val y = dragState.pointerYInViewport
            val layoutInfo = dragState.listState.layoutInfo
            val start = layoutInfo.viewportStartOffset.toFloat()
            val end = layoutInfo.viewportEndOffset.toFloat()
            val scrollDelta =
                when {
                    y.isNaN() -> 0f
                    y < start + edgePx -> {
                        val factor = ((start + edgePx - y) / edgePx).coerceIn(0f, 1f)
                        -maxSpeedPx * factor
                    }
                    y > end - edgePx -> {
                        val factor = ((y - (end - edgePx)) / edgePx).coerceIn(0f, 1f)
                        maxSpeedPx * factor
                    }
                    else -> 0f
                }
            if (scrollDelta != 0f) {
                val consumed = dragState.listState.scrollBy(scrollDelta)
                if (consumed != 0f) {
                    dragState.updateAfterScroll(consumed, currentItems)
                }
            }
            delay(16L)
        }
    }
}

@Composable
internal fun Modifier.bookmarkRowDragGestures(
    guid: String,
    enabled: Boolean,
    dragState: BookmarkDragState,
    editableItems: () -> List<BookmarkItem>,
    onTap: () -> Unit,
    onLongClick: () -> Unit,
    onReorder: (guid: String, toIndex: Int) -> Unit,
    onDropIntoFolder: (guid: String, folderGuid: String) -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val currentEnabled by rememberUpdatedState(enabled)
    val currentItems by rememberUpdatedState(editableItems)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnReorder by rememberUpdatedState(onReorder)
    val currentOnDropIntoFolder by rememberUpdatedState(onDropIntoFolder)

    return semantics {
        onClick {
            currentOnTap()
            true
        }
        onLongClick {
            currentOnLongClick()
            true
        }
    }.pointerInput(guid) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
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
            if (!currentEnabled) {
                currentOnLongClick()
                return@awaitEachGesture
            }

            var startedDrag = false
            var travelled = 0f
            var totalDy = 0f
            try {
                val finished = drag(longPress.id) { change ->
                    val delta = change.positionChange()
                    travelled += delta.getDistance()
                    totalDy += delta.y
                    if (!startedDrag && travelled >= touchSlop) {
                        startedDrag = true
                        dragState.start(
                            guid = guid,
                            pointerOffsetInItemY = longPress.position.y + totalDy,
                            initialOffsetY = totalDy,
                        )
                        change.consume()
                        if (dragState.updateBy(0f, currentItems())) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    } else if (startedDrag) {
                        change.consume()
                        if (dragState.updateBy(delta.y, currentItems())) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                }

                if (!startedDrag) {
                    if (finished) {
                        currentOnLongClick()
                    }
                } else {
                    val target = dragState.finish()
                    if (finished && target != null) {
                        val items = currentItems()
                        val fromIndex = items.indexOfFirst { it.guid == guid }
                        when (target) {
                            is BookmarkDropTarget.IntoFolder -> {
                                if (target.folderGuid != guid) {
                                    currentOnDropIntoFolder(guid, target.folderGuid)
                                }
                            }
                            is BookmarkDropTarget.InsertAt -> {
                                if (fromIndex >= 0) {
                                    val adjusted =
                                        if (target.visualIndex > fromIndex) {
                                            (target.visualIndex - 1).coerceIn(0, items.lastIndex)
                                        } else {
                                            target.visualIndex.coerceIn(0, items.lastIndex)
                                        }
                                    if (adjusted != fromIndex) {
                                        currentOnReorder(guid, adjusted)
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                if (startedDrag && dragState.draggedGuid == guid) {
                    dragState.finish()
                }
            }
        }
    }
}

@Composable
internal fun BookmarkInsertionLine(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).height(INSERTION_LINE_CONTAINER_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(INSERTION_DOT_SIZE).clip(CircleShape).background(accent),
        )
        Box(
            modifier =
                Modifier.weight(1f)
                    .height(INSERTION_BAR_HEIGHT)
                    .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                    .background(accent),
        )
    }
}

private const val AUTO_SCROLL_EDGE_DP = 56
private const val AUTO_SCROLL_STEP_DP = 14
private val INSERTION_LINE_CONTAINER_HEIGHT = 8.dp
private val INSERTION_DOT_SIZE = 8.dp
private val INSERTION_BAR_HEIGHT = 3.dp
