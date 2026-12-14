/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.containers

import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.createTab
import org.junit.Assert.assertEquals
import org.junit.Test

class RufoxContainerDetailsTest {

    @Test
    fun `details group current web hosts and keep the total tab count`() {
        val state =
            BrowserState(
                tabs =
                    listOf(
                        createTab(
                            "https://B.example/one?token=secret#fragment",
                            contextId = "rufox-work",
                        ),
                        createTab(
                            "http://user:password@b.example.:8080/two",
                            contextId = "rufox-work",
                        ),
                        createTab("https://a.example/", contextId = "rufox-work"),
                        createTab("about:blank", contextId = "rufox-work"),
                        createTab("https:///missing-host", contextId = "rufox-work"),
                        createTab("https://other.example/", contextId = "rufox-personal"),
                    )
            )

        assertEquals(
            mapOf(
                "rufox-work" to
                    RufoxContainerDetails(
                        tabCount = 5,
                        sites =
                            listOf(
                                RufoxContainerDetails.OpenSite("a.example", 1),
                                RufoxContainerDetails.OpenSite("b.example", 2),
                            ),
                    ),
                "rufox-personal" to
                    RufoxContainerDetails(
                        tabCount = 1,
                        sites = listOf(RufoxContainerDetails.OpenSite("other.example", 1)),
                    ),
            ),
            state.rufoxContainerDetails(),
        )
    }

    @Test
    fun `details exclude private pages and tabs outside containers`() {
        val state =
            BrowserState(
                tabs =
                    listOf(
                        createTab(
                            "https://private.example/",
                            private = true,
                            contextId = "rufox-work",
                        ),
                        createTab("https://unenclosed.example/"),
                        createTab(
                            "file://not-a-web-site/personal.txt",
                            contextId = "rufox-personal",
                        ),
                    )
            )

        assertEquals(
            mapOf("rufox-personal" to RufoxContainerDetails(tabCount = 1, sites = emptyList())),
            state.rufoxContainerDetails(),
        )
        assertEquals(
            emptyMap<String, RufoxContainerDetails>(),
            state.copy(tabs = emptyList()).rufoxContainerDetails(),
        )
    }
}
