package org.mozilla.fenix.settings.rufox

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors
import java.util.WeakHashMap

object RufoxSettingsExitCard : FragmentManager.FragmentLifecycleCallbacks() {

    private val running = WeakHashMap<View, ValueAnimator>()
    private val standardInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    override fun onFragmentPaused(fm: FragmentManager, f: Fragment) {
        if (!f.isRemoving) return
        val activity = f.activity ?: return
        if (activity.isChangingConfigurations) return
        if (!isSettingsSection(f)) return
        if (isReducedMotion(activity)) return
        val view = f.view ?: return
        if (view.width <= 0 || view.height <= 0) return
        animateLeavingCard(view)
    }

    override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) {
        val view = f.view ?: return
        running.remove(view)?.cancel()
    }

    private fun isSettingsSection(fragment: Fragment): Boolean {
        if (fragment is PreferenceFragmentCompat) return true
        val name = fragment.javaClass.name
        return name.startsWith("org.mozilla.fenix.settings.") ||
            name.startsWith("org.mozilla.fenix.translations.settings.") ||
            name.startsWith("org.mozilla.fenix.translations.preferences.") ||
            name == "org.mozilla.fenix.home.rufox.RufoxHomeSettingsFragment" ||
            name == "org.mozilla.fenix.debuglog.RufoxDebugLogFragment"
    }

    private fun isReducedMotion(context: Context): Boolean {
        val resolver = context.contentResolver
        return Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f ||
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    private fun animateLeavingCard(view: View) {
        running.remove(view)?.cancel()
        val context = view.context
        val density = context.resources.displayMetrics.density
        val maxRadius = CARD_RADIUS_DP * density
        val strokeWidth = (1f * density).toInt().coerceAtLeast(1)

        if (view.background == null) {
            val surface = resolveSurfaceColor(context)
            if (surface != Color.TRANSPARENT) {
                view.setBackgroundColor(surface)
            }
        }
        view.translationZ = CARD_ELEVATION_DP * density

        val outlineColor =
            MaterialColors.getColor(context, materialR.attr.colorOutlineVariant, FALLBACK_OUTLINE)
        val borderDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(Color.TRANSPARENT)
                setStroke(strokeWidth, outlineColor)
                cornerRadius = 0f
                alpha = 0
                setBounds(0, 0, view.width, view.height)
            }
        view.overlay.add(borderDrawable)

        var currentRadius = 0f
        view.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(target: View, outline: Outline) {
                    outline.setRoundRect(0, 0, target.width, target.height, currentRadius)
                }
            }
        view.clipToOutline = true

        val animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = EXIT_DURATION_MS
                interpolator = standardInterpolator
                addUpdateListener { anim ->
                    val fraction = anim.animatedValue as Float
                    currentRadius = maxRadius * fraction
                    view.invalidateOutline()
                    borderDrawable.cornerRadius = currentRadius
                    borderDrawable.alpha = (FULL_ALPHA * fraction).toInt()
                    borderDrawable.setBounds(0, 0, view.width, view.height)
                }
                doOnEnd {
                    running.remove(view)
                    view.overlay.remove(borderDrawable)
                }
            }
        running[view] = animator
        animator.start()
    }

    private fun resolveSurfaceColor(context: Context): Int {
        val typed = TypedValue()
        return if (context.theme.resolveAttribute(android.R.attr.colorBackground, typed, true)) {
            typed.data
        } else {
            Color.TRANSPARENT
        }
    }

    private const val CARD_RADIUS_DP = 28f
    private const val CARD_ELEVATION_DP = 12f
    private const val EXIT_DURATION_MS = 350L
    private const val FULL_ALPHA = 255
    private const val FALLBACK_OUTLINE = 0x55808080
}
