/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.configuration

import org.mozilla.fenix.components.menu.CustomizedMenuInfo
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.AddToHomeScreen
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Back
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Bookmark
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Bookmarks
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.CustomizeReaderView
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.DesktopSite
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Downloads
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Extensions
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.FindInPage
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Forward
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.History
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.IPProtection
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.MoveToNormalTabs
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.OpenInApp
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Print
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Quit
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Refresh
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.ReportBrokenSite
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.SaveAsPdf
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.SaveToCollection
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Settings
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Share
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Shortcut
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.SiteDarkMode
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.Translate
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.TranslateOptions
import org.mozilla.fenix.components.menu.configuration.FenixMenuItem.ViewSource
import org.mozilla.fenix.components.menu.configuration.MenuPresentationMode.Grid
import org.mozilla.fenix.components.menu.configuration.MenuPresentationMode.Row
import org.mozilla.fenix.components.menu.reconciledWith

/** The editable sections and the displayed layout of the browser menu. */
object BrowserMenuConfiguration {
    internal const val NAVIGATION_ID = "browser_navigation"
    internal const val GROUP_1_ID = "browser_group_1"
    internal const val GROUP_2_ID = "browser_group_2"
    internal const val GROUP_3_ID = "browser_group_3"
    internal const val GROUP_4_ID = "browser_group_4"
    internal const val GROUP_5_ID = "browser_group_5"
    internal const val GROUP_6_ID = "browser_group_6"

    private const val NAV_PREFIX = "browser_nav_"
    private const val ROW_PREFIX = "browser_item_"

    private val navigation = linkedMapOf("back" to Back, "forward" to Forward, "quit" to Quit, "refresh" to Refresh)
    private val commands =
        linkedMapOf(
            "history" to History,
            "bookmarks" to Bookmarks,
            "downloads" to Downloads,
            "bookmark" to Bookmark,
            "find" to FindInPage,
            "extensions" to Extensions,
            "normal_tab" to MoveToNormalTabs,
            "shortcut" to Shortcut,
            "home_screen" to AddToHomeScreen,
            "open_in_app" to OpenInApp,
            "pdf" to SaveAsPdf,
            "print" to Print,
            "source" to ViewSource,
        )
    private val optional =
        linkedMapOf(
            "share" to Share,
            "translate" to Translate,
            "desktop" to DesktopSite,
            "dark" to SiteDarkMode,
            "translation_settings" to TranslateOptions,
            "report" to ReportBrokenSite,
            "collection" to SaveToCollection,
        )

    /** Settings stays reachable even when every other command is hidden. */
    val REQUIRED_SECTION_IDS = setOf(GROUP_5_ID)

    /** Commands available in the editor but hidden in a new menu. */
    val HIDDEN_BY_DEFAULT_SECTION_IDS = optional.keys.mapTo(mutableSetOf()) { ROW_PREFIX + it }

    private val navigationIds = navigation.keys.map { NAV_PREFIX + it }
    private val quitId = NAV_PREFIX + "quit"

    /** The rendered menu, or its individual editable items when [forEditor] is set. */
    fun sections(
        isToolbarAtBottom: Boolean,
        isExpandedToolbarEnabled: Boolean,
        customizationInfo: CustomizedMenuInfo? = null,
        forEditor: Boolean = false,
    ): List<MenuSectionConfiguration> {
        val atTop = !isToolbarAtBottom && !isExpandedToolbarEnabled
        val tiles = RufoxMenuTiles.items
        val default = defaultMenuInfo(isToolbarAtBottom, isExpandedToolbarEnabled)
        val info =
            customizationInfo?.let { migrateLegacyInfo(it).reconciledWith(default, REQUIRED_SECTION_IDS) } ?: default
        val groups = allSections(atTop, tiles).associateBy { it.id }
        val sections =
            info.visibleSectionIds
                .updateNavigationPosition(atTop)
                .mapNotNull { groups[it] }
                .filterNot { it.id.startsWith(ROW_PREFIX) && it.items.single() in tiles }
        return if (forEditor) sections else groupAdjacentSections(sections)
    }

    /** Hidden commands in the order stored by the editor. */
    fun hiddenSections(customization: CustomizedMenuInfo): List<MenuSectionConfiguration> {
        val groups = allSections().associateBy { it.id }
        return migrateLegacyInfo(customization)
            .hiddenSectionIds
            .mapNotNull { groups[it] }
            .filterNot {
                it.id.startsWith(ROW_PREFIX) && it.items.single() in RufoxMenuTiles.items
            }
    }

    /** The default order and visibility of all editable sections. */
    fun defaultMenuInfo(isToolbarAtBottom: Boolean, isExpandedToolbarEnabled: Boolean): CustomizedMenuInfo {
        val (hidden, visible) =
            allSections(!isToolbarAtBottom && !isExpandedToolbarEnabled)
                .map { it.id }
                .partition { it in HIDDEN_BY_DEFAULT_SECTION_IDS }
        return CustomizedMenuInfo(visibleSectionIds = visible, hiddenSectionIds = hidden)
    }

    /** All editable sections. Each list or navigation action has a stable, independent ID. */
    fun allSections(): List<MenuSectionConfiguration> = allSections(true)

    internal fun allSections(
        shouldShowNavigationItemsAtTheTop: Boolean,
        tiles: List<FenixMenuItem> = RufoxMenuTiles.items,
    ): List<MenuSectionConfiguration> {
        val nav = navigation.map { (id, item) -> MenuSectionConfiguration(NAV_PREFIX + id, Grid, listOf(item)) }
        val commandSections =
            (commands + optional).map { (id, item) ->
                MenuSectionConfiguration(ROW_PREFIX + id, Row, listOf(item))
            }
        val rest =
            listOf(
                MenuSectionConfiguration(GROUP_4_ID, Grid, tiles),
                MenuSectionConfiguration(GROUP_5_ID, Row, listOf(Settings)),
                MenuSectionConfiguration(GROUP_1_ID, Row, listOf(CustomizeReaderView)),
                MenuSectionConfiguration(GROUP_2_ID, Row, listOf(IPProtection)),
            ) + commandSections
        return if (shouldShowNavigationItemsAtTheTop) nav + rest else rest + nav
    }

    internal fun pinnedCommandIds(): Set<String> {
        val pinned = RufoxMenuTiles.items.toSet()
        return (commands + optional).filterValues { it in pinned }.keys.mapTo(mutableSetOf()) { ROW_PREFIX + it }
    }

    internal fun migrateLegacyInfo(info: CustomizedMenuInfo): CustomizedMenuInfo {
        val hideQuit = GROUP_6_ID in info.hiddenSectionIds
        fun expand(ids: List<String>, hidden: Boolean): List<String> = ids.flatMap { id ->
            when (id) {
                NAVIGATION_ID -> navigationIds.filterNot { it == quitId && (hideQuit != hidden) }
                GROUP_3_ID -> commands.keys.map { ROW_PREFIX + it }
                GROUP_6_ID -> if (hidden) listOf(quitId) else emptyList()
                else -> listOf(id)
            }
        }
        return CustomizedMenuInfo(
            visibleSectionIds = expand(info.visibleSectionIds, false).distinct(),
            hiddenSectionIds = expand(info.hiddenSectionIds, true).distinct(),
        )
    }

    private fun List<String>.updateNavigationPosition(atTop: Boolean): List<String> {
        val nav = filter { it.startsWith(NAV_PREFIX) }
        if (nav.isEmpty() || (take(nav.size) != nav && takeLast(nav.size) != nav)) return this
        val rest = filterNot { it.startsWith(NAV_PREFIX) }
        return if (atTop) nav + rest else rest + nav
    }

    private fun groupAdjacentSections(sections: List<MenuSectionConfiguration>): List<MenuSectionConfiguration> {
        val result = mutableListOf<MenuSectionConfiguration>()
        for (section in sections) {
            val prefix =
                when {
                    section.id.startsWith(NAV_PREFIX) -> NAV_PREFIX
                    section.id.startsWith(ROW_PREFIX) -> ROW_PREFIX
                    else -> null
                }
            val previous = result.lastOrNull()
            if (prefix != null && previous != null && previous.id.startsWith(prefix)) {
                result[result.lastIndex] = previous.copy(items = previous.items + section.items)
            } else {
                result += section.copy(isSticky = prefix == NAV_PREFIX)
            }
        }
        return result
    }
}
