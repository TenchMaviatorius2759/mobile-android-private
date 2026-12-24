package mozilla.components.compose.browser.toolbar.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import mozilla.components.compose.base.theme.AcornTheme
import mozilla.components.compose.base.theme.acornPrivateColorScheme
import mozilla.components.compose.base.theme.privateColorPalette
import mozilla.components.compose.browser.toolbar.ActionContainer
import mozilla.components.compose.browser.toolbar.R
import mozilla.components.compose.browser.toolbar.concept.Action
import mozilla.components.compose.browser.toolbar.concept.BrowserToolbarTestTags.ADDRESSBAR_HORIZONTAL_DIVIDER
import mozilla.components.compose.browser.toolbar.concept.BrowserToolbarTestTags.ADDRESSBAR_URL_BOX
import mozilla.components.compose.browser.toolbar.concept.PageOrigin
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.browser.toolbar.store.ProgressBarConfig
import mozilla.components.compose.browser.toolbar.store.ToolbarGravity
import mozilla.components.compose.browser.toolbar.store.ToolbarGravity.Bottom
import mozilla.components.compose.browser.toolbar.store.ToolbarGravity.Top
import mozilla.components.compose.browser.toolbar.utils.DisplayToolbarDataProvider
import mozilla.components.compose.browser.toolbar.utils.DisplayToolbarPreviewModel

private const val NO_TOOLBAR_PADDING_DP = 0
private const val TOOLBAR_PADDING_DP = 8
private const val LARGE_TOOLBAR_PADDING_DP = 24

@Suppress("LongMethod", "LongParameterList", "CyclomaticComplexMethod", "CognitiveComplexMethod")
@Composable
internal fun FullDisplayToolbar(
    pageOrigin: PageOrigin,
    gravity: ToolbarGravity,
    progressBarConfig: ProgressBarConfig?,
    browserActionsStart: List<Action>,
    pageActionsStart: List<Action>,
    pageActionsEnd: List<Action>,
    browserActionsEnd: List<Action>,
    onInteraction: (BrowserToolbarEvent) -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    outlineColor: Color = DividerDefaults.color,
    showDivider: Boolean = true,
    browserActionsColor: Color? = null,
    browserActionsStartModifier: Modifier = Modifier,
    pageActionsStartModifier: Modifier = Modifier,
    originModifier: Modifier = Modifier,
    pageActionsEndModifier: Modifier = Modifier,
    browserActionsEndModifier: Modifier = Modifier,
    useRufoxAddressStyle: Boolean = false,
) {
    val loading = progressBarConfig?.progress?.takeIf { it in 1..99 }
    val fill = remember { Animatable(0f) }
    val easeOut = remember { CubicBezierEasing(0.2f, 0f, 0f, 1f) }
    LaunchedEffect(loading) {
        val target = (loading ?: if (fill.value > 0f) 100 else 0) / 100f
        if (target < fill.value) {
            fill.snapTo(target)
        } else {
            fill.animateTo(target, tween(durationMillis = 220, easing = easeOut))
        }
    }
    val fillAlpha by
        animateFloatAsState(
            if (loading != null) 1f else 0f,
            tween(durationMillis = 220, easing = easeOut),
            label = "loadFill",
        )
    val containerColor =
        pageActionsEnd.firstNotNullOfOrNull { (it as? Action.ContainerBadgeAction)?.colorArgb }?.let { Color(it) }
    val accent = containerColor ?: MaterialTheme.colorScheme.primary
    val fillColor = accent.copy(alpha = 0.16f)
    val fieldShape = if (useRufoxAddressStyle) RoundedCornerShape(18.dp) else CircleShape

    Surface(color = backgroundColor) {
        Box(modifier = modifier.semantics { testTagsAsResourceId = true }) {
            Row(
                modifier = Modifier.adaptiveHorizontalPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (browserActionsStart.isNotEmpty()) {
                    BrowserActionsColorScheme(browserActionsColor) {
                        ActionContainer(
                            actions = browserActionsStart,
                            onInteraction = onInteraction,
                            modifier = browserActionsStartModifier,
                        )
                    }
                }

                Row(
                    modifier =
                        Modifier.padding(
                                start =
                                    when (browserActionsStart.isEmpty()) {
                                        true -> TOOLBAR_PADDING_DP.dp
                                        false -> NO_TOOLBAR_PADDING_DP.dp
                                    },
                                top = TOOLBAR_PADDING_DP.dp,
                                end =
                                    when (browserActionsEnd.isEmpty()) {
                                        true -> TOOLBAR_PADDING_DP.dp
                                        false -> NO_TOOLBAR_PADDING_DP.dp
                                    },
                                bottom =
                                    when (gravity) {
                                        Top -> TOOLBAR_PADDING_DP
                                        Bottom ->
                                            if (browserActionsEnd.isEmpty()) NO_TOOLBAR_PADDING_DP
                                            else TOOLBAR_PADDING_DP
                                    }.dp,
                            )
                            .height(48.dp)
                            .clip(fieldShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .then(
                                if (containerColor != null) {
                                    Modifier.border(1.dp, containerColor.copy(alpha = 0.5f), fieldShape)
                                } else {
                                    Modifier
                                }
                            )
                            .drawBehind {
                                if (fillAlpha > 0f && fill.value > 0f) {
                                    val fillWidth = size.width * fill.value
                                    val startX =
                                        if (layoutDirection == LayoutDirection.Rtl) size.width - fillWidth else 0f
                                    drawRect(
                                        color = fillColor.copy(alpha = fillColor.alpha * fillAlpha),
                                        topLeft = Offset(startX, 0f),
                                        size = Size(fillWidth, size.height),
                                    )
                                    if (useRufoxAddressStyle) {
                                        val lineHeight = 2.dp.toPx()
                                        drawRect(
                                            color = accent.copy(alpha = fillAlpha),
                                            topLeft = Offset(startX, size.height - lineHeight),
                                            size = Size(fillWidth, lineHeight),
                                        )
                                    }
                                }
                            }
                            .semantics {
                                loading?.let { progressBarRangeInfo = ProgressBarRangeInfo(it / 100f, 0f..1f) }
                            }
                            .padding(
                                start =
                                    when (pageActionsStart.isEmpty()) {
                                        true -> TOOLBAR_PADDING_DP.dp
                                        false -> NO_TOOLBAR_PADDING_DP.dp
                                    },
                                top = NO_TOOLBAR_PADDING_DP.dp,
                                end =
                                    when (pageActionsEnd.isEmpty()) {
                                        true -> TOOLBAR_PADDING_DP.dp
                                        false -> NO_TOOLBAR_PADDING_DP.dp
                                    },
                                bottom = NO_TOOLBAR_PADDING_DP.dp,
                            )
                            .weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (pageActionsStart.isNotEmpty()) {
                        ActionContainer(
                            actions = pageActionsStart,
                            onInteraction = onInteraction,
                            modifier = pageActionsStartModifier,
                        )
                    }

                    Origin(
                        hint = pageOrigin.hint,
                        modifier = Modifier.height(48.dp).weight(1f).testTag(ADDRESSBAR_URL_BOX).then(originModifier),
                        url = pageOrigin.url,
                        title = pageOrigin.title,
                        textGravity = pageOrigin.textGravity,
                        contextualMenuOptions = pageOrigin.contextualMenuOptions,
                        onClick = pageOrigin.onClick,
                        onLongClick = pageOrigin.onLongClick,
                        onInteraction = onInteraction,
                    )

                    if (pageActionsEnd.isNotEmpty()) {
                        ActionContainer(
                            actions = pageActionsEnd,
                            onInteraction = onInteraction,
                            modifier = pageActionsEndModifier,
                        )
                    }
                }

                if (browserActionsEnd.isNotEmpty()) {
                    BrowserActionsColorScheme(browserActionsColor) {
                        ActionContainer(
                            actions = browserActionsEnd,
                            onInteraction = onInteraction,
                            modifier = browserActionsEndModifier,
                        )
                    }
                }
            }

            if (showDivider) {
                HorizontalDivider(
                    modifier =
                        Modifier.testTag(ADDRESSBAR_HORIZONTAL_DIVIDER)
                            .align(
                                when (gravity) {
                                    Top -> Alignment.BottomCenter
                                    Bottom -> Alignment.TopCenter
                                }
                            ),
                    color = outlineColor,
                )
            }
        }
    }
}

@Composable
private fun BrowserActionsColorScheme(
    color: Color?,
    content: @Composable () -> Unit,
) {
    if (color == null) {
        content()
    } else {
        CompositionLocalProvider(LocalToolbarBaseColorScheme provides MaterialTheme.colorScheme) {
            MaterialTheme(
                colorScheme = MaterialTheme.colorScheme.copy(onSurface = color),
                content = content,
            )
        }
    }
}

private fun Modifier.adaptiveHorizontalPadding() = layout { measurable, constraints ->
    val isSmallWidthScreen = constraints.maxWidth < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp.roundToPx()
    val padding =
        when (isSmallWidthScreen) {
                true -> NO_TOOLBAR_PADDING_DP
                else -> LARGE_TOOLBAR_PADDING_DP
            }
            .dp
            .roundToPx()

    val horizontal = padding * 2
    val placeable =
        measurable.measure(
            constraints.copy(
                minWidth = (constraints.minWidth - horizontal).coerceAtLeast(0),
                maxWidth =
                    when (constraints.maxWidth) {
                        Constraints.Infinity -> Constraints.Infinity
                        else -> (constraints.maxWidth - horizontal).coerceAtLeast(0)
                    },
            )
        )

    layout((placeable.width + horizontal).coerceAtMost(constraints.maxWidth), placeable.height) {
        placeable.place(padding, 0)
    }
}

@PreviewLightDark
@Composable
private fun FullDisplayToolbarPreview(
    @PreviewParameter(DisplayToolbarDataProvider::class) config: DisplayToolbarPreviewModel
) {
    AcornTheme {
        FullDisplayToolbar(
            gravity = config.gravity,
            progressBarConfig = ProgressBarConfig(progress = 66),
            browserActionsStart = config.browserStartActions,
            pageActionsStart = config.pageActionsStart,
            pageOrigin =
                PageOrigin(
                    hint = R.string.mozac_browser_toolbar_search_hint,
                    title = config.title,
                    url = config.url,
                    onClick = object : BrowserToolbarEvent {},
                ),
            pageActionsEnd = config.pageActionsEnd,
            browserActionsEnd = config.browserEndActions,
            onInteraction = {},
        )
    }
}

@Preview
@Composable
private fun FullDisplayToolbarPrivatePreview(
    @PreviewParameter(DisplayToolbarDataProvider::class) config: DisplayToolbarPreviewModel
) {
    AcornTheme(
        colors = privateColorPalette,
        colorScheme = acornPrivateColorScheme(),
    ) {
        FullDisplayToolbar(
            gravity = config.gravity,
            progressBarConfig = ProgressBarConfig(progress = 66),
            browserActionsStart = config.browserStartActions,
            pageActionsStart = config.pageActionsStart,
            pageOrigin =
                PageOrigin(
                    hint = R.string.mozac_browser_toolbar_search_hint,
                    title = config.title,
                    url = config.url,
                    onClick = object : BrowserToolbarEvent {},
                ),
            pageActionsEnd = config.pageActionsEnd,
            browserActionsEnd = config.browserEndActions,
            onInteraction = {},
        )
    }
}
