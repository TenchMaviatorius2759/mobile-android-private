package org.mozilla.fenix.utils

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

private class BottomSheetScrollGuardState {
    var innerScrolled = false
    var accumulatedDownDragPx = 0f
    var sheetDragUnlocked = false

    fun reset() {
        innerScrolled = false
        accumulatedDownDragPx = 0f
        sheetDragUnlocked = false
    }
}

@Composable
internal fun Modifier.rufoxBottomSheetScrollGuard(
    unlockSlop: Dp = DEFAULT_DISMISS_UNLOCK_SLOP,
): Modifier {
    val unlockSlopPx = with(LocalDensity.current) { unlockSlop.toPx() }
    val state = remember { BottomSheetScrollGuardState() }
    val connection =
        remember(unlockSlopPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (available.y < 0f) {
                        state.accumulatedDownDragPx = 0f
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (abs(consumed.y) > SCROLL_EPSILON_PX) {
                        state.innerScrolled = true
                        state.accumulatedDownDragPx = 0f
                    }
                    if (available.y <= 0f) {
                        return Offset.Zero
                    }
                    if (state.innerScrolled || source != NestedScrollSource.UserInput) {
                        return Offset(0f, available.y)
                    }
                    if (!state.sheetDragUnlocked) {
                        state.accumulatedDownDragPx += available.y
                        if (state.accumulatedDownDragPx < unlockSlopPx) {
                            return Offset(0f, available.y)
                        }
                        val excess = state.accumulatedDownDragPx - unlockSlopPx
                        state.sheetDragUnlocked = true
                        return Offset(0f, (available.y - excess).coerceAtLeast(0f))
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (available.y > 0f && (state.innerScrolled || !state.sheetDragUnlocked)) {
                        return Velocity(0f, available.y)
                    }
                    return Velocity.Zero
                }
            }
        }

    return this
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                state.reset()
            }
        }
        .nestedScroll(connection)
}

private val DEFAULT_DISMISS_UNLOCK_SLOP = 44.dp
private const val SCROLL_EPSILON_PX = 0.5f
