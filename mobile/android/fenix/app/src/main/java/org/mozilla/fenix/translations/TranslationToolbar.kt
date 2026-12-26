package org.mozilla.fenix.translations

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.launch
import mozilla.components.compose.base.button.IconButton
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.RufoxHaptics
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxGlassBorder

@Composable
fun TranslationToolbar(
    label: String,
    subtitle: String = "",
    isProcessing: Boolean = false,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onExpand: () -> Unit = {},
    onClose: () -> Unit = {},
) {
    val containerColor =
        if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val contentColor =
        if (isError) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val subtitleColor =
        if (isError) {
            MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val badgeBg =
        if (isError) {
            MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.primaryContainer
        }
    val badgeFg =
        if (isError) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }

    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier =
                Modifier.fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .graphicsLayer {
                        val dx = offsetX.value
                        translationX = dx
                        val width = size.width.coerceAtLeast(1f)
                        alpha = (1f - abs(dx) / (width * 0.75f)).coerceIn(0.15f, 1f)
                    }
                    .pointerInput(onClose) {
                        var crossedThreshold = false
                        detectHorizontalDragGestures(
                            onDragStart = { crossedThreshold = false },
                            onDragEnd = {
                                val threshold = size.width * 0.28f
                                val current = offsetX.value
                                scope.launch {
                                    if (abs(current) > threshold) {
                                        RufoxHaptics.click(context, 0.4f)
                                        offsetX.animateTo(
                                            targetValue = sign(current) * size.width.toFloat(),
                                            animationSpec = RufoxMotion.standardSpatial(),
                                        )
                                        onClose()
                                    } else {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = RufoxMotion.expressiveFastSpatial(),
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    offsetX.animateTo(0f, animationSpec = RufoxMotion.expressiveFastSpatial())
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val next = offsetX.value + dragAmount
                                val threshold = size.width * 0.28f
                                if (!crossedThreshold && abs(next) >= threshold) {
                                    crossedThreshold = true
                                    RufoxHaptics.tick(context, 0.28f)
                                } else if (crossedThreshold && abs(next) < threshold * 0.75f) {
                                    crossedThreshold = false
                                }
                                scope.launch { offsetX.snapTo(next) }
                            },
                        )
                    },
            shape = RoundedCornerShape(28.dp),
            color = containerColor,
            contentColor = contentColor,
            border = rufoxGlassBorder(),
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.size(38.dp)
                            .clip(CircleShape)
                            .background(badgeBg)
                            .clickable(onClick = onExpand),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        isProcessing ->
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = badgeFg,
                            )
                        isError ->
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_warning_fill_24),
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(20.dp),
                            )
                        else ->
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_translate_24),
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(20.dp),
                            )
                    }
                }

                Column(
                    modifier =
                        Modifier.weight(1f)
                            .padding(start = 10.dp, end = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onExpand)
                            .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = subtitleColor,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (actionLabel != null && onAction != null) {
                    FilledTonalButton(
                        onClick = onAction,
                        modifier = Modifier.height(36.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors =
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor =
                                    if (isError) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                contentColor =
                                    if (isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                            ),
                    ) {
                        Text(
                            text = actionLabel,
                            maxLines = 1,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        )
                    }
                }

                IconButton(
                    onClick = onExpand,
                    contentDescription = stringResource(R.string.rufox_translate_options),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_settings_24),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }

                IconButton(
                    onClick = onClose,
                    contentDescription = stringResource(R.string.translation_toolbar_close_action),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_cross_20),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun TranslationToolbarPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        TranslationToolbar(
            label = "Page translated",
            subtitle = "Yandex · Russian",
            actionLabel = "Original",
            onAction = {},
        )
    }
}
