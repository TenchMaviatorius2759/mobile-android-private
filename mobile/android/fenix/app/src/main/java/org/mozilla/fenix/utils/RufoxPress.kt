package org.mozilla.fenix.utils

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp

internal object RufoxMotion {
    val EaseOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> fastSpatial() =
        spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = FAST_SPATIAL_STIFFNESS)

    fun <T> expressiveFastSpatial() =
        spring<T>(dampingRatio = EXPRESSIVE_FAST_DAMPING, stiffness = EXPRESSIVE_FAST_STIFFNESS)

    fun <T> standardSpatial() =
        spring<T>(dampingRatio = STANDARD_SPATIAL_DAMPING, stiffness = STANDARD_SPATIAL_STIFFNESS)

    fun <T> defaultSpatial() =
        spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = DEFAULT_SPATIAL_STIFFNESS)

    fun <T> sheetSpatial() =
        spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = SHEET_SPATIAL_STIFFNESS)

    fun <T> fastEffects() = tween<T>(durationMillis = FAST_EFFECT_MS, easing = EaseOut)

    fun <T> effects() = tween<T>(durationMillis = EFFECT_MS, easing = EaseOut)

    fun <T> defaultEffects() = tween<T>(durationMillis = DEFAULT_EFFECT_MS, easing = EaseOut)

    fun <T> exitEffects() = tween<T>(durationMillis = EXIT_EFFECT_MS, easing = EaseOut)

    private const val FAST_SPATIAL_STIFFNESS = 600f
    private const val EXPRESSIVE_FAST_DAMPING = 0.78f
    private const val EXPRESSIVE_FAST_STIFFNESS = 800f
    private const val STANDARD_SPATIAL_DAMPING = 0.9f
    private const val STANDARD_SPATIAL_STIFFNESS = 700f
    private const val DEFAULT_SPATIAL_STIFFNESS = 380f
    private const val SHEET_SPATIAL_STIFFNESS = 280f
    private const val FAST_EFFECT_MS = 150
    private const val EFFECT_MS = 200
    private const val DEFAULT_EFFECT_MS = 250
    private const val EXIT_EFFECT_MS = 150
}

private const val PRESSED_SCALE = 0.96f
private const val MIN_PRESSED_SCALE = 0.94f

@Composable
internal fun Modifier.rufoxPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = PRESSED_SCALE,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val clampedScale = pressedScale.coerceIn(MIN_PRESSED_SCALE, 1f)
    val scale by animateFloatAsState(
        targetValue = if (pressed) clampedScale else 1f,
        animationSpec = RufoxMotion.fastEffects(),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
internal fun rememberPressedCorner(interactionSource: InteractionSource, rest: Dp, pressed: Dp): State<Dp> {
    val isPressed by interactionSource.collectIsPressedAsState()
    return animateDpAsState(
        targetValue = if (isPressed) pressed else rest,
        animationSpec = RufoxMotion.fastSpatial(),
        label = "pressCorner",
    )
}

internal fun Modifier.observePress(pressed: MutableState<Boolean>): Modifier =
    pointerInput(pressed) {
        awaitEachGesture {
            try {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed.value = true
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                pressed.value = false
            }
        }
    }

@Composable
internal fun rememberPressScale(pressed: Boolean, pressedScale: Float = PRESSED_SCALE): State<Float> {
    val clampedScale = pressedScale.coerceIn(MIN_PRESSED_SCALE, 1f)
    return animateFloatAsState(
        targetValue = if (pressed) clampedScale else 1f,
        animationSpec = RufoxMotion.fastEffects(),
        label = "pressScale",
    )
}
