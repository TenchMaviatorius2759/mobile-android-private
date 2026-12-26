package org.mozilla.fenix.components.menu.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxBottomSheetScrollGuard

private val COMPACT_TOP_RADIUS = 28.dp
private val EXPANDED_TOP_RADIUS = 20.dp
private val MENU_DISMISS_UNLOCK_SLOP = 56.dp
private val HANDLE_DISMISS_UNLOCK_SLOP = 20.dp
private val HANDLE_WIDTH_COMPACT = 36.dp
private val HANDLE_WIDTH_EXPANDED = 48.dp
private val HANDLE_HEIGHT = 4.dp

@Composable
fun MenuDialogBottomSheet(
    modifier: Modifier = Modifier,
    onRequestDismiss: () -> Unit,
    menuHandleState: MenuHandleState,
    snackbarHostState: SnackbarHostState,
    cornerShape: Shape? = null,
    isExpanded: Boolean = false,
    content: @Composable () -> Unit,
) {
    val topRadius by animateDpAsState(
        targetValue = if (isExpanded) EXPANDED_TOP_RADIUS else COMPACT_TOP_RADIUS,
        animationSpec = RufoxMotion.sheetSpatial(),
        label = "menuSheetTopRadius",
    )
    val resolvedShape =
        cornerShape ?: RoundedCornerShape(topStart = topRadius, topEnd = topRadius, bottomStart = 0.dp, bottomEnd = 0.dp)
    val edgeHighlight = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)

    Box {
        Column(
            modifier =
                Modifier.clip(resolvedShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .drawWithContent {
                        drawContent()
                        val strokePx = 1.dp.toPx()
                        val half = strokePx / 2f
                        val r = topRadius.toPx().coerceIn(half + 1f, size.width / 2f)
                        val arcDiameter = (r - half) * 2f
                        val path =
                            Path().apply {
                                moveTo(half, r)
                                arcTo(
                                    rect = Rect(half, half, half + arcDiameter, half + arcDiameter),
                                    startAngleDegrees = 180f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                                lineTo(size.width - r, half)
                                arcTo(
                                    rect =
                                        Rect(
                                            size.width - half - arcDiameter,
                                            half,
                                            size.width - half,
                                            half + arcDiameter,
                                        ),
                                    startAngleDegrees = 270f,
                                    sweepAngleDegrees = 90f,
                                    forceMoveTo = false,
                                )
                            }
                        drawPath(path = path, color = edgeHighlight, style = Stroke(width = strokePx))
                    }
                    .nestedScroll(rememberNestedScrollInteropConnection())
        ) {
            if (menuHandleState.visible) {
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .rufoxBottomSheetScrollGuard(unlockSlop = HANDLE_DISMISS_UNLOCK_SLOP),
                ) {
                    MenuBottomSheetHandle(
                        modifier = modifier,
                        onRequestDismiss = onRequestDismiss,
                        contentDescription = menuHandleState.contentDescription,
                        isMenuDragBarDark = menuHandleState.useDarkBackground,
                        isExpanded = isExpanded,
                        cornerShape = resolvedShape,
                    )
                }
            }

            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .rufoxBottomSheetScrollGuard(unlockSlop = MENU_DISMISS_UNLOCK_SLOP),
            ) {
                content()
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun MenuBottomSheetHandle(
    modifier: Modifier = Modifier,
    onRequestDismiss: () -> Unit,
    contentDescription: String,
    isMenuDragBarDark: Boolean = false,
    isExpanded: Boolean = false,
    cornerShape: Shape = RoundedCornerShape(topStart = COMPACT_TOP_RADIUS, topEnd = COMPACT_TOP_RADIUS),
) {
    val handleBg by animateColorAsState(
        targetValue = if (isMenuDragBarDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        animationSpec = RufoxMotion.fastEffects(),
        label = "menuHandleBg",
    )
    val pillWidth: Dp by animateDpAsState(
        targetValue = if (isExpanded) HANDLE_WIDTH_EXPANDED else HANDLE_WIDTH_COMPACT,
        animationSpec = RufoxMotion.sheetSpatial(),
        label = "menuHandleWidth",
    )
    val pillColor by animateColorAsState(
        targetValue =
            if (isExpanded) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
            },
        animationSpec = RufoxMotion.fastEffects(),
        label = "menuHandleColor",
    )
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(color = handleBg, shape = cornerShape)
                .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                modifier
                    .clickable(onClick = onRequestDismiss)
                    .semantics {
                        this.contentDescription = contentDescription
                        this.role = Role.Button
                    }
                    .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.width(pillWidth).height(HANDLE_HEIGHT)) {
                val radius = size.height / 2f
                drawRoundRect(
                    color = pillColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
        }
    }
}

data class MenuHandleState(
    val contentDescription: String,
    val useDarkBackground: Boolean = false,
    val visible: Boolean = true,
)
