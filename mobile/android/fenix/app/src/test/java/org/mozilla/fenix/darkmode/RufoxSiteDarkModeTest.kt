/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.darkmode

import mozilla.components.concept.engine.mediaquery.PreferredColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RufoxSiteDarkModeTest {
    @Test
    fun `excluded sites request light even when following the app theme`() {
        RufoxSiteDarkMode.entries.forEach { mode ->
            assertEquals(PreferredColorScheme.Light, siteColorSchemeOverride(mode, excluded = true))
        }
    }

    @Test
    fun `removing exception restores the scheme selected for other sites`() {
        RufoxSiteDarkMode.entries.forEach { mode ->
            val expected = if (mode == RufoxSiteDarkMode.APP) null else PreferredColorScheme.Dark
            assertEquals(expected, siteColorSchemeOverride(mode, excluded = false))
        }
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
