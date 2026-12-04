/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.Engine
import mozilla.components.lib.publicsuffixlist.PublicSuffixList
import mozilla.components.lib.state.ext.flow
import mozilla.components.support.base.log.logger.Logger
import org.mozilla.fenix.utils.Settings
import org.mozilla.geckoview.GeckoRuntime
import java.util.concurrent.ConcurrentHashMap

/**
 * Cleans site data the way the Cookie AutoDelete extension does.
 *
 * Sites on the keep list are never cleaned automatically. With autodelete on, a site's cookies,
 * storage and caches go a short while after no normal tab shows it or can go back to it, and once
 * after start for sites left over from the last session. "Delete browsing data on quit" also spares
 * the kept sites.
 */
class RufoxSiteCleaner(
    private val engine: () -> Engine,
    private val runtime: () -> GeckoRuntime,
    private val settings: Settings,
    private val publicSuffixList: () -> PublicSuffixList,
) {
    private val logger = Logger("RufoxSiteCleaner")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val baseDomains = ConcurrentHashMap<String, String>()
    private val pending = mutableMapOf<String, Job>()
    private var openSites: Set<String> = emptySet()
    private var store: BrowserStore? = null

    /** Base domains whose data is never cleaned automatically. */
    val keptSites: Set<String>
        get() = settings.rufoxCookieKeepSites

    /** Adds [baseDomain] to the keep list or takes it off. */
    fun setKept(baseDomain: String, kept: Boolean) {
        settings.rufoxCookieKeepSites = if (kept) keptSites + baseDomain else keptSites - baseDomain
        if (kept) pending.remove(baseDomain)?.cancel()
    }

    /** Starts following the open tabs. Called once from the main process. */
    fun start(store: BrowserStore) {
        if (this.store != null) return
        this.store = store
        scope.launch {
            store.flow()
                .map { state -> openHosts(state) }
                .distinctUntilChanged()
                .map { hosts -> hosts.map { baseDomain(it) }.toSet() }
                .collect { onOpenSites(it) }
        }
        scope.launch {
            delay(STARTUP_DELAY_MS)
            if (settings.rufoxCookieAutoDelete) {
                val open = openHosts(store.state).map { baseDomain(it) }.toSet()
                clearAllExcept(open)
            }
        }
    }

    /**
     * Clears every site that has cookies, except the kept ones. Returns false when there is nothing to
     * keep or the sites could not be listed: then the caller clears everything the usual way.
     */
    suspend fun clearOnQuit(): Boolean = keptSites.isNotEmpty() && clearAllExcept(emptySet())

    private suspend fun clearAllExcept(alsoKeep: Set<String>): Boolean {
        if (RufoxCookieManager.isInUse) return false
        val manager = RufoxCookieManager(engine(), runtime())
        return try {
            withTimeout(LIST_TIMEOUT_MS) {
                manager.start()
                val sites = manager.list().map { baseDomain(it.host) }.toSet()
                val kept = keptSites + alsoKeep
                sites.filterNot { it in kept }.forEach { clear(it) }
            }
            true
        } catch (e: TimeoutCancellationException) {
            logger.warn("Listing cookies took too long", e)
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn("Could not clean sites", e)
            false
        } finally {
            manager.stop()
        }
    }

    private fun onOpenSites(sites: Set<String>) {
        val gone = openSites - sites
        sites.forEach { pending.remove(it)?.cancel() }
        openSites = sites
        if (!settings.rufoxCookieAutoDelete) return
        gone.filterNot { it in keptSites }.forEach { site ->
            pending.remove(site)?.cancel()
            pending[site] =
                scope.launch {
                    delay(GRACE_MS)
                    pending.remove(site)
                    if (site !in openSites && site !in keptSites && settings.rufoxCookieAutoDelete) clear(site)
                }
        }
    }

    private suspend fun clear(site: String) {
        runCatching { RufoxCookieManager.clearBaseDomain(runtime(), site, RufoxCookieManager.SITE_STORAGE) }
            .onFailure { logger.warn("Could not clear $site", it) }
    }

    private fun openHosts(state: BrowserState): Set<String> =
        state.tabs
            .filterNot { it.content.private }
            .flatMap { tab -> tab.content.history.items.map { it.uri } + tab.content.url }
            .mapNotNull(::hostOf)
            .toSet()

    private suspend fun baseDomain(host: String): String =
        baseDomains[host] ?: (publicSuffixList().getPublicSuffixPlusOne(host).await() ?: host).also {
            baseDomains[host] = it
        }

    private fun hostOf(url: String): String? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return Uri.parse(url).host?.lowercase()?.takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val GRACE_MS = 15_000L
        const val STARTUP_DELAY_MS = 20_000L
        const val LIST_TIMEOUT_MS = 30_000L
    }
}
