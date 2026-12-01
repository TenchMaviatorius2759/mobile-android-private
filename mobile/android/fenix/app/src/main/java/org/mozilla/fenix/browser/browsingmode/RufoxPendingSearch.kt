/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.browser.browsingmode

import android.os.SystemClock

/**
 * Switching between normal and private mode recreates the activity. A search started before
 * that leaves the app store thinking the address bar is being edited while the new toolbar is
 * not, and taps on it do nothing. Instead the request is parked here and the recreated home
 * screen starts the search itself.
 */
object RufoxPendingSearch {
    private const val VALID_MS = 5_000L

    @Volatile
    private var requestedAt = 0L

    fun request() {
        requestedAt = SystemClock.elapsedRealtime()
    }

    fun consume(): Boolean {
        val at = requestedAt
        requestedAt = 0L
        return at != 0L && SystemClock.elapsedRealtime() - at in 0..VALID_MS
    }
}
