/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.containers

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import mozilla.components.concept.engine.HitResult
import mozilla.components.feature.contextmenu.ContextMenuCandidate
import mozilla.components.feature.tabs.TabsUseCases
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R

/**
 * Containers, the mobile take on Firefox desktop's Multi-Account Containers. A tab opened in a
 * container gets its own GeckoView session context: cookies, local storage, cache and logins are
 * not shared with ordinary tabs or with other containers, so the same site can be signed in to
 * with different accounts side by side.
 *
 * The set is fixed, like desktop's defaults. The context id is the only thing stored with the tab,
 * so names and colours can change without touching saved sessions.
 */
internal object RufoxContainers {

    /**
     * One container.
     *
     * @property contextId The GeckoView session context id stored in the tab.
     * @property nameRes The display name.
     * @property color The colour shown on the tab card, matching desktop's palette.
     * @property icon The icon shown on the tab card.
     */
    data class Container(
        val contextId: String,
        @param:StringRes val nameRes: Int,
        val color: Color,
        @param:DrawableRes val icon: Int,
    )

    val all: List<Container> = listOf(
        Container("rufox-personal", R.string.rufox_container_personal, Color(0xFF37ADFF), iconsR.drawable.mozac_ic_avatar_circle_fill_24),
        Container("rufox-work", R.string.rufox_container_work, Color(0xFFFF9F00), iconsR.drawable.mozac_ic_folder_24),
        Container("rufox-banking", R.string.rufox_container_banking, Color(0xFF51CD00), iconsR.drawable.mozac_ic_credit_card_24),
        Container("rufox-shopping", R.string.rufox_container_shopping, Color(0xFFFF4BDA), R.drawable.rufox_ic_shopping_bag_24),
    )

    /** Returns the container for [contextId], or null for ordinary tabs and unknown ids. */
    fun find(contextId: String?): Container? = contextId?.let { id -> all.firstOrNull { it.contextId == id } }

    /**
     * Shows a list of containers and calls [onPicked] with the chosen one. The container of the
     * current tab, [currentContextId], is left out so the menu always offers a different identity.
     */
    fun showPicker(context: Context, currentContextId: String?, onPicked: (Container) -> Unit) {
        val choices = all.filter { it.contextId != currentContextId }
        val labels: List<CharSequence> = choices.map { container ->
            val name = context.getString(container.nameRes)
            SpannableString("●  $name").apply {
                setSpan(ForegroundColorSpan(container.color.toArgb()), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.rufox_container_picker_title)
            .setItems(labels.toTypedArray()) { dialog, which ->
                dialog.dismiss()
                onPicked(choices[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /**
     * Context menu item "Open link in container". Hidden in private tabs: private browsing already
     * has its own storage that is wiped on close.
     */
    fun createOpenInContainerCandidate(
        context: Context,
        tabsUseCases: TabsUseCases,
    ) = ContextMenuCandidate(
        id = "rufox.contextmenu.open_in_container",
        label = context.getString(R.string.rufox_container_open_link),
        showFor = { tab, hitResult -> !tab.content.private && hitResult.httpLink() != null },
        action = { parent, hitResult ->
            val link = hitResult.httpLink()
            if (link != null) {
                showPicker(context, parent.contextId) { container ->
                    tabsUseCases.addTab(
                        url = link,
                        selectTab = true,
                        startLoading = true,
                        parentId = parent.id,
                        contextId = container.contextId,
                    )
                }
            }
        },
    )

    private fun HitResult.httpLink(): String? {
        val link = when (this) {
            is HitResult.UNKNOWN -> src
            is HitResult.IMAGE_SRC -> uri
            else -> null
        }
        return link?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }
}
