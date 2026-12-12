/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors

internal fun rufoxSettingsSegmentShape(first: Boolean, last: Boolean) =
    RoundedCornerShape(
        topStart = if (first) 24.dp else 4.dp,
        topEnd = if (first) 24.dp else 4.dp,
        bottomStart = if (last) 24.dp else 4.dp,
        bottomEnd = if (last) 24.dp else 4.dp,
    )

/** Applies the same segmented surface as [RufoxPreferenceStyle] to non-Preference layouts. */
internal fun styleRufoxSettingsRows(vararg rows: View) {
    val visible = rows.filter { it.isVisible }
    visible.forEachIndexed { index, row ->
        val density = row.resources.displayMetrics.density
        val top = (if (index == 0) 24 else 4) * density
        val bottom = (if (index == visible.lastIndex) 24 else 4) * density
        fun shape(color: Int) =
            GradientDrawable().apply {
                setColor(color)
                cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            }
        val surface = MaterialColors.getColor(row, materialR.attr.colorSurfaceContainerHigh, Color.TRANSPARENT)
        val selected = MaterialColors.getColor(row, materialR.attr.colorSecondaryContainer, surface)
        val ripple = MaterialColors.getColor(row, android.R.attr.colorControlHighlight, Color.TRANSPARENT)
        val states =
            StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_checked, android.R.attr.state_enabled), shape(selected))
                addState(intArrayOf(android.R.attr.state_activated, android.R.attr.state_enabled), shape(selected))
                addState(intArrayOf(), shape(surface))
            }
        val start = row.paddingStart
        val end = row.paddingEnd
        val paddingTop = row.paddingTop
        val paddingBottom = row.paddingBottom
        row.background = RippleDrawable(ColorStateList.valueOf(ripple), states, shape(Color.WHITE))
        row.updatePaddingRelative(start = start, end = end, top = paddingTop, bottom = paddingBottom)
        row.minimumHeight = row.minimumHeight.coerceAtLeast((48 * density).toInt())
        if (row.layoutParams is ViewGroup.MarginLayoutParams) {
            row.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = (16 * density).toInt()
                marginEnd = (16 * density).toInt()
                bottomMargin = (if (index == visible.lastIndex) 12 * density else 3 * density).toInt()
            }
        }
    }
}
