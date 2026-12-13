/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.feature.contextmenu

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import mozilla.components.ui.icons.R as iconsR

internal fun TextView.bindExpressiveStyle(id: String, isFirst: Boolean, isLast: Boolean) {
    setCompoundDrawablesRelativeWithIntrinsicBounds(contextMenuIcon(id), 0, 0, 0)
    val large = resources.getDimension(R.dimen.mozac_contextmenu_group_corner)
    val small = resources.getDimension(R.dimen.mozac_contextmenu_item_corner)
    val top = if (isFirst) large else small
    val bottom = if (isLast) large else small
    val foreground = textColors.defaultColor
    val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
    fun roundedDrawable(color: Int) =
        GradientDrawable().apply {
            cornerRadii = radii
            setColor(color)
        }

    background =
        RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(foreground, 32)),
            roundedDrawable(ColorUtils.setAlphaComponent(foreground, 18)),
            roundedDrawable(ColorUtils.setAlphaComponent(foreground, 255)),
        )
}

@DrawableRes
internal fun contextMenuIcon(id: String): Int =
    when (id.removePrefix("mozac.feature.contextmenu.")) {
        "open_in_new_tab" -> iconsR.drawable.mozac_ic_tab_24
        "open_in_private_tab" -> iconsR.drawable.mozac_ic_private_mode_24
        "open_in_external_app" -> iconsR.drawable.mozac_ic_external_link_24
        "rufox.contextmenu.open_in_container" -> iconsR.drawable.mozac_ic_folder_arrow_right_24
        "fenix.contextmenu.open_with_google_lens" -> iconsR.drawable.mozac_ic_logo_google_lens_24
        "open_image_in_new_tab" -> iconsR.drawable.mozac_ic_image_24
        "add_to_contact" -> iconsR.drawable.mozac_ic_plus_24
        "share_email",
        "share_image",
        "share_link" -> iconsR.drawable.mozac_ic_share_android_24
        "copy_email_address",
        "copy_image",
        "copy_link_text" -> iconsR.drawable.mozac_ic_copy_24
        "copy_link",
        "copy_image_location" -> iconsR.drawable.mozac_ic_link_24
        "download_link",
        "save_image",
        "save_video" -> iconsR.drawable.mozac_ic_download_24
        else -> iconsR.drawable.mozac_ic_more_horizontal_round_24
    }
