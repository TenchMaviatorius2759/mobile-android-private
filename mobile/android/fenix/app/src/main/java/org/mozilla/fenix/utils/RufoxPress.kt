/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp

/** Springs of Material 3 Expressive: quick to react, with a slight bounce when let go. */
internal object RufoxMotion {
    /** Fast spatial movement, such as a pressed element shrinking. */
    fun <T> fastSpatial() = spring<T>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)

    /** Default spatial movement, such as an element moving to a new place. */
    fun <T> defaultSpatial() = spring<T>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

    /** Effects with no bounce, such as colour and opacity. */
    fun <T> effects() = spring<T>(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
}

private const val PRESSED_SCALE = 0.95f

/**
 * Shrinks the element a little while it is pressed and lets it spring back when released, as
 * buttons and cards do in Material 3 Expressive.
 *
 * @param interactionSource The interaction source of the clickable element.
 * @param pressedScale How small the element gets while pressed.
 */
@Composable
internal fun Modifier.rufoxPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = PRESSED_SCALE,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = RufoxMotion.fastSpatial(),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * The corner radius of a shape that squares up while pressed, as Material 3 Expressive buttons do.
 *
 * @param interactionSource The interaction source of the clickable element.
 * @param rest The radius when not pressed.
 * @param pressed The radius while pressed.
 */
@Composable
internal fun rememberPressedCorner(interactionSource: InteractionSource, rest: Dp, pressed: Dp): State<Dp> {
    val isPressed by interactionSource.collectIsPressedAsState()
    return animateDpAsState(
        targetValue = if (isPressed) pressed else rest,
        animationSpec = RufoxMotion.fastSpatial(),
        label = "pressCorner",
    )
}

/**
 * Sets [pressed] while a finger is down on the element, without taking the touch from its own
 * gesture handling. For elements whose gestures don't report presses through an interaction source.
 */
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

/**
 * The scale of an element that shrinks while [pressed] and springs back when released.
 *
 * @param pressed Whether the element is pressed.
 * @param pressedScale How small the element gets while pressed.
 */
@Composable
internal fun rememberPressScale(pressed: Boolean, pressedScale: Float = PRESSED_SCALE): State<Float> =
    animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = RufoxMotion.fastSpatial(),
        label = "pressScale",
    )
