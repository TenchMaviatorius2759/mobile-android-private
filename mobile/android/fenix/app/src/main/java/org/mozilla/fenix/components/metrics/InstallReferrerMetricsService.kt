/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.metrics

import android.content.Context
import org.mozilla.fenix.utils.Settings

/**
 * A metrics service used to derive the UTM parameters with the Google Play Install Referrer library.
 *
 * This service delegates all attribution retrieval to [InstallReferrerWorker], which handles the initial attempt and
 * any necessary retries with exponential backoff.
 */
class InstallReferrerMetricsService(
    private val context: Context,
    private val settings: Settings,
) : MetricsService {
    override val type = MetricServiceType.Data

    // Rufox ships without the Google Play Install Referrer library: nothing to schedule.
    override fun start() = Unit

    override fun stop() = Unit

    override fun track(event: Event) = Unit

    override fun shouldTrack(event: Event): Boolean = false

    companion object {
        internal const val MAX_RETRIES = 3
    }
}
