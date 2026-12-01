/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.metrics

import androidx.work.WorkManager
import mozilla.components.support.base.log.logger.Logger
import mozilla.components.support.utils.RunWhenReadyQueue
import org.mozilla.fenix.nimbus.FxNimbus

/**
 * Metrics service that records an app open once per process and schedules the worker, after the app is visually
 * complete. The worker is retried with exponential backoff.
 *
 * @param runWhenReadyQueue Schedules the worker once the app is visually complete.
 * @param workManager Provides the [WorkManager] the worker is scheduled with.
 * @param isEnabled Whether installation persistence is enabled.
 */
class InstallationMetricsService(
    private val runWhenReadyQueue: RunWhenReadyQueue,
    private val workManager: () -> WorkManager,
    private val isEnabled: () -> Boolean = { FxNimbus.features.installation.value().enabled },
) : MetricsService {
    private val logger = Logger("InstallationMetricsService")
    override val type = MetricServiceType.Data

    private var started = false
    private var stopped = false

    override fun start() {
        if (started) {
            return
        }

        started = true
        runWhenReadyQueue.runIfReadyOrQueue {
            if (stopped) {
                return@runIfReadyOrQueue
            }

            if (!isEnabled()) {
                logger.debug("Installation persistence disabled, skipping")
                return@runIfReadyOrQueue
            }

            scheduleWorker()
        }
    }

    override fun stop() {
        stopped = true
        workManager().cancelUniqueWork(WORK_NAME)
    }

    // Firefox kept an installation id in Google Block Store here. Rufox ships without that
    // library, so there is nothing to schedule.
    @Suppress("UnusedPrivateMember")
    private fun scheduleWorker() = Unit

    override fun track(event: Event) = Unit

    override fun shouldTrack(event: Event): Boolean = false

    companion object {
        internal const val MAX_RETRIES = 3
        internal const val WORK_NAME = "org.mozilla.fenix.metrics.installation.work"
    }
}
