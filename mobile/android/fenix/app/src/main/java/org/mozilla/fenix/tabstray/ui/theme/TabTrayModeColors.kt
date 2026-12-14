/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.abs
import org.mozilla.fenix.tabstray.redux.state.Page

private const val MIN_TEXT_CONTRAST = 4.5f
private const val LUMINANCE_OFFSET = 0.05f

/**
 * Uses the physical pager position, so crossing its nearest-page boundary cannot restart the color
 * transition. Other pages use the normal palette.
 */
internal fun privatePaletteAmount(currentPage: Int, currentOffset: Float): Float {
    val privatePage = Page.pageToPosition(Page.PrivateTabs)
    val normalPage = Page.pageToPosition(Page.NormalTabs)
    val position = currentPage + currentOffset
    return ((normalPage - position) / (normalPage - privatePage)).coerceIn(0f, 1f)
}

internal fun pageHighlightAmount(page: Page, currentPage: Int, currentOffset: Float): Float =
    1f - abs(Page.pageToPosition(page) - (currentPage + currentOffset)).coerceAtMost(1f)

internal fun blendTabTraySchemes(
    normal: ColorScheme,
    private: ColorScheme,
    amount: Float,
): ColorScheme {
    if (amount <= 0f) return normal
    if (amount >= 1f) return private

    fun tone(from: Color, to: Color) = lerp(from, to, amount)

    val surface = tone(normal.surface, private.surface)
    val background = tone(normal.background, private.background)
    val surfaceContainer = tone(normal.surfaceContainer, private.surfaceContainer)
    val surfaceContainerHigh = tone(normal.surfaceContainerHigh, private.surfaceContainerHigh)
    val surfaceContainerHighest =
        tone(normal.surfaceContainerHighest, private.surfaceContainerHighest)
    val primary = tone(normal.primary, private.primary)
    val primaryContainer = tone(normal.primaryContainer, private.primaryContainer)
    val secondaryContainer = tone(normal.secondaryContainer, private.secondaryContainer)
    val tertiaryContainer = tone(normal.tertiaryContainer, private.tertiaryContainer)
    val errorContainer = tone(normal.errorContainer, private.errorContainer)

    return (if (amount < 0.5f) normal else private).copy(
        background = background,
        onBackground =
            tabTrayReadableColor(tone(normal.onBackground, private.onBackground), background),
        surface = surface,
        onSurface = tabTrayReadableColor(tone(normal.onSurface, private.onSurface), surface),
        onSurfaceVariant =
            tabTrayReadableColor(tone(normal.onSurfaceVariant, private.onSurfaceVariant), surface),
        surfaceTint = tone(normal.surfaceTint, private.surfaceTint),
        surfaceDim = tone(normal.surfaceDim, private.surfaceDim),
        surfaceBright = tone(normal.surfaceBright, private.surfaceBright),
        surfaceContainerLowest =
            tone(normal.surfaceContainerLowest, private.surfaceContainerLowest),
        surfaceContainerLow = tone(normal.surfaceContainerLow, private.surfaceContainerLow),
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceVariant = tone(normal.surfaceVariant, private.surfaceVariant),
        primary = primary,
        onPrimary = tabTrayReadableColor(tone(normal.onPrimary, private.onPrimary), primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer =
            tabTrayReadableColor(
                tone(normal.onPrimaryContainer, private.onPrimaryContainer),
                primaryContainer,
            ),
        secondary =
            tabTrayReadableColor(tone(normal.secondary, private.secondary), surfaceContainerHigh),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer =
            tabTrayReadableColor(
                tone(normal.onSecondaryContainer, private.onSecondaryContainer),
                secondaryContainer,
            ),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer =
            tabTrayReadableColor(
                tone(normal.onTertiaryContainer, private.onTertiaryContainer),
                tertiaryContainer,
            ),
        errorContainer = errorContainer,
        onErrorContainer =
            tabTrayReadableColor(
                tone(normal.onErrorContainer, private.onErrorContainer),
                errorContainer,
            ),
        outline = tone(normal.outline, private.outline),
        outlineVariant = tone(normal.outlineVariant, private.outlineVariant),
    )
}

/** Prevents light-to-dark text from briefly blending into the surface it's on. */
internal fun tabTrayReadableColor(preferred: Color, background: Color): Color {
    val backgroundLuminance = background.luminance()
    val foregroundLuminance = preferred.compositeOver(background).luminance()
    val ratio =
        (maxOf(foregroundLuminance, backgroundLuminance) + LUMINANCE_OFFSET) /
            (minOf(foregroundLuminance, backgroundLuminance) + LUMINANCE_OFFSET)
    if (ratio >= MIN_TEXT_CONTRAST) return preferred

    val darkContrast = (backgroundLuminance + LUMINANCE_OFFSET) / LUMINANCE_OFFSET
    val lightContrast = (1f + LUMINANCE_OFFSET) / (backgroundLuminance + LUMINANCE_OFFSET)
    return if (darkContrast >= lightContrast) Color.Black else Color.White
}
