/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.menu.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.containers.RufoxContainers
import org.mozilla.fenix.containers.displayName
import org.mozilla.fenix.utils.rufoxPressScale

/**
 * The page the menu was opened on, at the top of the menu: its site, whether the connection is secure and which
 * container it is in, with a button that copies its link.
 *
 * @param url The address of the page.
 * @param isSecure Whether the page was loaded over a secure connection.
 * @param contextId The container of the tab, if any.
 * @param isPrivate Whether the tab is private, so its icon is not stored.
 * @param onLinkCopied Called after a successful copy.
 * @param modifier The [Modifier] for the card.
 */
@Composable
internal fun RufoxMenuSiteCard(
    url: String,
    isSecure: Boolean,
    contextId: String?,
    isPrivate: Boolean,
    onLinkCopied: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val host = remember(url) { runCatching { java.net.URI(url).host }.getOrNull()?.removePrefix("www.") ?: url }
    val container = RufoxContainers.find(contextId)
    val context = LocalContext.current
    val copy = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Favicon(url = url, size = 32.dp, isPrivate = isPrivate, shape = RoundedCornerShape(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = host,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter =
                            painterResource(
                                if (isSecure) iconsR.drawable.mozac_ic_lock_20
                                else iconsR.drawable.mozac_ic_lock_slash_16
                            ),
                        contentDescription = null,
                        tint = if (isSecure) colors.primary else colors.error,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text =
                            stringResource(
                                if (isSecure) R.string.rufox_menu_site_secure else R.string.rufox_menu_site_insecure
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (container != null) {
                        Text(text = "·", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Text(
                            text = container.displayName(),
                            style = MaterialTheme.typography.bodySmall,
                            color = container.color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            FilledTonalIconButton(
                onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.let { clipboard ->
                        val clip = ClipData.newPlainText(context.getString(R.string.rufox_menu_copy_link), url)
                        if (isPrivate) {
                            clip.description.extras =
                                PersistableBundle().apply {
                                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                                }
                        }
                        val copied =
                            try {
                                clipboard.setPrimaryClip(clip)
                                true
                            } catch (_: SecurityException) {
                                false
                            }
                        if (copied) onLinkCopied()
                    }
                },
                interactionSource = copy,
                modifier = Modifier.rufoxPressScale(copy, pressedScale = 0.88f),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_link_24),
                    contentDescription = stringResource(R.string.rufox_menu_copy_link),
                )
            }
        }
    }
}
