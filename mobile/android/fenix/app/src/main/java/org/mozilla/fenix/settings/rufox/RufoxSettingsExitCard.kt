package org.mozilla.fenix.settings.rufox

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors
import java.util.WeakHashMap

object RufoxSettingsExitCard : FragmentManager.FragmentLifecycleCallbacks() {

    private val running = WeakHashMap<View, ValueAnimator>()
    private val standardInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
        if (!isSettingsSection(f)) return
        ensureOpaqueBackground(v)
    }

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
        if (fragment is DialogFragment) return false
        if (fragment is PreferenceFragmentCompat) return true
        val name = fragment.javaClass.name
        if (name == "org.mozilla.fenix.addons.WebExtensionActionPopupFragment") return false
        return name.startsWith("org.mozilla.fenix.settings.") ||
            name.startsWith("org.mozilla.fenix.translations.settings.") ||
            name.startsWith("org.mozilla.fenix.translations.preferences.") ||
            name.startsWith("org.mozilla.fenix.addons.") ||
            name.startsWith("org.mozilla.fenix.exceptions.") ||
            name.startsWith("org.mozilla.fenix.trackingprotection.") ||
            name == "org.mozilla.fenix.home.rufox.RufoxHomeSettingsFragment" ||
            name == "org.mozilla.fenix.darkmode.RufoxDarkModeFragment" ||
            name == "org.mozilla.fenix.debuglog.RufoxDebugLogFragment" ||
            name == "org.mozilla.fenix.components.menu.compose.customize.CustomizeMenuFragment" ||
            name == "org.mozilla.fenix.crashes.CrashListFragment" ||
            name == "org.mozilla.fenix.iconpicker.ui.AppIconSelectionFragment" ||
            name == "org.mozilla.fenix.nimbus.NimbusExperimentsFragment"
    }

    private fun isReducedMotion(context: Context): Boolean {
        val resolver = context.contentResolver
        return Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f ||
            Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    private fun ensureOpaqueBackground(view: View) {
        if (view.background == null) {
            val surface = resolveSurfaceColor(view.context)
            if (surface != Color.TRANSPARENT) {
                view.setBackgroundColor(surface)
            }
        }
    }

    private fun animateLeavingCard(view: View) {
        running.remove(view)?.cancel()
        val context = view.context
        val density = context.resources.displayMetrics.density
        val maxRadius = CARD_RADIUS_DP * density
        val strokeWidth = (1f * density).toInt().coerceAtLeast(1)

        ensureOpaqueBackground(view)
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

    private fun resolveSurfaceColor(context: Context): Int =
        MaterialColors.getColor(context, android.R.attr.colorBackground, Color.TRANSPARENT)

    private const val CARD_RADIUS_DP = 28f
    private const val CARD_ELEVATION_DP = 12f
    private const val EXIT_DURATION_MS = 350L
    private const val FULL_ALPHA = 255
    private const val FALLBACK_OUTLINE = 0x55808080
}
