package org.mozilla.fenix.library.history

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import com.google.android.material.R as materialR

internal fun applyRufoxHistoryCard(
    view: View,
    topRadiusDp: Float,
    bottomRadiusDp: Float,
    isSelected: Boolean,
    horizontalMarginDp: Int = 16,
    bottomMarginDp: Int = 3,
    topMarginDp: Int = 0,
) {
    val context = view.context
    val density = context.resources.displayMetrics.density
    val top = topRadiusDp * density
    val bottom = bottomRadiusDp * density
    val radii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)

    val fillAttr = if (isSelected) materialR.attr.colorSecondaryContainer else materialR.attr.colorSurfaceContainerHigh
    val fillColor = resolveThemeColor(context, fillAttr, 0xFF2B2930.toInt())
    val rippleColor = resolveThemeColor(context, androidx.appcompat.R.attr.colorControlHighlight, 0x22808080)

    val content =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(fillColor)
        }
    val mask =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = radii
            setColor(0xFFFFFFFF.toInt())
        }
    view.background = RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    view.clipToOutline = true

    val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val sidePx = (horizontalMarginDp * density).toInt()
    val topPx = (topMarginDp * density).toInt()
    val bottomPx = (bottomMarginDp * density).toInt()
    if (
        params.marginStart != sidePx ||
            params.marginEnd != sidePx ||
            params.topMargin != topPx ||
            params.bottomMargin != bottomPx
    ) {
        params.marginStart = sidePx
        params.marginEnd = sidePx
        params.topMargin = topPx
        params.bottomMargin = bottomPx
        view.layoutParams = params
    }
}

private fun resolveThemeColor(context: android.content.Context, attr: Int, fallback: Int): Int {
    val value = TypedValue()
    return if (context.theme.resolveAttribute(attr, value, true)) value.data else fallback
}
