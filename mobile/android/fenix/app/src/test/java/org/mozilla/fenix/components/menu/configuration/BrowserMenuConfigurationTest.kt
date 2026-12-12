/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.configuration

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.mozilla.fenix.components.menu.CustomizedMenuInfo
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration.GROUP_3_ID
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration.GROUP_4_ID
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration.GROUP_5_ID
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration.GROUP_6_ID
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration.NAVIGATION_ID
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Back
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Bookmark
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Downloads
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.FindInPage
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Forward
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.History
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Quit
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Refresh
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Settings
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Share
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.SiteDarkMode
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.ViewSource

class BrowserMenuConfigurationTest {
    @Test
    fun `the default sticky row contains one Quit action instead of Share`() {
        val sections = BrowserMenuConfiguration.sections(true, false)
        val nav = sections.last()

        assertTrue(nav.isSticky)
        assertEquals(listOf(Back, Forward, Quit, Refresh), nav.items)
        assertEquals(1, sections.flatMap { it.items }.count { it == Quit })
        assertFalse(sections.any { Share in it.items })
    }

    @Test
    fun `the sticky row follows the toolbar unless the user moved it into the list`() {
        assertEquals(Back, BrowserMenuConfiguration.sections(false, false).first().items.first())
        assertEquals(Refresh, BrowserMenuConfiguration.sections(false, true).last().items.last())
        val custom = configuration(visible = listOf("browser_item_find", "browser_nav_back", GROUP_5_ID))
        assertTrue(custom.indexOf(FindInPage) < custom.indexOf(Back))
    }

    @Test
    fun `each command can be hidden without hiding the next command`() {
        val visible = configuration(hidden = listOf("browser_item_bookmark"))

        assertFalse(Bookmark in visible)
        assertTrue(FindInPage in visible)
        assertTrue(Settings in visible)
    }

    @Test
    fun `independent commands can be ordered and still render in a shared list`() {
        val default = BrowserMenuConfiguration.defaultMenuInfo(true, false)
        val reordered =
            default.visibleSectionIds.toMutableList().apply {
                remove("browser_item_source")
                add(indexOf("browser_item_find"), "browser_item_source")
            }
        val sections = BrowserMenuConfiguration.sections(true, false, default.copy(visibleSectionIds = reordered))
        val list = sections.first { ViewSource in it.items }
        assertTrue(FindInPage in list.items)
        assertTrue(list.items.indexOf(ViewSource) < list.items.indexOf(FindInPage))
    }

    @Test
    fun `optional site commands are available without cluttering the default menu`() {
        val defaults = BrowserMenuConfiguration.defaultMenuInfo(true, false)
        assertFalse(SiteDarkMode in configuration())
        assertTrue(BrowserMenuConfiguration.hiddenSections(defaults).any { it.items == listOf(SiteDarkMode) })
    }

    @Test
    fun `pinned history and downloads appear only in their quick access row`() {
        val sections = BrowserMenuConfiguration.sections(true, false)
        assertEquals(listOf(GROUP_4_ID), sections.filter { History in it.items }.map { it.id })
        assertEquals(listOf(GROUP_4_ID), sections.filter { Downloads in it.items }.map { it.id })
    }

    @Test
    fun `legacy hidden actions are migrated without duplicating Quit`() {
        val legacy = CustomizedMenuInfo(listOf(NAVIGATION_ID, GROUP_5_ID), listOf(GROUP_3_ID, GROUP_6_ID))
        val migrated = BrowserMenuConfiguration.migrateLegacyInfo(legacy)

        assertTrue("browser_item_bookmark" in migrated.hiddenSectionIds)
        assertTrue("browser_nav_quit" in migrated.hiddenSectionIds)
        assertFalse("browser_nav_quit" in migrated.visibleSectionIds)
        assertEquals(migrated, BrowserMenuConfiguration.migrateLegacyInfo(migrated))
    }

    @Test
    fun `legacy Quit can remain available when the old navigation block was hidden`() {
        val legacy = CustomizedMenuInfo(listOf(GROUP_5_ID, GROUP_6_ID), listOf(NAVIGATION_ID))
        val sections = BrowserMenuConfiguration.sections(true, false, legacy)

        assertTrue(sections.any { Quit in it.items })
        assertFalse(sections.any { Back in it.items })
    }

    @Test
    fun `the editor displays navigation actions one by one`() {
        val nav = BrowserMenuConfiguration.sections(true, false, forEditor = true).takeLast(4)
        assertEquals(listOf(listOf(Back), listOf(Forward), listOf(Quit), listOf(Refresh)), nav.map { it.items })
    }

    @Test
    fun `settings stays reachable even when stored as hidden`() {
        assertTrue(Settings in configuration(hidden = listOf(GROUP_5_ID)))
    }

    private fun configuration(visible: List<String> = emptyList(), hidden: List<String> = emptyList()) =
        BrowserMenuConfiguration.sections(true, false, CustomizedMenuInfo(visible, hidden)).flatMap { it.items }
}
