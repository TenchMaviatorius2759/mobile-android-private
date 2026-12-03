/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.configuration

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The tiles in the browser menu (History, Bookmarks, Downloads, Passwords by default), chosen by the
 * user: which ones and in what order. A tile picked here is taken out of the other menu sections so
 * it is not shown twice.
 */
object RufoxMenuTiles {
    /** At most this many tiles fit in one row. */
    const val MAX_TILES = 5

    private const val PREF_KEY = "rufox_menu_tiles"

    /** Every menu item that can be a tile, by the id it is stored under. */
    val candidates: Map<String, FenixMenuItem> =
        linkedMapOf(
            "history" to FenixMenuItem.History,
            "bookmarks" to FenixMenuItem.Bookmarks,
            "downloads" to FenixMenuItem.Downloads,
            "passwords" to FenixMenuItem.Passwords,
            "desktop_site" to FenixMenuItem.DesktopSite,
            "find_in_page" to FenixMenuItem.FindInPage,
            "bookmark" to FenixMenuItem.Bookmark,
            "translate" to FenixMenuItem.Translate,
            "site_dark_mode" to FenixMenuItem.SiteDarkMode,
            "add_to_home_screen" to FenixMenuItem.AddToHomeScreen,
            "shortcut" to FenixMenuItem.Shortcut,
            "save_as_pdf" to FenixMenuItem.SaveAsPdf,
            "print" to FenixMenuItem.Print,
            "view_source" to FenixMenuItem.ViewSource,
            "open_in_app" to FenixMenuItem.OpenInApp,
            "save_to_collection" to FenixMenuItem.SaveToCollection,
        )

    /** The tiles Firefox shows. */
    val defaultIds = listOf("history", "bookmarks", "downloads", "passwords")

    private var preferences: SharedPreferences? = null
    private val _ids = MutableStateFlow(defaultIds)

    /** Ids of the tiles to show, in order. */
    val ids: StateFlow<List<String>> = _ids.asStateFlow()

    /** The tiles to show, in order. */
    val items: List<FenixMenuItem>
        get() = _ids.value.mapNotNull { candidates[it] }

    /** Reads the stored choice. Call once when the app starts. */
    fun init(preferences: SharedPreferences) {
        this.preferences = preferences
        _ids.value = sanitize(preferences.getString(PREF_KEY, null)?.split(',') ?: defaultIds)
    }

    /** Stores [ids] as the new tiles; unknown and repeated ids are dropped. */
    fun save(ids: List<String>) {
        val clean = sanitize(ids)
        _ids.value = clean
        preferences?.edit { putString(PREF_KEY, clean.joinToString(",")) }
    }

    /** Goes back to the tiles Firefox shows. */
    fun reset() = save(defaultIds)

    private fun sanitize(ids: List<String>): List<String> =
        ids.map { it.trim() }.filter { it in candidates }.distinct().take(MAX_TILES)
}
