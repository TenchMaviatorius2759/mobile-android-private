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
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import androidx.activity.BackEventCompat
import androidx.core.animation.doOnEnd
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.R as materialR
import com.google.android.material.color.MaterialColors
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.sign
import org.mozilla.fenix.utils.RufoxHaptics
import org.mozilla.fenix.utils.RufoxHeaderScrollChrome

object RufoxSettingsExitCard : FragmentManager.FragmentLifecycleCallbacks() {

    private class PredictiveSession(
        val view: View,
        val initialTouchY: Float,
        val swipeEdge: Int,
        val borderDrawable: GradientDrawable,
        var currentRadius: Float = 0f,
        var currentScale: Float = 1f,
        var currentTx: Float = 0f,
        var currentTy: Float = 0f,
        var currentAlpha: Int = 0,
        var crossedThreshold: Boolean = false,
        var consumedByExit: Boolean = false,
    )

    private val running = WeakHashMap<View, ValueAnimator>()
    private val standardInterpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val gestureInterpolator = PathInterpolator(0.1f, 0.1f, 0f, 1f)
    private val verticalInterpolator = DecelerateInterpolator()
    private var predictiveSession: PredictiveSession? = null

    override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
        if (!isCardBackFragment(f)) return
        ensureOpaqueBackground(v)
        RufoxHeaderScrollChrome.attach(f, v)
    }

    override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
        if (!isCardBackFragment(f)) return
        RufoxHeaderScrollChrome.refresh(f)
    }

    override fun onFragmentPaused(fm: FragmentManager, f: Fragment) {
        if (!f.isRemoving) return
        val activity = f.activity ?: return
        if (activity.isChangingConfigurations) return
        val view = f.view ?: return
        val session = predictiveSession?.takeIf { it.view === view }
        if (session != null) {
            session.consumedByExit = true
            predictiveSession = null
        }
        if (!isCardBackFragment(f)) {
            if (session != null) cleanupView(session.view, session.borderDrawable)
            return
        }
        if (isReducedMotion(activity)) {
            if (session != null) cleanupView(session.view, session.borderDrawable)
            return
        }
        if (view.width <= 0 || view.height <= 0) {
            if (session != null) cleanupView(session.view, session.borderDrawable)
            return
        }
        animateLeavingCard(view, session)
    }

    override fun onFragmentViewDestroyed(fm: FragmentManager, f: Fragment) {
        if (isCardBackFragment(f)) {
            RufoxHeaderScrollChrome.detach(f)
        }
        val view = f.view ?: return
        running.remove(view)?.cancel()
        val session = predictiveSession
        if (session != null && session.view === view) {
            predictiveSession = null
            cleanupView(view, session.borderDrawable)
        }
    }

    fun onPredictiveBackStarted(fm: FragmentManager, backEvent: BackEventCompat) {
        val navChildFm = fm.primaryNavigationFragment?.childFragmentManager ?: return
        if (navChildFm.backStackEntryCount <= 0) return
        val fragment = findActiveFragment(navChildFm) ?: return
        if (!isCardBackFragment(fragment)) return
        val activity = fragment.activity ?: return
        if (activity.isChangingConfigurations || isReducedMotion(activity)) return
        val view = fragment.view ?: return
        if (view.width <= 0 || view.height <= 0) return

        predictiveSession?.let { old ->
            predictiveSession = null
            cleanupView(old.view, old.borderDrawable)
        }
        running.remove(view)?.cancel()
        ensureOpaqueBackground(view)

        val density = view.resources.displayMetrics.density
        val strokeWidth = (1f * density).toInt().coerceAtLeast(1)
        val outlineColor =
            MaterialColors.getColor(view.context, materialR.attr.colorOutlineVariant, FALLBACK_OUTLINE)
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
        view.translationZ = CARD_ELEVATION_DP * density
        view.pivotX = view.width * 0.5f
        view.pivotY = view.height * 0.5f

        val session =
            PredictiveSession(
                view = view,
                initialTouchY = backEvent.touchY,
                swipeEdge = backEvent.swipeEdge,
                borderDrawable = borderDrawable,
            )
        view.outlineProvider =
            object : ViewOutlineProvider() {
                override fun getOutline(target: View, outline: Outline) {
                    outline.setRoundRect(0, 0, target.width, target.height, session.currentRadius)
                }
            }
        view.clipToOutline = true
        predictiveSession = session
    }

    fun onPredictiveBackProgressed(backEvent: BackEventCompat) {
        val session = predictiveSession ?: return
        val view = session.view
        if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return

        val raw = backEvent.progress.coerceIn(0f, 1f)
        val eased = gestureInterpolator.getInterpolation(raw)
        val density = view.resources.displayMetrics.density

        val scale = 1f - (1f - PREDICTIVE_MIN_SCALE) * eased
        val maxShiftX = ((1f - PREDICTIVE_MIN_SCALE) * 0.5f * view.width - EDGE_MARGIN_DP * density).coerceAtLeast(0f)
        val directionX = if (session.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
        val tx = directionX * maxShiftX * eased

        val rawDy = backEvent.touchY - session.initialTouchY
        val maxDy = MAX_VERTICAL_SHIFT_DP * density
        val normDy = (abs(rawDy) / (view.height * 0.35f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val ty = sign(rawDy) * verticalInterpolator.getInterpolation(normDy) * maxDy * eased

        val radius = CARD_RADIUS_DP * density * eased
        val alpha = (FULL_ALPHA * eased).toInt().coerceIn(0, FULL_ALPHA)

        session.currentScale = scale
        session.currentTx = tx
        session.currentTy = ty
        session.currentRadius = radius
        session.currentAlpha = alpha

        view.scaleX = scale
        view.scaleY = scale
        view.translationX = tx
        view.translationY = ty
        view.invalidateOutline()
        session.borderDrawable.cornerRadius = radius
        session.borderDrawable.alpha = alpha
        session.borderDrawable.setBounds(0, 0, view.width, view.height)

        if (!session.crossedThreshold && raw >= COMMIT_HAPTIC_THRESHOLD) {
            session.crossedThreshold = true
            RufoxHaptics.tick(view.context, 0.28f)
        } else if (session.crossedThreshold && raw < CANCEL_HAPTIC_THRESHOLD) {
            session.crossedThreshold = false
        }
    }

    fun onPredictiveBackCancelled() {
        val session = predictiveSession ?: return
        predictiveSession = null
        animateCancel(session)
    }

    fun onPredictiveBackCommitted() {
        val session = predictiveSession ?: return
        session.view.post {
            if (predictiveSession === session && !session.consumedByExit) {
                predictiveSession = null
                animateCancel(session)
            }
        }
    }

    private fun findActiveFragment(fm: FragmentManager): Fragment? =
        fm.primaryNavigationFragment
            ?: fm.fragments.lastOrNull { it.isVisible && it.view != null && it !is DialogFragment }

    private fun isCardBackFragment(fragment: Fragment): Boolean {
        if (isSettingsSection(fragment)) return true
        if (fragment is DialogFragment) return false
        val name = fragment.javaClass.name
        return name == "org.mozilla.fenix.bookmarks.BookmarkFragment" ||
            name == "org.mozilla.fenix.library.history.HistoryFragment" ||
            name == "org.mozilla.fenix.downloads.listscreen.DownloadFragment"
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

    private fun animateCancel(session: PredictiveSession) {
        val view = session.view
        running.remove(view)?.cancel()
        if (!view.isAttachedToWindow) {
            cleanupView(view, session.borderDrawable)
            return
        }
        val startScale = session.currentScale
        val startTx = session.currentTx
        val startTy = session.currentTy
        val startRadius = session.currentRadius
        val startAlpha = session.currentAlpha

        val animator =
            ValueAnimator.ofFloat(1f, 0f).apply {
                duration = CANCEL_DURATION_MS
                interpolator = standardInterpolator
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    view.scaleX = 1f + (startScale - 1f) * t
                    view.scaleY = 1f + (startScale - 1f) * t
                    view.translationX = startTx * t
                    view.translationY = startTy * t
                    session.currentRadius = startRadius * t
                    view.invalidateOutline()
                    session.borderDrawable.cornerRadius = session.currentRadius
                    session.borderDrawable.alpha = (startAlpha * t).toInt().coerceIn(0, FULL_ALPHA)
                }
                doOnEnd {
                    running.remove(view)
                    cleanupView(view, session.borderDrawable)
                }
            }
        running[view] = animator
        animator.start()
    }

    private fun animateLeavingCard(view: View, fromSession: PredictiveSession?) {
        running.remove(view)?.cancel()
        val context = view.context
        val density = context.resources.displayMetrics.density
        val maxRadius = CARD_RADIUS_DP * density
        val strokeWidth = (1f * density).toInt().coerceAtLeast(1)

        ensureOpaqueBackground(view)
        view.translationZ = CARD_ELEVATION_DP * density

        val borderDrawable =
            fromSession?.borderDrawable
                ?: GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.TRANSPARENT)
                    setStroke(
                        strokeWidth,
                        MaterialColors.getColor(context, materialR.attr.colorOutlineVariant, FALLBACK_OUTLINE),
                    )
                    cornerRadius = 0f
                    alpha = 0
                    setBounds(0, 0, view.width, view.height)
                }.also { view.overlay.add(it) }

        val startRadius = fromSession?.currentRadius ?: 0f
        val startAlpha = fromSession?.currentAlpha ?: 0
        val startScale = fromSession?.currentScale ?: 1f
        val startTx = fromSession?.currentTx ?: 0f
        val startTy = fromSession?.currentTy ?: 0f

        var currentRadius = startRadius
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
                    currentRadius = startRadius + (maxRadius - startRadius) * fraction
                    if (fromSession != null) {
                        val s = startScale + (1f - startScale) * fraction
                        view.scaleX = s
                        view.scaleY = s
                        view.translationX = startTx * (1f - fraction)
                        view.translationY = startTy * (1f - fraction)
                    }
                    view.invalidateOutline()
                    borderDrawable.cornerRadius = currentRadius
                    borderDrawable.alpha =
                        (startAlpha + (FULL_ALPHA - startAlpha) * fraction).toInt().coerceIn(0, FULL_ALPHA)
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

    private fun cleanupView(view: View, borderDrawable: GradientDrawable) {
        view.overlay.remove(borderDrawable)
        view.scaleX = 1f
        view.scaleY = 1f
        view.translationX = 0f
        view.translationY = 0f
        view.translationZ = 0f
        view.clipToOutline = false
        view.outlineProvider = ViewOutlineProvider.BACKGROUND
    }

    private fun resolveSurfaceColor(context: Context): Int =
        MaterialColors.getColor(context, android.R.attr.colorBackground, Color.TRANSPARENT)

    private const val CARD_RADIUS_DP = 28f
    private const val CARD_ELEVATION_DP = 12f
    private const val EDGE_MARGIN_DP = 8f
    private const val MAX_VERTICAL_SHIFT_DP = 24f
    private const val PREDICTIVE_MIN_SCALE = 0.88f
    private const val COMMIT_HAPTIC_THRESHOLD = 0.18f
    private const val CANCEL_HAPTIC_THRESHOLD = 0.10f
    private const val EXIT_DURATION_MS = 350L
    private const val CANCEL_DURATION_MS = 220L
    private const val FULL_ALPHA = 255
    private const val FALLBACK_OUTLINE = 0x55808080
}
