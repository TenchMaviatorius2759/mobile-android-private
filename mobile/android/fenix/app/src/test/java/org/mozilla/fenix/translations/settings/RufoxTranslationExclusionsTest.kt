/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class RufoxTranslationExclusionsTest {
    @Test
    fun `Rufox hosts and Gecko origins are combined without duplicate hosts`() {
        val sites = mergeTranslationSiteExclusions(
            appSites = setOf("example.org", "other.org"),
            engineSites = listOf("https://www.example.org", "http://example.org:8080"),
        )

        assertEquals(listOf("example.org", "other.org"), sites.keys.toList())
        assertEquals(
            listOf("example.org", "https://www.example.org", "http://example.org:8080"),
            sites.getValue("example.org"),
        )
    }

    @Test
    fun `legacy malformed origins remain visible and removable`() {
        val origin = "unparseable origin from a previous version"
        assertEquals(
            mapOf(origin to listOf(origin)),
            mergeTranslationSiteExclusions(emptySet(), listOf(origin)),
        )
    }
}
