package org.mozilla.fenix.tabgroups

import android.os.SystemClock
import org.mozilla.fenix.components.Components

internal object RufoxPendingTabGroup {
    private const val TTL_MS = 2 * 60 * 1000L

    @Volatile private var groupId: String? = null
    @Volatile private var isPrivate: Boolean = false
    @Volatile private var setAt = 0L

    fun set(id: String, private: Boolean = false) {
        groupId = id
        isPrivate = private
        setAt = SystemClock.elapsedRealtime()
    }

    fun clear() {
        groupId = null
        isPrivate = false
    }

    fun take(private: Boolean = false): String? {
        val id = groupId ?: return null
        if (isPrivate != private) return null
        groupId = null
        isPrivate = false
        return id.takeIf { SystemClock.elapsedRealtime() - setAt <= TTL_MS }
    }
}

internal fun Components.addHomepageTabToGroup(groupId: String, private: Boolean = false): String? {
    if (settings.enableHomepageAsNewTab) {
        return useCases.fenixBrowserUseCases.addNewHomepageTab(private = private)
    }
    RufoxPendingTabGroup.set(groupId, private = private)
    return null
}
