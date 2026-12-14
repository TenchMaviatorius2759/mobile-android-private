/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.redux.state

/** The different pages in the Tab Manager. */
enum class Page {

    /** The page that displays normal tabs. */
    NormalTabs,

    /** The page that displays private tabs. */
    PrivateTabs,

    /** The page that displays Tab Groups. */
    TabGroups,

    /** The page that displays Synced Tabs. */
    SyncedTabs,

    /** The page that displays isolated Rufox container tabs. */
    Containers;

    companion object {
        /**
         * Returns the visible [Page]s in tray order.
         *
         * @param shouldShowTabGroupsPage Whether the tab groups page should be included.
         */
        @Suppress("UNUSED_PARAMETER")
        fun visiblePages(shouldShowTabGroupsPage: Boolean): List<Page> = RUFOX_PAGES

        /**
         * Returns the [Page] that corresponds to the [position].
         *
         * @param position The index of the page.
         * @param shouldShowTabGroupsPage Whether the tab groups page should be included.
         */
        @Suppress("UNUSED_PARAMETER")
        fun positionToPage(position: Int, shouldShowTabGroupsPage: Boolean = false): Page =
            RUFOX_PAGES.getOrElse(position) { NormalTabs }

        /**
         * Returns the visual index that corresponds to the [page].
         *
         * @param page The [Page] whose visual index is being looked-up.
         * @param shouldShowTabGroupsPage Whether the tab groups page should be included.
         */
        @Suppress("UNUSED_PARAMETER")
        fun pageToPosition(page: Page, shouldShowTabGroupsPage: Boolean = false): Int =
            RUFOX_PAGES.indexOf(page.toVisiblePage())

        /**
         * Rufox shows private, normal, and container pages. Tab groups are shown as cards among
         * normal tabs, and synced tabs need a Mozilla account, which Rufox does not have.
         */
        private val RUFOX_PAGES = listOf(PrivateTabs, NormalTabs, Containers)

        /** Maps pages Rufox does not show, such as [TabGroups] and [SyncedTabs], to [NormalTabs]. */
        fun Page.toVisiblePage(): Page = if (this in RUFOX_PAGES) this else NormalTabs
    }
}
