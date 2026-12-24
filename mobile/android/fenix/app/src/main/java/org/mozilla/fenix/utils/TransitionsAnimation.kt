package org.mozilla.fenix.utils

import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.Animation.AnimationListener
import android.view.animation.AnimationSet
import android.view.animation.PathInterpolator
import android.view.animation.TranslateAnimation
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntSize

const val DURATION_MS_SUB_MENU = 200
const val DELAY_MS_SUB_MENU = 20
const val DURATION_MS_MAIN_MENU = 150
const val DELAY_MS_MAIN_MENU = 15
const val DURATION_MS_TRANSLATIONS = 180
const val DURATION_MS_MAIN_MENU_ITEM = 220
const val DELAY_MS_TRANSLATIONS = 20
private const val SLIDE_DOWN_ANIMATION_DURATION_MS = 160L
private const val SLIDE_DOWN_ANIMATION_ALPHA_DURATION_MS = 120L

fun enterMenu(duration: Int, delay: Int, easing: Easing = RufoxMotion.EaseOut): EnterTransition {
    val startDelay = (delay / 2).coerceAtLeast(0)
    return fadeIn(
        animationSpec =
            tween(
                durationMillis = duration,
                delayMillis = startDelay,
                easing = easing,
            )
    ) +
        slideInHorizontally(
            initialOffsetX = { fullWidth -> -fullWidth / 14 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    delayMillis = startDelay,
                    easing = easing,
                ),
        )
}

fun exitMenu(duration: Int, easing: Easing = RufoxMotion.EaseOut): ExitTransition {
    val exitDuration = (duration * 0.75f).toInt().coerceAtLeast(100)
    return fadeOut(
        animationSpec =
            tween(
                durationMillis = exitDuration,
                easing = easing,
            )
    ) +
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> -fullWidth / 14 },
            animationSpec =
                tween(
                    durationMillis = exitDuration,
                    easing = easing,
                ),
        )
}

fun enterSubmenu(duration: Int, delay: Int, easing: Easing = RufoxMotion.EaseOut): EnterTransition {
    val startDelay = (delay / 2).coerceAtLeast(0)
    return fadeIn(
        animationSpec =
            tween(
                durationMillis = duration,
                delayMillis = startDelay,
                easing = easing,
            )
    ) +
        slideInHorizontally(
            initialOffsetX = { fullWidth -> fullWidth / 14 },
            animationSpec =
                tween(
                    durationMillis = duration,
                    delayMillis = startDelay,
                    easing = easing,
                ),
        )
}

fun exitSubmenu(duration: Int, easing: Easing = RufoxMotion.EaseOut): ExitTransition {
    val exitDuration = (duration * 0.75f).toInt().coerceAtLeast(100)
    return fadeOut(
        animationSpec =
            tween(
                durationMillis = exitDuration,
                easing = easing,
            )
    ) +
        slideOutHorizontally(
            targetOffsetX = { fullWidth -> fullWidth / 14 },
            animationSpec =
                tween(
                    durationMillis = exitDuration,
                    easing = easing,
                ),
        )
}

fun contentGrowth(
    initialSize: IntSize,
    targetSize: IntSize,
    duration: Int,
): FiniteAnimationSpec<IntSize> =
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

@Suppress("EmptyFunctionBlock")
fun View.slideDown(endOfAnimationCallback: () -> Unit) {
    val animationSet = AnimationSet(true)
    animationSet.interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)

    val translateAnimation = TranslateAnimation(0f, 0f, 0f, this.height.toFloat())
    translateAnimation.duration = SLIDE_DOWN_ANIMATION_DURATION_MS

    val alphaAnimation = AlphaAnimation(1f, 0f)
    alphaAnimation.duration = SLIDE_DOWN_ANIMATION_ALPHA_DURATION_MS

    animationSet.addAnimation(translateAnimation)
    animationSet.addAnimation(alphaAnimation)
    animationSet.setAnimationListener(
        object : AnimationListener {
            override fun onAnimationStart(p0: Animation?) {}

            override fun onAnimationEnd(p0: Animation?) {
                endOfAnimationCallback()
            }

            override fun onAnimationRepeat(p0: Animation?) {}
        }
    )
    this.startAnimation(animationSet)
}
