/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose.customize

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import mozilla.components.compose.menu.store.CustomizableMenuAction.MenuStructureChanged
import mozilla.components.compose.menu.store.CustomizableMenuState
import mozilla.components.compose.menu.store.CustomizableMenuStore
import mozilla.components.compose.menu.ui.customize.CustomizeMenuContent
import org.mozilla.fenix.components.menu.MenuBuilder
import org.mozilla.fenix.components.menu.MenuItemProvidersFactory
import org.mozilla.fenix.components.menu.MenuItemsRegistry
import org.mozilla.fenix.components.menu.configuration.BrowserMenuConfiguration
import org.mozilla.fenix.components.menu.configuration.RufoxMenuTiles
import org.mozilla.fenix.components.menu.middleware.CustomizeMenuMiddleware
import org.mozilla.fenix.utils.Settings
import org.mozilla.fenix.components.menu.MenuCustomizationRepository

/**
 * Builds what the menu editor works on: the store of the sections and the previews of the tiles. Shared by the
 * "Customize menu" screen and the editor opened inside the menu itself.
 *
 * @param factory Builds the menu items, for the [org.mozilla.fenix.components.menu.MenuTarget.CustomizeMenu] target.
 * @param repository Where the chosen order and hidden sections are stored.
 * @param settings Used to know where the toolbar is.
 * @param isToolbarAtBottom Whether the toolbar is at the bottom of the screen.
 * @param scope Scope of the screen showing the editor.
 */
internal class RufoxMenuEditor(
    private val factory: MenuItemProvidersFactory,
    private val repository: MenuCustomizationRepository,
    private val settings: Settings,
    private val isToolbarAtBottom: Boolean,
    private val scope: CoroutineScope,
) {
    /** A store of the sections, starting from [initialState]. */
    fun buildStore(initialState: CustomizableMenuState = CustomizableMenuState(emptyList())): CustomizableMenuStore {
        val registry =
            MenuItemsRegistry(
                configuration = BrowserMenuConfiguration.allSections(),
                resolver = factory::buildProviderFor,
            )
        return CustomizableMenuStore(
            initialState = initialState,
            middleware =
                listOf(
                    CustomizeMenuMiddleware(
                        repository = repository,
                        menuBuilder = MenuBuilder(registry),
                        isToolbarAtBottom = isToolbarAtBottom,
                        isExpandedToolbarEnabled = settings.shouldUseExpandedToolbar,
                        scope = scope,
                    )
                ),
        )
    }

    /** The title and icon of every tile that can be picked, taken from the provider of its menu item. */
    fun tilePreviews(): List<RufoxTilePreview> =
        RufoxMenuTiles.candidates.map { (id, item) ->
            RufoxTilePreview(
                id = id,
                item = runCatching { factory.buildProviderFor(item).itemsFlow.value.firstOrNull() }.getOrNull(),
            )
        }

    /** Puts the sections of [store] back in the order Firefox shows them, with none hidden. */
    fun resetSections(store: CustomizableMenuStore) {
        val default =
            BrowserMenuConfiguration.defaultMenuInfo(
                isToolbarAtBottom = isToolbarAtBottom,
                isExpandedToolbarEnabled = settings.shouldUseExpandedToolbar,
            )
        val groups = store.state.menuGroups.associateBy { it.id }
        store.dispatch(
            MenuStructureChanged(
                items = (default.visibleSectionIds + default.hiddenSectionIds).mapNotNull { groups[it] },
                hiddenGroupIds = default.hiddenSectionIds.toSet(),
            ),
        )
    }
}

/**
 * The menu editor: the tiles on top, the sections below. The sections are rebuilt around new tiles in place.
 *
 * @param editor Builds the store and the previews.
 * @param modifier The [Modifier] for the editor.
 * @param initialStore A store kept by the caller across configuration changes, or `null` to build one here.
 */
@Composable
internal fun RufoxMenuEditorContent(
    editor: RufoxMenuEditor,
    modifier: Modifier = Modifier,
    initialStore: CustomizableMenuStore? = null,
) {
    var store by remember(editor) { mutableStateOf(initialStore ?: editor.buildStore()) }
    val tileIds by RufoxMenuTiles.ids.collectAsState()
    val previews = remember(editor) { editor.tilePreviews() }
    Box(modifier = modifier) {
        CustomizeMenuContent(
            store = store,
            modifier = Modifier.fillMaxSize(),
            onResetToDefault = { editor.resetSections(store) },
            header = {
                RufoxMenuTilesEditor(
                    tileIds = tileIds,
                    previews = previews,
                    onTilesChange = { ids ->
                        RufoxMenuTiles.save(ids)
                        store = editor.buildStore(store.state)
                    },
                )
            },
        )
    }
}
