/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.tabstray

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val BlurRadius = 20.dp
private const val SCRIM_ALPHA = 0.55f
private const val FULL_BLUR_AT = 0.45f

/**
 * Draws [content] and, over its bottom [blurHeight], a blurred copy of it that fades in towards the
 * bottom edge: a progressive blur inside the floating toolbar's area, starting at its top edge. The copy is a recording of the same
 * frame, so nothing is drawn twice by the content itself. Without RenderEffect (Android 11 and
 * older) the blur is skipped and only the fading scrim remains.
 *
 * @param blurHeight Height of the blurred band at the bottom.
 * @param modifier The [Modifier] applied to the container.
 * @param content The content to show and blur.
 */
@Composable
internal fun RufoxProgressiveBlurBox(
    blurHeight: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val layer = rememberGraphicsLayer()
    Box(modifier = modifier) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    },
            content = content,
        )
        ProgressiveBlurBand(
            layer = layer,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(blurHeight),
        )
    }
}

@Composable
private fun ProgressiveBlurBand(layer: GraphicsLayer, modifier: Modifier) {
    val scrim = MaterialTheme.colorScheme.surface.copy(alpha = SCRIM_ALPHA)
    Box(
        modifier =
            modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(0f to Color.Transparent, FULL_BLUR_AT to Color.Black, 1f to Color.Black),
                        blendMode = BlendMode.DstIn,
                    )
                },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val radius = BlurRadius.toPx()
                        renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                        clip = true
                    }
                    .drawBehind {
                        translate(top = size.height - layer.size.height) { drawLayer(layer) }
                        drawRect(scrim)
                    },
        )
    }
}
