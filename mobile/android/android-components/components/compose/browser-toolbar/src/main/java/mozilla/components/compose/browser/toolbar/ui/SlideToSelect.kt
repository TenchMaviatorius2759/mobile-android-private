/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.browser.toolbar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem.BrowserToolbarMenuButton
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarMenuItem
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.base.menu.CustomPlacementPopupVerticalContent
import mozilla.components.compose.base.menu.CustomPlacementPopup

/**
 * Rufox: choosing a menu item without lifting the finger. The menu opens on a long press; sliding
 * the finger over it highlights an item, with a light tick each time the highlight moves, and
 * lifting the finger picks the highlighted item. Lifting it anywhere else keeps the menu open for
 * an ordinary tap.
 *
 * The menu is a popup in its own window, which doesn't see a touch that started on the button, so
 * both sides compare positions on the screen.
 */
internal class SlideSelection {
    /** Whether the finger that opened the menu is still down. */
    var active by mutableStateOf(false)

    private var pointer by mutableStateOf<Offset?>(null)
    private val items = mutableStateMapOf<Int, Rect>()

    /** The item under the finger, if any. */
    val highlighted: Int?
        get() = pointer?.let { finger -> items.entries.firstOrNull { it.value.contains(finger) }?.key }

    internal fun move(screenPosition: Offset) {
        pointer = screenPosition
    }

    internal fun release(): Int? {
        val picked = highlighted
        active = false
        pointer = null
        return picked
    }

    internal fun place(index: Int, bounds: Rect) {
        items[index] = bounds
    }

    internal fun clear() {
        active = false
        pointer = null
        items.clear()
    }
}

/**
 * Follows the finger on the button that opened the menu, without taking the touch from it. When
 * the finger is lifted over an item, [onPick] is called with that item's index.
 */
@Composable
internal fun Modifier.slideSelectSource(selection: SlideSelection, onPick: (Int) -> Unit): Modifier {
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val currentOnPick by rememberUpdatedState(onPick)
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .pointerInput(selection) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (!selection.active) continue
                    val change = event.changes.firstOrNull() ?: continue
                    val layout = coordinates[0]?.takeIf { it.isAttached } ?: continue
                    if (change.pressed) {
                        selection.move(layout.localToScreen(change.position))
                    } else {
                        selection.release()?.let { currentOnPick(it) }
                    }
                }
            }
        }
}

/** Marks the menu item [index] as a target, highlighted while the finger is over it. */
internal fun Modifier.slideSelectTarget(selection: SlideSelection, index: Int, highlight: Color): Modifier =
    this
        .onGloballyPositioned { layout ->
            val size = Size(layout.size.width.toFloat(), layout.size.height.toFloat())
            selection.place(index, Rect(layout.localToScreen(Offset.Zero), size))
        }
        .drawWithContent {
            drawContent()
            if (selection.highlighted == index) drawRect(highlight)
        }

/**
 * The popup menu of a toolbar button. With [selection], its items can also be picked by sliding
 * the finger that opened it.
 */
@Composable
internal fun ToolbarMenuPopup(
    isVisible: Boolean,
    items: List<BrowserToolbarMenuItem>,
    selection: SlideSelection?,
    onDismissRequest: () -> Unit,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    // A button drawn on a coloured background recolours its content; its menu keeps the toolbar's colours.
    val base = LocalToolbarBaseColorScheme.current ?: MaterialTheme.colorScheme
    CustomPlacementPopup(isVisible = isVisible, onDismissRequest = onDismissRequest) {
        MaterialTheme(colorScheme = base) {
            selection?.let { SlideSelectionHaptics(it) }
            CustomPlacementPopupVerticalContent {
                items.forEachIndexed { index, menuItem ->
                    SlideTarget(selection, index) {
                        menuItemComposable(menuItem) { event ->
                                onDismissRequest()
                                onInteraction(event)
                            }
                            .invoke()
                    }
                }
            }
        }
    }
}

/**
 * The toolbar's own colour scheme, set where a button's content is recoloured for a coloured background, so popups
 * opened from that button still use the toolbar's colours.
 */
internal val LocalToolbarBaseColorScheme = compositionLocalOf<ColorScheme?> { null }

/** The event of the menu button at [index], if that item is a button that does something. */
internal fun List<BrowserToolbarMenuItem>.eventAt(index: Int): BrowserToolbarEvent? =
    (getOrNull(index) as? BrowserToolbarMenuButton)?.onClick

/** Wraps a menu item so it can be picked by sliding, when [selection] is given. */
@Composable
internal fun SlideTarget(selection: SlideSelection?, index: Int, content: @Composable () -> Unit) {
    if (selection == null) {
        content()
    } else {
        val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = HIGHLIGHT_ALPHA)
        Box(modifier = Modifier.slideSelectTarget(selection, index, highlight)) { content() }
    }
}

private const val HIGHLIGHT_ALPHA = 0.12f

/** A tick each time the highlight moves to another item. */
@Composable
internal fun SlideSelectionHaptics(selection: SlideSelection) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(selection)
    LaunchedEffect(Unit) {
        snapshotFlow { current.highlighted }
            .distinctUntilChanged()
            .drop(1)
            .collect { if (it != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    }
}

/** A [SlideSelection] that lives as long as the composable. */
@Composable
internal fun rememberSlideSelection(): SlideSelection = remember { SlideSelection() }

