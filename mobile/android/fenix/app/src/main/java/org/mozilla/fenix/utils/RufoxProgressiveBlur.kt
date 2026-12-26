package org.mozilla.fenix.utils

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.Toolbar
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors
import java.util.WeakHashMap
import kotlin.math.abs
import org.mozilla.fenix.R

@Composable
internal fun rufoxGlassBorder(width: Dp = 1.dp): BorderStroke {
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val mid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val subtle = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.16f)
    return BorderStroke(
        width = width,
        brush = Brush.verticalGradient(listOf(highlight, mid, subtle)),
    )
}

internal object RufoxHeaderScrollChrome {
    private class ToolbarState(
        val drawable: ToolbarChromeDrawable,
        var progress: Float = -1f,
    )

    private class ScrollAttachment(
        val listener: RecyclerView.OnScrollListener,
        val fadeDecoration: TopFadeDecoration,
    )

    private val toolbarStates = WeakHashMap<Toolbar, ToolbarState>()
    private val attachments = WeakHashMap<RecyclerView, ScrollAttachment>()

    fun attach(fragment: Fragment, rootView: View) {
        val toolbar = fragment.activity?.findViewById<Toolbar>(R.id.navigationToolbar) ?: return
        applyProgress(toolbar, 0f)
        val recyclerView =
            (fragment as? PreferenceFragmentCompat)?.listView
                ?: findFirstRecyclerView(rootView)
                ?: return
        detachFrom(recyclerView)

        val density = rootView.resources.displayMetrics.density
        val scrollThresholdPx = (SCROLL_THRESHOLD_DP * density).coerceAtLeast(1f)
        val fadeDecoration = TopFadeDecoration(density)
        recyclerView.addItemDecoration(fadeDecoration)

        val listener =
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    val activeToolbar = fragment.activity?.findViewById<Toolbar>(R.id.navigationToolbar) ?: return
                    val offset = rv.computeVerticalScrollOffset().coerceAtLeast(0)
                    val progress = (offset / scrollThresholdPx).coerceIn(0f, 1f)
                    val bgColor = applyProgress(activeToolbar, progress)
                    fadeDecoration.update(progress, bgColor)
                }
            }
        attachments[recyclerView] = ScrollAttachment(listener, fadeDecoration)
        recyclerView.addOnScrollListener(listener)
    }

    fun refresh(fragment: Fragment) {
        val toolbar = fragment.activity?.findViewById<Toolbar>(R.id.navigationToolbar) ?: return
        val rootView = fragment.view ?: return
        val recyclerView =
            (fragment as? PreferenceFragmentCompat)?.listView
                ?: findFirstRecyclerView(rootView)
        if (recyclerView == null) {
            applyProgress(toolbar, 0f)
            return
        }
        val scrollThresholdPx = (SCROLL_THRESHOLD_DP * rootView.resources.displayMetrics.density).coerceAtLeast(1f)
        val offset = recyclerView.computeVerticalScrollOffset().coerceAtLeast(0)
        val progress = (offset / scrollThresholdPx).coerceIn(0f, 1f)
        val bgColor = applyProgress(toolbar, progress)
        attachments[recyclerView]?.fadeDecoration?.update(progress, bgColor)
        recyclerView.invalidate()
    }

    fun detach(fragment: Fragment) {
        val rootView = fragment.view ?: return
        val recyclerView =
            (fragment as? PreferenceFragmentCompat)?.listView
                ?: findFirstRecyclerView(rootView)
                ?: return
        detachFrom(recyclerView)
    }

    private fun detachFrom(recyclerView: RecyclerView) {
        attachments.remove(recyclerView)?.let { old ->
            recyclerView.removeOnScrollListener(old.listener)
            recyclerView.removeItemDecoration(old.fadeDecoration)
        }
    }

    private fun applyProgress(toolbar: Toolbar, progress: Float): Int {
        val clamped = progress.coerceIn(0f, 1f)
        val density = toolbar.resources.displayMetrics.density
        val surface = MaterialColors.getColor(toolbar, materialR.attr.colorSurface, Color.TRANSPARENT)
        val elevated = MaterialColors.getColor(toolbar, materialR.attr.colorSurfaceContainerHigh, surface)
        val rimBase = MaterialColors.getColor(toolbar, materialR.attr.colorOutlineVariant, Color.TRANSPARENT)
        val blendedBg = ColorUtils.blendARGB(surface, elevated, clamped * ELEVATION_TINT_WEIGHT)

        val state =
            toolbarStates.getOrPut(toolbar) {
                val strokePx = (1f * density).toInt().coerceAtLeast(1)
                ToolbarState(ToolbarChromeDrawable(strokePx))
            }
        if (toolbar.background !== state.drawable) {
            toolbar.background = state.drawable
            state.progress = -1f
        }
        if (abs(clamped - state.progress) < PROGRESS_EPSILON && state.drawable.color == blendedBg) {
            return blendedBg
        }
        state.progress = clamped
        val rimAlpha = (Color.alpha(rimBase) * clamped * RIM_MAX_ALPHA).toInt().coerceIn(0, 255)
        val rimColor = ColorUtils.setAlphaComponent(rimBase, rimAlpha)
        state.drawable.update(blendedBg, rimColor)
        toolbar.elevation = MAX_ELEVATION_DP * density * clamped
        return blendedBg
    }

    private fun findFirstRecyclerView(view: View): RecyclerView? {
        if (view is RecyclerView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findFirstRecyclerView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private class ToolbarChromeDrawable(private val strokePx: Int) : ColorDrawable() {
        private val rimPaint = Paint()

        fun update(backgroundColor: Int, rimColor: Int) {
            color = backgroundColor
            rimPaint.color = rimColor
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            super.draw(canvas)
            val b = bounds
            if (!b.isEmpty && Color.alpha(rimPaint.color) > 0) {
                canvas.drawRect(
                    b.left.toFloat(),
                    (b.bottom - strokePx).toFloat(),
                    b.right.toFloat(),
                    b.bottom.toFloat(),
                    rimPaint,
                )
            }
        }
    }

    private class TopFadeDecoration(density: Float) : RecyclerView.ItemDecoration() {
        private val fadeHeightPx = (FADE_HEIGHT_DP * density).coerceAtLeast(1f)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var cachedColor: Int = Color.TRANSPARENT
        private var cachedAlpha: Float = 0f

        fun update(progress: Float, color: Int) {
            val clamped = progress.coerceIn(0f, 1f)
            if (color != cachedColor) {
                cachedColor = color
                val colors =
                    IntArray(HEADER_FADE_ALPHAS.size) { idx ->
                        val a = (255f * HEADER_FADE_ALPHAS[idx]).toInt().coerceIn(0, 255)
                        ColorUtils.setAlphaComponent(color, a)
                    }
                paint.shader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        fadeHeightPx,
                        colors,
                        HEADER_FADE_POSITIONS,
                        Shader.TileMode.CLAMP,
                    )
            }
            cachedAlpha = clamped
        }

        override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            if (cachedAlpha <= PROGRESS_EPSILON || paint.shader == null) return
            paint.alpha = (255f * cachedAlpha * TOP_FADE_STRENGTH).toInt().coerceIn(0, 255)
            c.drawRect(0f, 0f, parent.width.toFloat(), fadeHeightPx, paint)
        }
    }

    private val HEADER_FADE_ALPHAS = floatArrayOf(1f, 0.89f, 0.67f, 0.43f, 0.19f, 0.05f, 0f)
    private val HEADER_FADE_POSITIONS = floatArrayOf(0f, 0.3f, 0.5f, 0.68f, 0.84f, 0.94f, 1f)
    private const val SCROLL_THRESHOLD_DP = 24f
    private const val FADE_HEIGHT_DP = 18f
    private const val MAX_ELEVATION_DP = 3f
    private const val ELEVATION_TINT_WEIGHT = 0.72f
    private const val RIM_MAX_ALPHA = 0.55f
    private const val TOP_FADE_STRENGTH = 0.82f
    private const val PROGRESS_EPSILON = 0.01f
}
