/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.tabstray.ui.tabpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mozilla.components.compose.draggable.ItemInteractionState
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.compose.rememberSwipeToDismissBoxState
import org.mozilla.fenix.containers.RufoxContainers
import org.mozilla.fenix.tabstray.data.TabsTrayItem
import org.mozilla.fenix.tabstray.ui.tabitems.TabGridTabItem
import org.mozilla.fenix.tabstray.ui.tabitems.TabListTabItem
import org.mozilla.fenix.tabstray.ui.tabitems.TabsTrayItemSelectionState

/** Lists open tabs under their container's own name and colour, without mixing browsing modes. */
@Composable
internal fun ContainerTabsPage(
    tabsByContainer: Map<String, List<TabsTrayItem.Tab>>,
    displayTabsInGrid: Boolean,
    onItemClick: (TabsTrayItem) -> Unit,
    onTabClose: (TabsTrayItem.Tab) -> Unit,
    onManageContainers: () -> Unit,
) {
    val containers by RufoxContainers.containers.collectAsState()
    val context = LocalContext.current
    val thumbnailSizePx = with(LocalDensity.current) { 180.dp.roundToPx() }
    val definitions = containers.associateBy { it.contextId }
    val sections = (definitions.keys + tabsByContainer.keys).filter { it in tabsByContainer }
    LazyVerticalGrid(
        columns = if (displayTabsInGrid) GridCells.Adaptive(140.dp) else GridCells.Fixed(1),
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = dimensionResource(R.dimen.tab_tray_list_bottom_padding),
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "manage-containers", span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = onManageContainers) {
                Text(stringResource(R.string.rufox_tray_manage_containers))
            }
        }
        if (sections.isEmpty()) {
            item(key = "no-container-tabs", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.rufox_tray_no_container_tabs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        sections.forEachIndexed { index, contextId ->
            val container = definitions[contextId]
            val tabs = tabsByContainer.getValue(contextId)
            item(key = "container:$contextId", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { heading() },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter =
                            painterResource(
                                container?.icon ?: iconsR.drawable.mozac_ic_fingerprinter_24
                            ),
                        contentDescription = null,
                        tint = container?.color ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text =
                            container?.name(context)
                                ?: stringResource(R.string.rufox_tray_unknown_container, index + 1),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text =
                            pluralStringResource(R.plurals.rufox_tabs_count, tabs.size, tabs.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(tabs, key = { "container-tab:${it.id}" }) { tab ->
                val selection = TabsTrayItemSelectionState(isFocused = tab.isFocused)
                if (displayTabsInGrid) {
                    TabGridTabItem(
                        tab = tab,
                        swipeToDismissBoxState = rememberSwipeToDismissBoxState(id = tab.id),
                        swipingEnabled = true,
                        interactionState = ItemInteractionState(),
                        thumbnailSizePx = thumbnailSizePx,
                        selectionState = selection,
                        onCloseClick = onTabClose,
                        onClick = onItemClick,
                    )
                } else {
                    TabListTabItem(
                        tab = tab,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)),
                        selectionState = selection,
                        onCloseClick = onTabClose,
                        onClick = onItemClick,
                    )
                }
            }
        }
    }
}
