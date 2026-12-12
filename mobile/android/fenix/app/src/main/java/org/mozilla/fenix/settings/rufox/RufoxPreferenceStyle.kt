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
import org.mozilla.fenix.settings.TrackingProtectionFragment

/**
 * Material 3 Expressive look for every settings screen built from preferences: the items of a section sit on one
 * rounded card, split by thin gaps, with large corners at the ends of the card and small ones between items. Registered
 * once on the activity's fragment manager.
 */
object RufoxPreferenceStyle : FragmentManager.FragmentLifecycleCallbacks() {

    override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
        val fragment = f as? PreferenceFragmentCompat ?: return
        val list = fragment.listView ?: return
        // The cards already split the sections, so the lines between them only add noise.
        fragment.setDivider(null)
        fragment.preferenceScreen?.let(::alignToCard)
        if ((0 until list.itemDecorationCount).any { list.getItemDecorationAt(it) is CardDecoration }) return
        val breakBefore =
            if (fragment is TrackingProtectionFragment) {
                ETP_CARD_STARTS.map(list.context::getString).toSet()
            } else {
                emptySet()
            }
        list.addItemDecoration(CardDecoration(list.context, breakBefore))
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
    private class CardDecoration(
        context: Context,
        private val breakBefore: Set<String>,
    ) : RecyclerView.ItemDecoration() {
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
            val first = parent.startsCard(position)
            val last = parent.startsCard(position + 1)
            outRect.left = side
            outRect.right = side
            outRect.bottom = if (last) after else gap
            // Items that indent themselves with margins sit inside the card, so their ripple is not clipped to it.
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            val hasMargins =
                params != null &&
                    (params.leftMargin != 0 ||
                        params.rightMargin != 0 ||
                        params.topMargin != 0 ||
                        params.bottomMargin != 0)
            view.outlineProvider =
                if (hasMargins) ViewOutlineProvider.BACKGROUND else CardOutline(first, last, outer, inner)
            view.clipToOutline = !hasMargins
        }

        override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                val position = parent.getChildAdapterPosition(child)
                if (position == RecyclerView.NO_POSITION || !parent.isCard(position)) continue
                val first = parent.startsCard(position)
                val last = parent.startsCard(position + 1)
                val top = if (first) outer else inner
                val bottom = if (last) outer else inner
                // Firefox's own layouts indent or space some items with margins: the card covers them too, so
                // it stays whole and the gaps between cards stay even.
                val params = child.layoutParams as? ViewGroup.MarginLayoutParams
                rect.set(
                    (child.left - (params?.leftMargin ?: 0)).toFloat(),
                    child.top - (params?.topMargin ?: 0) + child.translationY,
                    (child.right + (params?.rightMargin ?: 0)).toFloat(),
                    child.bottom + (params?.bottomMargin ?: 0) + child.translationY,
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

        private fun RecyclerView.startsCard(position: Int): Boolean {
            if (!isCard(position) || !isCard(position - 1)) return true
            val adapter = adapter as? PreferenceGroupAdapter ?: return true
            return adapter.getItem(position)?.key?.let { it in breakBefore } == true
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

    private val ETP_CARD_STARTS =
        listOf(
            R.string.pref_key_tracking_protection,
            R.string.pref_key_tracking_protection_standard_option,
            R.string.pref_key_tracking_protection_strict_default,
            R.string.pref_key_tracking_protection_custom_option,
            R.string.pref_key_tracking_protection_exceptions,
        )
    private val DECOR_LAYOUTS =
        setOf(
            R.layout.preference_spacer,
            R.layout.preference_divider,
            R.layout.tracking_protection_learn_more_preference,
        )
    private const val OUTER_RADIUS_DP = 24f
    private const val INNER_RADIUS_DP = 4f
    private const val SIDE_MARGIN_DP = 16f
    private const val GAP_DP = 3f
    private const val AFTER_CARD_DP = 12f
    private const val FULL_ALPHA = 255
    private const val FALLBACK_COLOR = 0x14808080
}
