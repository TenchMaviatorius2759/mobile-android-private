/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.containers

import java.net.URI
import java.util.Locale
import mozilla.components.browser.state.selector.normalTabs
import mozilla.components.browser.state.state.BrowserState

/**
 * Current, non-private tab information for a container. This is not a site assignment or history.
 */
internal data class RufoxContainerDetails(
    val tabCount: Int,
    val sites: List<OpenSite>,
) {
    /** Web host and the number of open tabs at that host. No page URLs or titles are retained. */
    data class OpenSite(val host: String, val tabCount: Int)

    companion object {
        val Empty = RufoxContainerDetails(tabCount = 0, sites = emptyList())
    }
}

/** Groups current ordinary tabs by container, then web tabs by host. */
internal fun BrowserState.rufoxContainerDetails(): Map<String, RufoxContainerDetails> =
    normalTabs
        .mapNotNull { tab -> tab.contextId?.let { it to tab.content.url } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, urls) ->
            RufoxContainerDetails(
                tabCount = urls.size,
                sites =
                    urls
                        .mapNotNull(::webHost)
                        .groupingBy { it }
                        .eachCount()
                        .toSortedMap()
                        .map { (host, count) ->
                            RufoxContainerDetails.OpenSite(host, count)
                        },
            )
        }

private fun webHost(url: String): String? {
    val uri =
        try {
            URI.create(url)
        } catch (_: IllegalArgumentException) {
            return null
        }
    if (!uri.scheme.equals("https", ignoreCase = true) && !uri.scheme.equals("http", ignoreCase = true)) {
        return null
    }
    return uri.host?.trimEnd('.')?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
}
