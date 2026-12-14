/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import mozilla.components.compose.base.theme.acornDarkColorScheme
import mozilla.components.compose.base.theme.acornLightColorScheme
import mozilla.components.compose.base.theme.acornOledColorScheme
import mozilla.components.compose.base.theme.acornPrivateColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.fenix.tabstray.redux.state.Page

class TabTrayModeColorsTest {
    private val privatePage = Page.pageToPosition(Page.PrivateTabs)
    private val normalPage = Page.pageToPosition(Page.NormalTabs)
    private val containers = Page.pageToPosition(Page.Containers)

    @Test
    fun `palette progress is continuous when the nearest page changes`() {
        assertEquals(1f, privatePaletteAmount(privatePage, 0f), 0f)
        assertEquals(0.75f, privatePaletteAmount(privatePage, 0.25f), 0f)
        assertEquals(0.5f, privatePaletteAmount(privatePage, 0.5f), 0f)
        assertEquals(0.5f, privatePaletteAmount(normalPage, -0.5f), 0f)
        assertEquals(0.25f, privatePaletteAmount(normalPage, -0.25f), 0f)
        assertEquals(0f, privatePaletteAmount(normalPage, 0f), 0f)
    }

    @Test
    fun `moving between normal and containers never mixes in private colors`() {
        assertEquals(0f, privatePaletteAmount(normalPage, 0.4f), 0f)
        assertEquals(0f, privatePaletteAmount(containers, -0.5f), 0f)
        assertEquals(0f, privatePaletteAmount(containers, 0f), 0f)
    }

    @Test
    fun `the selector highlight follows the finger in either direction`() {
        assertEquals(1f, pageHighlightAmount(Page.PrivateTabs, privatePage, 0f), 0f)
        assertEquals(0.75f, pageHighlightAmount(Page.PrivateTabs, privatePage, 0.25f), 0f)
        assertEquals(0.25f, pageHighlightAmount(Page.NormalTabs, privatePage, 0.25f), 0f)
        assertEquals(0.25f, pageHighlightAmount(Page.PrivateTabs, normalPage, -0.25f), 0f)
        assertEquals(0.75f, pageHighlightAmount(Page.NormalTabs, normalPage, -0.25f), 0f)
        assertEquals(0f, pageHighlightAmount(Page.Containers, privatePage, 0.25f), 0f)
    }

    @Test
    fun `light dark and oled palettes are unchanged at rest`() {
        val privateScheme = acornPrivateColorScheme()
        for (normal in
            listOf(acornLightColorScheme(), acornDarkColorScheme(), acornOledColorScheme())) {
            assertSame(normal, blendTabTraySchemes(normal, privateScheme, 0f))
            assertSame(privateScheme, blendTabTraySchemes(normal, privateScheme, 1f))
        }
    }

    @Test
    fun `text and action color pairs keep contrast throughout the cross theme blend`() {
        val privateScheme = acornPrivateColorScheme()
        for (normal in
            listOf(acornLightColorScheme(), acornDarkColorScheme(), acornOledColorScheme())) {
            for (step in 1 until 100) {
                val frame = blendTabTraySchemes(normal, privateScheme, step / 100f)
                checkContrast(frame.onBackground, frame.background)
                checkContrast(frame.onSurface, frame.surface)
                checkContrast(frame.onPrimary, frame.primary)
                checkContrast(frame.onPrimaryContainer, frame.primaryContainer)
                checkContrast(frame.onSecondaryContainer, frame.secondaryContainer)
            }
        }
    }

    private fun checkContrast(foreground: Color, background: Color) {
        val text = foreground.compositeOver(background).luminance()
        val surface = background.luminance()
        val ratio = (maxOf(text, surface) + 0.05f) / (minOf(text, surface) + 0.05f)
        assertTrue("Unexpected contrast: $ratio", ratio >= 4.5f)
    }
}
