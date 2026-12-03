/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as materialR
import java.util.Collections
import java.util.WeakHashMap
import org.mozilla.fenix.R

/**
 * Material 3 Expressive look for every settings screen built from preferences: the items of a section
 * sit on one rounded card, split by thin gaps, with large corners at the ends of the card and small
 * ones between items. Registered once on the activity's fragment manager.
 */
object RufoxPreferenceStyle : FragmentManager.FragmentLifecycleCallbacks() {

    override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
        val fragment = f as? PreferenceFragmentCompat ?: return
        val list = fragment.listView ?: return
        // The cards already split the sections, so the lines between them only add noise.
        fragment.setDivider(null)
        fragment.preferenceScreen?.let(::alignToCard)
        if ((0 until list.itemDecorationCount).any { list.getItemDecorationAt(it) is CardDecoration }) return
        list.addItemDecoration(CardDecoration(list.context))
    }

    /** Items without an icon start their text at the card's edge instead of leaving room for one. */
    private fun alignToCard(group: PreferenceGroup) {
        for (i in 0 until group.preferenceCount) {
            val preference = group.getPreference(i)
            if (preference.icon == null) preference.isIconSpaceReserved = false
            if (preference is PreferenceGroup) alignToCard(preference)
        }
    }

    @SuppressLint("RestrictedApi")
    private class CardDecoration(context: Context) : RecyclerView.ItemDecoration() {
        private val density = context.resources.displayMetrics.density
        private val outer = OUTER_RADIUS_DP * density
        private val inner = INNER_RADIUS_DP * density
        private val side = (SIDE_MARGIN_DP * density).toInt()
        private val gap = (GAP_DP * density).toInt()
        private val after = (AFTER_CARD_DP * density).toInt()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor(context) }
        private val path = Path()
        private val adjusted: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())
        private val rect = RectF()

        override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
            val position = parent.getChildAdapterPosition(view)
            if (position != RecyclerView.NO_POSITION && parent.isHeader(position)) alignHeader(view)
            if (position == RecyclerView.NO_POSITION || !parent.isCard(position)) {
                view.clipToOutline = false
                view.outlineProvider = ViewOutlineProvider.BACKGROUND
                return
            }
            foldMargins(view)
            val first = !parent.isCard(position - 1)
            val last = !parent.isCard(position + 1)
            outRect.left = side
            outRect.right = side
            outRect.bottom = if (last) after else gap
            view.outlineProvider = CardOutline(first, last, outer, inner)
            view.clipToOutline = true
        }

        override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                val position = parent.getChildAdapterPosition(child)
                if (position == RecyclerView.NO_POSITION || !parent.isCard(position)) continue
                val first = !parent.isCard(position - 1)
                val last = !parent.isCard(position + 1)
                val top = if (first) outer else inner
                val bottom = if (last) outer else inner
                rect.set(
                    child.left.toFloat(),
                    child.top + child.translationY,
                    child.right.toFloat(),
                    child.bottom + child.translationY,
                )
                path.reset()
                path.addRoundRect(
                    rect,
                    floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom),
                    Path.Direction.CW,
                )
                paint.alpha = (child.alpha * FULL_ALPHA).toInt()
                c.drawPath(path, paint)
            }
        }

        private fun RecyclerView.isCard(position: Int): Boolean {
            val adapter = adapter as? PreferenceGroupAdapter ?: return false
            if (position < 0 || position >= adapter.itemCount) return false
            val preference = adapter.getItem(position) ?: return false
            return preference !is PreferenceCategory && preference.layoutResource !in DECOR_LAYOUTS
        }

        private fun RecyclerView.isHeader(position: Int): Boolean {
            val adapter = adapter as? PreferenceGroupAdapter ?: return false
            if (position < 0 || position >= adapter.itemCount) return false
            return adapter.getItem(position) is PreferenceCategory
        }

        /** Headings drawn by Firefox's own layouts start where the cards start, like the standard ones. */
        private fun alignHeader(view: View) {
            if (view !is TextView || !adjusted.add(view)) return
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            params.marginStart = side
            params.marginEnd = side
        }

        /**
         * Some Firefox layouts indent or space their items with margins, which would leave holes in the card and
         * make the gaps uneven. The margins become padding, so the item fills its part of the card and keeps its
         * content where it was.
         */
        private fun foldMargins(view: View) {
            if (!adjusted.add(view)) return
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            val start = params.marginStart
            val end = params.marginEnd
            val top = params.topMargin
            val bottom = params.bottomMargin
            if (start == 0 && end == 0 && top == 0 && bottom == 0) return

            val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
            when (val background = view.background) {
                null, is RippleDrawable -> Unit
                is ColorDrawable -> view.background = null
                else ->
                    view.background =
                        InsetDrawable(background, if (rtl) end else start, top, if (rtl) start else end, bottom)
            }
            view.setPaddingRelative(
                view.paddingStart + start,
                view.paddingTop + top,
                view.paddingEnd + end,
                view.paddingBottom + bottom,
            )
            params.setMargins(0, 0, 0, 0)
            params.marginStart = 0
            params.marginEnd = 0
        }

        private fun cardColor(context: Context): Int {
            val value = TypedValue()
            return if (context.theme.resolveAttribute(materialR.attr.colorSurfaceContainerHigh, value, true)) {
                value.data
            } else {
                FALLBACK_COLOR
            }
        }
    }

    /** Clips the ripple of an item to its part of the card: large corners only at the card's ends. */
    private class CardOutline(
        private val first: Boolean,
        private val last: Boolean,
        private val outer: Float,
        private val inner: Float,
    ) : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val w = view.width
            val h = view.height
            val extra = outer.toInt()
            when {
                first && last -> outline.setRoundRect(0, 0, w, h, outer)
                first -> outline.setRoundRect(0, 0, w, h + extra, outer)
                last -> outline.setRoundRect(0, -extra, w, h, outer)
                else -> outline.setRoundRect(0, 0, w, h, inner)
            }
        }
    }

    private val DECOR_LAYOUTS = setOf(R.layout.preference_spacer, R.layout.preference_divider)
    private const val OUTER_RADIUS_DP = 24f
    private const val INNER_RADIUS_DP = 4f
    private const val SIDE_MARGIN_DP = 16f
    private const val GAP_DP = 3f
    private const val AFTER_CARD_DP = 12f
    private const val FULL_ALPHA = 255
    private const val FALLBACK_COLOR = 0x14808080
}
