/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups

import android.os.SystemClock
import org.mozilla.fenix.components.Components

/**
 * Rufox: the group that the next new tab should join. "+" on the group strip opens the home page,
 * which isn't a tab yet; the tab appears only when something is opened from there, and then it
 * goes into this group. Forgotten after a while or when another tab is chosen.
 */
internal object RufoxPendingTabGroup {
    private const val TTL_MS = 2 * 60 * 1000L

    @Volatile private var groupId: String? = null
    @Volatile private var setAt = 0L

    fun set(id: String) {
        groupId = id
        setAt = SystemClock.elapsedRealtime()
    }

    fun clear() {
        groupId = null
    }

    /** Returns the waiting group and forgets it. */
    fun take(): String? {
        val id = groupId ?: return null
        groupId = null
        return id.takeIf { SystemClock.elapsedRealtime() - setAt <= TTL_MS }
    }
}

/**
 * Rufox: "+" on the group strip. With home page tabs on, adds an about:home tab and returns its ID
 * so the caller can put it in the group. Otherwise the home page isn't a tab: the group waits for
 * the next tab opened from it, and null is returned.
 */
internal fun Components.addHomepageTabToGroup(groupId: String): String? {
    if (settings.enableHomepageAsNewTab) {
        return useCases.fenixBrowserUseCases.addNewHomepageTab(private = false)
    }
    RufoxPendingTabGroup.set(groupId)
    return null
}
