/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser

import android.graphics.RectF
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * Areas of the window where [SwipeGestureLayout] must not start its own swipes, because the content
 * there scrolls sideways by itself (for example the strip of tabs in a group). Coordinates are in
 * window space.
 */
internal object SwipeGestureExclusion {
    private val zones = mutableMapOf<Any, RectF>()

    fun set(owner: Any, bounds: RectF) {
        zones[owner] = bounds
    }

    fun remove(owner: Any) {
        zones.remove(owner)
    }

    fun contains(x: Float, y: Float): Boolean = zones.values.any { it.contains(x, y) }
}

/** Keeps swipes that start on this element away from [SwipeGestureLayout]. */
internal fun Modifier.excludeFromSwipeGestures(): Modifier = composed {
    val owner = remember { Any() }
    DisposableEffect(owner) {
        onDispose { SwipeGestureExclusion.remove(owner) }
    }
    onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        SwipeGestureExclusion.set(owner, RectF(bounds.left, bounds.top, bounds.right, bounds.bottom))
    }
}
