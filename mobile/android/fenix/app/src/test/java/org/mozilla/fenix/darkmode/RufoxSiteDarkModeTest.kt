/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RufoxSiteDarkModeTest {
    @Test
    fun `dark mode follows the device and respects exceptions`() {
        assertTrue(siteUsesDarkTheme(RufoxSiteDarkMode.DARK, deviceIsDark = true, excluded = false))
        assertFalse(
            siteUsesDarkTheme(RufoxSiteDarkMode.DARK, deviceIsDark = false, excluded = false)
        )
        assertFalse(siteUsesDarkTheme(RufoxSiteDarkMode.DARK, deviceIsDark = true, excluded = true))
    }

    @Test
    fun `light mode always asks for light even when the device is dark`() {
        assertFalse(
            siteUsesDarkTheme(RufoxSiteDarkMode.LIGHT, deviceIsDark = true, excluded = false)
        )
        assertFalse(
            siteUsesDarkTheme(RufoxSiteDarkMode.LIGHT, deviceIsDark = false, excluded = false)
        )
    }

    @Test
    fun `legacy modes follow the device`() {
        listOf("app", "native", "force", "colors", "dark", "").forEach { value ->
            assertEquals(RufoxSiteDarkMode.DARK, RufoxSiteDarkMode.fromId(value))
        }
        assertEquals(RufoxSiteDarkMode.LIGHT, RufoxSiteDarkMode.fromId("light"))
    }

    @Test
    fun `pasted URLs and international domain names use the same key as visited links`() {
        val expected = "xn--e1afmkfd.xn--p1ai"
        assertEquals(expected, RufoxDarkModeController.normalizeHost("ПРИМЕР.рф"))
        assertEquals(
            expected,
            RufoxDarkModeController.normalizeHost("https://www.пример.рф.:443/docs"),
        )
        assertEquals(expected, RufoxDarkModeController.hostFromUrl("https://www.$expected/path"))
    }

    @Test
    fun `invalid exception inputs and internal pages do not become hosts`() {
        listOf(
                "",
                "not a domain",
                "https://example.com:99999/",
                "file://example.com/html",
                "about:blank",
            )
            .forEach { assertNull(RufoxDarkModeController.normalizeHost(it)) }
    }
}
