package org.mozilla.fenix.tabstray.ui.animation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.navigation3.scene.Scene
import androidx.navigationevent.NavigationEvent
import org.mozilla.fenix.tabstray.navigation.TabManagerNavDestination
import org.mozilla.fenix.utils.RufoxMotion

private val SpringAnimationSpec: FiniteAnimationSpec<IntOffset> =
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

private val EnteringTransitionDirection = AnimatedContentTransitionScope.SlideDirection.Start

private val LeavingTransitionDirection = AnimatedContentTransitionScope.SlideDirection.End

private typealias TabManagerScene = Scene<TabManagerNavDestination>

internal fun defaultTransitionSpec(): AnimatedContentTransitionScope<TabManagerScene>.() -> ContentTransform = {
    (slideIntoContainer(
        towards = EnteringTransitionDirection,
        animationSpec = SpringAnimationSpec,
    ) + fadeIn(animationSpec = RufoxMotion.effects())) togetherWith
        (slideOutOfContainer(
            towards = EnteringTransitionDirection,
            animationSpec = SpringAnimationSpec,
        ) + fadeOut(animationSpec = RufoxMotion.exitEffects()))
}

internal fun popTransitionSpec(): AnimatedContentTransitionScope<TabManagerScene>.() -> ContentTransform = {
    (slideIntoContainer(
        towards = LeavingTransitionDirection,
        animationSpec = SpringAnimationSpec,
    ) + fadeIn(animationSpec = RufoxMotion.effects())) togetherWith
        (slideOutOfContainer(
            towards = LeavingTransitionDirection,
            animationSpec = SpringAnimationSpec,
        ) + fadeOut(animationSpec = RufoxMotion.exitEffects()))
}

internal fun defaultPredictivePopTransitionSpec():
    AnimatedContentTransitionScope<TabManagerScene>.(@NavigationEvent.SwipeEdge Int) -> ContentTransform = {
    fadeIn(initialAlpha = 1f) togetherWith
        (scaleOut(targetScale = 0.94f) + fadeOut(animationSpec = RufoxMotion.exitEffects()))
}
