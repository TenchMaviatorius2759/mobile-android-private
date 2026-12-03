/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser

import android.graphics.Bitmap
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import mozilla.components.concept.engine.EngineView
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A blurred still of the page, shown behind the search suggestions. The page itself can't be
 * blurred live (GeckoView draws it into its own surface), so a snapshot is taken when search
 * starts, shrunk and blurred once.
 */
internal object RufoxPageBackdrop {
    private const val SCALE = 10
    private const val RADIUS = 2
    private const val PASSES = 3

    /** Takes a snapshot of [engineView] and returns it blurred, or null if the page couldn't be captured. */
    suspend fun capture(engineView: EngineView): ImageBitmap? {
        val snapshot =
            suspendCancellableCoroutine<Bitmap?> { continuation ->
                engineView.captureThumbnail { bitmap -> if (continuation.isActive) continuation.resume(bitmap) }
            } ?: return null
        return withContext(Dispatchers.Default) { runCatching { blur(snapshot).asImageBitmap() }.getOrNull() }
    }

    private fun blur(snapshot: Bitmap): Bitmap {
        val source =
            if (snapshot.config == Bitmap.Config.HARDWARE) snapshot.copy(Bitmap.Config.ARGB_8888, false) else snapshot
        val width = max(1, source.width / SCALE)
        val height = max(1, source.height / SCALE)
        val small = Bitmap.createScaledBitmap(source, width, height, true)
        val pixels = IntArray(width * height)
        small.getPixels(pixels, 0, width, 0, 0, width, height)
        repeat(PASSES) {
            boxBlur(pixels, width, height, horizontal = true)
            boxBlur(pixels, width, height, horizontal = false)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    @Suppress("NestedBlockDepth")
    private fun boxBlur(pixels: IntArray, width: Int, height: Int, horizontal: Boolean) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val line = IntArray(length)
        for (l in 0 until lines) {
            for (i in 0 until length) line[i] = pixels[if (horizontal) l * width + i else i * width + l]
            for (i in 0 until length) {
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (k in -RADIUS..RADIUS) {
                    val color = line[(i + k).coerceIn(0, length - 1)]
                    r += color shr 16 and 0xFF
                    g += color shr 8 and 0xFF
                    b += color and 0xFF
                    count++
                }
                pixels[if (horizontal) l * width + i else i * width + l] =
                    (0xFF shl 24) or (r / count shl 16) or (g / count shl 8) or (b / count)
            }
        }
    }
}

/** Draws [backdrop] (when there is one) behind the content, stretched to the width and anchored to the top. */
internal fun Modifier.rufoxPageBackdrop(backdrop: State<ImageBitmap?>): Modifier =
    drawBehind {
        val image = backdrop.value ?: return@drawBehind
        val width = size.width.roundToInt()
        val height = (size.width * image.height / image.width).roundToInt()
        clipRect {
            drawImage(
                image = image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(width, height),
                filterQuality = FilterQuality.Low,
            )
        }
    }
