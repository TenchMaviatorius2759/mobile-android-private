/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabgroups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.fenix.tabstray.data.TabGroupTheme

class PrivateTabGroupsTest {
    private var liveIds = setOf("private-1", "private-2", "private-3")
    private val store = PrivateTabGroups { liveIds }
    private val theme = TabGroupTheme.default

    @Test
    fun `create only groups live private tabs`() {
        store.create("Group", theme, setOf("private-1", "normal", "container", "already-closed"))

        val group = store.groups.value.single()
        assertEquals(setOf("private-1"), group.tabIds)
        assertEquals("Group", group.title)
    }

    @Test
    fun `stale selection cannot create an empty group`() {
        store.create("Group", theme, setOf("normal", "already-closed"))
        assertTrue(store.groups.value.isEmpty())
    }

    @Test
    fun `editing membership does not steal tabs from another group`() {
        store.create("First", theme, setOf("private-1"))
        store.create("Second", theme, setOf("private-2"))
        val first = store.groups.value.first()
        store.setMembers(first.id, setOf("private-1", "private-2", "private-3", "normal"))

        assertEquals(setOf("private-1", "private-3"), store.groups.value.first().tabIds)
        assertEquals(setOf("private-2"), store.groups.value.last().tabIds)
    }

    @Test
    fun `close resolves live members and drops the group at the last tab`() {
        store.create("Group", theme, setOf("private-1", "private-2"))
        val id = store.groups.value.single().id
        liveIds = setOf("private-2", "private-3")

        assertEquals(listOf("private-2"), store.liveMembers(id))
        store.pruneClosedTabs()
        assertEquals(setOf("private-2"), store.groups.value.single().tabIds)

        liveIds = setOf("private-3")
        store.pruneClosedTabs()
        assertTrue(store.groups.value.isEmpty())
        assertTrue(store.liveMembers(id).isEmpty())
    }

    @Test
    fun `rename and ungroup leave tabs open and a new process starts with no groups`() {
        store.create("Group", theme, setOf("private-1", "private-2"))
        val id = store.groups.value.single().id
        val newTheme = TabGroupTheme.entries.last()
        store.edit(id, "Renamed", newTheme)
        assertEquals("Renamed", store.groups.value.single().title)
        assertEquals(newTheme, store.groups.value.single().theme)
        assertTrue(PrivateTabGroups { liveIds }.groups.value.isEmpty())

        store.ungroup(id)
        assertTrue(store.groups.value.isEmpty())
        store.create("New", theme, setOf("private-1", "private-2"))
        assertEquals(setOf("private-1", "private-2"), store.groups.value.single().tabIds)
    }
}
