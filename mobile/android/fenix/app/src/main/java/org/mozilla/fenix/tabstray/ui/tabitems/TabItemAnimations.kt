package org.mozilla.fenix.tabstray.ui.tabitems

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import org.mozilla.fenix.utils.RufoxMotion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import mozilla.components.compose.base.modifier.thenConditional
import mozilla.components.compose.base.theme.AcornCorners
import mozilla.components.compose.draggable.ItemInteractionState
import org.mozilla.fenix.theme.FirefoxTheme

object Alpha {
    const val TAB_ITEM_DRAGGED = 0.7f
    const val TAB_ITEM_NO_INTERACTION = 1f
    const val TAB_ITEM_MIN_SWIPE_FADE = 0.1f
}

@Composable
private fun tabGridItemAnimatedAlpha(interactionState: ItemInteractionState): State<Float> {
    return animateFloatAsState(
        targetValue =
            if (interactionState.isDragged) {
                Alpha.TAB_ITEM_DRAGGED
            } else {
                Alpha.TAB_ITEM_NO_INTERACTION
            },
        label = "TabGridItemAlpha",
    )
}

@Composable
private fun tabListItemAnimatedAlpha(interactionState: ItemInteractionState): State<Float> {
    return animateFloatAsState(
        targetValue =
            if (interactionState.isDragged && !interactionState.isHeld) {
                Alpha.TAB_ITEM_DRAGGED
            } else {
                Alpha.TAB_ITEM_NO_INTERACTION
            },
        label = "TabListItemAlpha",
    )
}

@Composable
private fun tabGridItemAnimatedScale(interactionState: ItemInteractionState): State<Float> {
    val targetValue =
        when {
            interactionState.isDragged -> Scale.DRAG_ACTIVE
            interactionState.isHoveredByItem -> Scale.HOVER_ACTIVE
            else -> Scale.NO_INTERACTION
        }
    return animateFloatAsState(
        targetValue = targetValue,
        label = "TabGridItemScale",
    )
}

@Composable
private fun tabListItemAnimatedScale(interactionState: ItemInteractionState): State<Float> {
    val targetValue =
        when {
            interactionState.isHeld -> Scale.NO_INTERACTION
            interactionState.isDragged -> Scale.DRAG_ACTIVE
            interactionState.isHoveredByItem -> Scale.HOVER_ACTIVE_LIST
            else -> Scale.NO_INTERACTION
        }
    return animateFloatAsState(
        targetValue = targetValue,
        label = "TabListItemScale",
    )
}

@Composable
fun Modifier.tabItemGridInteractionAnimation(interactionState: ItemInteractionState): Modifier {
    return this.tabItemInteractionAnimation(
        tabItemScaleState = tabGridItemAnimatedScale(interactionState),
        tabItemAlphaState = tabGridItemAnimatedAlpha(interactionState),
        cornerSize = AcornCorners.large,
        interactionState = interactionState,
    )
}

@Composable
fun Modifier.tabItemGroupListInteractionAnimation(
    interactionState: ItemInteractionState,
    key: String? = null,
    onGroupEntranceAnimationPlayed: () -> Unit = {},
): Modifier {
    val interactionScale = tabListItemAnimatedScale(interactionState)
    val entranceScale =
        tabGroupAppearanceScale(
            interactionState = interactionState,
            key = key,
            onGroupEntranceAnimationPlayed = onGroupEntranceAnimationPlayed,
        )
    val combinedScale = remember { derivedStateOf { interactionScale.value * entranceScale.value } }
    return this.tabItemInteractionAnimation(
        tabItemScaleState = combinedScale,
        tabItemAlphaState = tabListItemAnimatedAlpha(interactionState),
        cornerSize = AcornCorners.medium,
        interactionState = interactionState,
    )
}

@Composable
fun Modifier.tabItemListInteractionAnimation(interactionState: ItemInteractionState): Modifier {
    return this.tabItemInteractionAnimation(
        tabItemScaleState = tabListItemAnimatedScale(interactionState),
        tabItemAlphaState = tabListItemAnimatedAlpha(interactionState),
        cornerSize = AcornCorners.medium,
        interactionState = interactionState,
    )
}

@Composable
private fun tabGroupAppearanceAlpha(
    interactionState: ItemInteractionState,
    key: String?,
): State<Float> {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(key, interactionState.isEntering) {
        if (interactionState.isEntering) {
            alpha.snapTo(targetValue = 0f)
            alpha.animateTo(
                targetValue = 1f,
                animationSpec = RufoxMotion.effects(),
            )
        }
    }
    return alpha.asState()
}

@Composable
private fun tabGroupAppearanceScale(
    interactionState: ItemInteractionState,
    key: String?,
    onGroupEntranceAnimationPlayed: () -> Unit,
): State<Float> {
    val scale = remember { Animatable(Scale.NO_INTERACTION) }
    LaunchedEffect(key, interactionState.isEntering) {
        if (interactionState.isEntering) {
            scale.snapTo(targetValue = 0.94f)
            scale.animateTo(
                targetValue = Scale.NO_INTERACTION,
                animationSpec =
                    spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
            )
            onGroupEntranceAnimationPlayed()
        }
    }
    return scale.asState()
}

@Composable
internal fun Modifier.tabGroupEntranceAnimation(
    interactionState: ItemInteractionState,
    key: String?,
    onGroupEntranceAnimationPlayed: () -> Unit,
): Modifier {
    if (!interactionState.isEntering) return this
    val entranceScale =
        tabGroupAppearanceScale(
            interactionState = interactionState,
            key = key,
            onGroupEntranceAnimationPlayed = onGroupEntranceAnimationPlayed,
        )
    val entranceAlpha = tabGroupAppearanceAlpha(interactionState = interactionState, key = key)
    return this.graphicsLayer {
        scaleX = entranceScale.value
        scaleY = entranceScale.value
        alpha = entranceAlpha.value
    }
}

@Composable
private fun Modifier.tabItemInteractionAnimation(
    tabItemAlphaState: State<Float>,
    tabItemScaleState: State<Float>,
    cornerSize: Dp,
    interactionState: ItemInteractionState,
): Modifier {
    val backdropColor = MaterialTheme.colorScheme.secondaryContainer
    val backdropBorder = MaterialTheme.colorScheme.tertiary
    val borderSize = FirefoxTheme.layout.border.heaviest
    return this.thenConditional(
            Modifier.drawBehind({
                val inset = borderSize.toPx() / 2
                val shapeOffset = Offset(x = inset, y = inset)
                val shapeSize = Size(this.size.width - shapeOffset.x * 2, this.size.height - shapeOffset.y * 2)
                drawRoundRect(
                    color = backdropColor,
                    topLeft = shapeOffset,
                    size = shapeSize,
                    cornerRadius = CornerRadius(cornerSize.toPx()),
                )
                drawRoundRect(
                    color = backdropBorder,
                    topLeft = shapeOffset,
                    size = shapeSize,
                    cornerRadius = CornerRadius(cornerSize.toPx()),
                    style = Stroke(width = borderSize.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }),
            { interactionState.isHoveredByItem },
        )
        .graphicsLayer {
            alpha = tabItemAlphaState.value
            scaleX = tabItemScaleState.value
            scaleY = tabItemScaleState.value
        }
        .semantics {
            scale = tabItemScaleState.value
            alpha = tabItemAlphaState.value
        }
}

@Composable
fun rememberTabSwipeToDismissBoxState(tabId: String): SwipeToDismissBoxState {
    val positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold

    return remember(tabId) {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            positionalThreshold = positionalThreshold,
        )
    }
}

fun Modifier.fadeOnSwipeToDismiss(state: SwipeToDismissBoxState) = graphicsLayer {
    val offset =
        try {
            if (state.dismissDirection == SwipeToDismissBoxValue.Settled) {
                0f
            } else {
                state.requireOffset()
            }
        } catch (e: IllegalStateException) {
            e.printStackTrace()
            0f
        }
    alpha = swipeFadeAlpha(offset = offset, width = size.width)
}

internal fun swipeFadeAlpha(offset: Float, width: Float): Float {
    return if (width <= 0f || offset.isNaN()) {
        Alpha.TAB_ITEM_NO_INTERACTION
    } else {
        maxOf(
            Alpha.TAB_ITEM_MIN_SWIPE_FADE,
            Alpha.TAB_ITEM_NO_INTERACTION - (abs(offset) / width).coerceIn(0f, 1f),
        )
    }
}

internal val ScaleKey = SemanticsPropertyKey<Float>("Scale")
internal var SemanticsPropertyReceiver.scale by ScaleKey

internal val AlphaKey = SemanticsPropertyKey<Float>("Alpha")
internal var SemanticsPropertyReceiver.alpha by AlphaKey

internal val TabGridColumnCountKey = SemanticsPropertyKey<Int>("TabGridColumnCount")
internal var SemanticsPropertyReceiver.tabGridColumnCount by TabGridColumnCountKey

object Scale {
    const val DRAG_ACTIVE = 0.75f
    const val HOVER_ACTIVE = 0.75f
    const val HOVER_ACTIVE_LIST = 0.90f
    const val NO_INTERACTION = 1f
    const val NEW_GROUP_ENTRANCE_START = 0.92f
    const val NEW_GROUP_ENTRANCE_PEAK = 1.06f
}
