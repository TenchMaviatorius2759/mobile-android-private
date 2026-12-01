/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.perf

import android.content.ComponentCallbacks2
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mozilla.components.browser.state.action.SystemAction
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.support.base.log.logger.Logger

/**
 * What Rufox does when it leaves the screen.
 *
 * Periodic background jobs (storage maintenance, add-on update checks, remote settings, message
 * notifications) are cancelled, so WorkManager never starts the app while the user is not using it.
 * They are scheduled again on the next start and run while the app is open.
 *
 * After [trimDelayMs] in the background, tabs other than the selected one and the most recent few
 * give up their engine sessions. Android 14 no longer tells apps when memory runs low, so the
 * built-in trimming would never kick in; the tabs reload from their saved state when opened.
 *
 * @param context Application context.
 * @param store The browser store with the tabs.
 * @param trimDelayMs How long the app must stay in the background before tabs are suspended.
 */
class RufoxBackgroundPolicy(
    private val context: Context,
    private val store: BrowserStore,
    private val trimDelayMs: Long = DEFAULT_TRIM_DELAY_MS,
) : DefaultLifecycleObserver {
    private val logger = Logger("RufoxBackgroundPolicy")
    private var trimJob: Job? = null

    override fun onStart(owner: LifecycleOwner) {
        trimJob?.cancel()
        trimJob = null
    }

    // TrimMemoryMiddleware only acts on the critical levels, which Android deprecated in API 34.
    @Suppress("DEPRECATION")
    override fun onStop(owner: LifecycleOwner) {
        cancelPeriodicWork()
        trimJob?.cancel()
        trimJob = owner.lifecycleScope.launch {
            delay(trimDelayMs)
            store.dispatch(SystemAction.LowMemoryAction(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
        }
    }

    private fun cancelPeriodicWork() {
        val workManager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        val infos = workManager.getWorkInfos(WorkQuery.fromStates(WorkInfo.State.ENQUEUED))
        infos.addListener(
            {
                runCatching { infos.get() }
                    .getOrDefault(emptyList())
                    .filter { it.periodicityInfo != null }
                    .forEach { info ->
                        logger.debug("Cancelling periodic work ${info.tags}")
                        workManager.cancelWorkById(info.id)
                    }
            },
            Runnable::run,
        )
    }

    companion object {
        private const val DEFAULT_TRIM_DELAY_MS = 30_000L
    }
}
