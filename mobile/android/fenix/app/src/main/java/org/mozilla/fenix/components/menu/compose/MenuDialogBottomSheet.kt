package org.mozilla.fenix.components.menu.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.BottomSheetHandle
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxBottomSheetScrollGuard

@Composable
fun MenuDialogBottomSheet(
    modifier: Modifier = Modifier,
    onRequestDismiss: () -> Unit,
    menuHandleState: MenuHandleState,
    snackbarHostState: SnackbarHostState,
    cornerShape: Shape =
        MaterialTheme.shapes.large.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
        ),
    content: @Composable () -> Unit,
) {
    Box {
        Column(
            modifier =
                Modifier.clip(cornerShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .nestedScroll(rememberNestedScrollInteropConnection())
        ) {
            if (menuHandleState.visible) {
                MenuBottomSheetHandle(
                    modifier = modifier,
                    onRequestDismiss = onRequestDismiss,
                    contentDescription = menuHandleState.contentDescription,
                    isMenuDragBarDark = menuHandleState.useDarkBackground,
                    cornerShape = cornerShape,
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth().rufoxBottomSheetScrollGuard(),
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
    cornerShape: Shape =
        MaterialTheme.shapes.large.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
        ),
) {
    val handleColor by animateColorAsState(
        targetValue = if (isMenuDragBarDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        animationSpec = RufoxMotion.fastEffects(),
        label = "menuHandleColor",
    )
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    color = handleColor,
                    shape = cornerShape,
                )
                .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BottomSheetHandle(
            onRequestDismiss = onRequestDismiss,
            contentDescription = contentDescription,
            modifier = modifier,
        )
    }
}

data class MenuHandleState(
    val contentDescription: String,
    val useDarkBackground: Boolean = false,
    val visible: Boolean = true,
)
