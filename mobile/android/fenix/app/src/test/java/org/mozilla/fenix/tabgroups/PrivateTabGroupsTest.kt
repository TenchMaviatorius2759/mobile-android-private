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
        assertEquals(listOf("private-1"), group.tabIds)
        assertEquals("Group", group.title)
    }

    @Test
    fun `stale selection cannot create an empty group`() {
        store.create("Group", theme, setOf("normal", "already-closed"))
        assertTrue(store.groups.value.isEmpty())
    }

    @Test
    fun `adding to an existing group moves only live private tabs`() {
        val first = requireNotNull(store.create("First", theme, setOf("private-1")))
        store.create("Second", theme, setOf("private-2"))
        store.addToGroup(first, setOf("private-2", "normal", "private-1", "already-closed"))

        val group = store.groups.value.single()
        assertEquals(first, group.id)
        assertEquals(listOf("private-1", "private-2"), group.tabIds)
    }

    @Test
    fun `creating a new group moves selected tabs out of existing groups`() {
        store.create("First", theme, setOf("private-1", "private-2"))
        val next =
            requireNotNull(store.create("Second", theme, setOf("private-2", "private-3", "normal")))

        assertEquals(listOf("private-1"), store.groups.value.first().tabIds)
        assertEquals(listOf("private-2", "private-3"), store.liveMembers(next))
    }

    @Test
    fun `stale destination cannot disturb the source group`() {
        val first = requireNotNull(store.create("First", theme, setOf("private-1")))
        val second = requireNotNull(store.create("Second", theme, setOf("private-2")))
        liveIds = setOf("private-1", "private-3")
        store.addToGroup(second, setOf("private-1"))

        assertEquals(listOf("private-1"), store.liveMembers(first))
        assertEquals(1, store.groups.value.size)
    }

    @Test
    fun `reordering publishes a new member order but rejects foreign tabs`() {
        val first = requireNotNull(store.create("First", theme, setOf("private-1", "private-2")))
        store.moveWithinGroup(first, "private-2", "private-1", placeAfter = false)
        store.moveWithinGroup(first, "private-3", "private-1", placeAfter = true)

        assertEquals(listOf("private-2", "private-1"), store.liveMembers(first))
    }

    @Test
    fun `merging groups keeps the destination name and ordered tabs`() {
        val first = requireNotNull(store.create("From", theme, setOf("private-1", "private-2")))
        val second = requireNotNull(store.create("Into", theme, setOf("private-3")))
        store.mergeGroups(first, second)

        val group = store.groups.value.single()
        assertEquals(second, group.id)
        assertEquals("Into", group.title)
        assertEquals(listOf("private-3", "private-1", "private-2"), group.tabIds)
    }

    @Test
    fun `close resolves live members and drops the group at the last tab`() {
        store.create("Group", theme, setOf("private-1", "private-2"))
        val id = store.groups.value.single().id
        liveIds = setOf("private-2", "private-3")

        assertEquals(listOf("private-2"), store.liveMembers(id))
        store.pruneClosedTabs()
        assertEquals(listOf("private-2"), store.groups.value.single().tabIds)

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
        assertEquals(listOf("private-1", "private-2"), store.groups.value.single().tabIds)
    }
}
