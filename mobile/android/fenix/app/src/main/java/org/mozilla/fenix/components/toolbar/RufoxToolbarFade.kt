/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.toolbar

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val FADE_ALPHA = 0.85f

/**
 * Draws a band above the element that fades from transparent into [color], so the page melts into
 * the bottom toolbar. A real blur is not possible here: GeckoView renders the page into its own
 * surface, which Android cannot blur live. The band sits outside the element's bounds, so it does
 * not change the toolbar height that GeckoView uses for its dynamic toolbar; the parent must not
 * clip its children.
 *
 * @param color The toolbar background color to fade into.
 * @param height Height of the band.
 */
internal fun Modifier.rufoxFadeAbove(color: Color, height: Dp = 28.dp): Modifier =
    drawBehind {
        val bandHeight = height.toPx()
        drawRect(
            brush =
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, color.copy(alpha = FADE_ALPHA)),
                    startY = -bandHeight,
                    endY = 0f,
                ),
            topLeft = Offset(0f, -bandHeight),
            size = Size(size.width, bandHeight),
        )
    }
