/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.containers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import mozilla.components.browser.state.selector.findTab
import org.mozilla.fenix.FenixApplication
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme

/**
 * Looks up the container of a tab. A tab's container never changes, so the lookup runs once per
 * tab id. Returns null for ordinary tabs and in previews.
 */
@Composable
internal fun rememberRufoxContainer(tabId: String): RufoxContainers.Container? {
    if (LocalInspectionMode.current) return null
    val context = LocalContext.current
    val contextId = remember(tabId) {
        val store = (context.applicationContext as? FenixApplication)?.components?.core?.store
        store?.state?.findTab(tabId)?.contextId
    } ?: return null
    // Followed, so a renamed or recoloured container shows up on open tabs right away.
    val containers by RufoxContainers.containers.collectAsState()
    return containers.firstOrNull { it.contextId == contextId }
}

/**
 * A thin coloured line marking a tab that lives in a container. Draws nothing for ordinary tabs.
 *
 * @param tabId The id of the tab in the browser store.
 * @param modifier The [Modifier] applied to the line.
 */
@Composable
internal fun RufoxContainerStripe(tabId: String, modifier: Modifier = Modifier) {
    val container = rememberRufoxContainer(tabId) ?: return
    Box(modifier = modifier.fillMaxWidth().height(3.dp).background(container.color))
}

/**
 * A round badge with the container's icon on its colour, so a container tab can be told apart
 * at a glance even when the colour alone is hard to notice.
 *
 * @param container The container to show.
 * @param modifier The [Modifier] applied to the badge.
 * @param size The diameter of the badge.
 */
@Composable
internal fun RufoxContainerBadge(
    container: RufoxContainers.Container,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Box(
        modifier = modifier.size(size).background(container.color.copy(alpha = BADGE_TINT_ALPHA), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(container.icon),
            contentDescription = stringResource(R.string.rufox_container_badge_description, container.displayName()),
            tint = container.color,
            modifier = Modifier.size(size * ICON_SCALE),
        )
    }
}

/**
 * The badge plus the container's name, for places with room for a label. Draws nothing for
 * ordinary tabs.
 *
 * @param tabId The id of the tab in the browser store.
 * @param modifier The [Modifier] applied to the row.
 */
@Composable
internal fun RufoxContainerLabel(tabId: String, modifier: Modifier = Modifier) {
    val container = rememberRufoxContainer(tabId) ?: return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        RufoxContainerBadge(container = container, size = 16.dp)
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = container.displayName(),
            color = container.color,
            style = FirefoxTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val ICON_SCALE = 0.62f
private const val BADGE_TINT_ALPHA = 0.2f
