/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.base.snackbar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import kotlin.math.ceil
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar as M3Snackbar
import androidx.compose.material3.SnackbarData as M3SnackbarData
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals as M3SnackbarVisuals
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.R
import mozilla.components.compose.base.button.IconButton
import mozilla.components.compose.base.button.TextButton
import mozilla.components.compose.base.theme.AcornTheme
import mozilla.components.compose.base.theme.acornPrivateColorScheme
import mozilla.components.compose.base.theme.privateColorPalette
import mozilla.components.ui.icons.R as iconsR

private val SnackbarPadding = 12.dp
const val SNACKBAR_TEST_TAG = "snackbar"
const val SNACKBAR_BUTTON_TEST_TAG = "snackbar_button"

/**
 * Displays a Snackbar using the provided [SnackbarData].
 *
 * This composable creates a transient message at the bottom of the screen for alerts and confirmation messages.
 *
 * @param snackbarData The data representing the message, action label, and dismiss behavior.
 * @param modifier The [Modifier] used to configure the layout or appearance of the Snackbar.
 * @param actionOnNewLine Whether to place the action button below the message instead of inline.
 */
@Composable
fun Snackbar(
    snackbarData: M3SnackbarData,
    modifier: Modifier = Modifier,
    actionOnNewLine: Boolean = false,
) {
    val dismissState = rememberSwipeToDismissBoxState()
    val actionLabel = snackbarData.visuals.actionLabel
    val actionComposable: (@Composable () -> Unit)? = actionLabel?.let {
        @Composable { SnackbarAction(actionLabel = it, onClick = snackbarData::performAction) }
    }

    val dismissActionComposable: (@Composable () -> Unit)? =
        if (snackbarData.visuals.withDismissAction) {
            @Composable { SnackbarDismissButton(onClick = snackbarData::dismiss) }
        } else {
            null
        }

    LaunchedEffect(dismissState.currentValue) {
        val value = dismissState.currentValue
        when (value) {
            SwipeToDismissBoxValue.StartToEnd,
            SwipeToDismissBoxValue.EndToStart -> {
                snackbarData.dismiss()
            }
            SwipeToDismissBoxValue.Settled -> {} // no-op
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
    ) {
        RufoxSnackbarSurface(
            snackbarData = snackbarData,
            modifier =
                modifier.padding(SnackbarPadding).semantics { testTagsAsResourceId = true }.testTag(SNACKBAR_TEST_TAG),
            action = actionComposable,
            dismissAction = dismissActionComposable,
            actionOnNewLine = actionOnNewLine,
        )
    }
}

/**
 * Rufox: the snackbar as Telegram draws it. A card a shade lighter than the screen, for an action that can be
 * undone a ring on the left that runs out with the seconds left and counts them, and the action as coloured text,
 * with an undo arrow when it undoes something.
 */
@Composable
private fun RufoxSnackbarSurface(
    snackbarData: M3SnackbarData,
    modifier: Modifier,
    action: (@Composable () -> Unit)?,
    dismissAction: (@Composable () -> Unit)?,
    actionOnNewLine: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < DARK_LUMINANCE
    // Telegram keeps the snackbar dark: on a dark screen a lighter card, on a light one the inverse surface.
    val container = if (dark) colors.surfaceContainerHighest else colors.inverseSurface
    val content = if (dark) colors.onSurface else colors.inverseOnSurface
    val accent = if (dark) colors.primary else colors.inversePrimary
    val countdown = remember(snackbarData) { SnackbarCountdown.millis.takeIf { it in 1..MAX_COUNTDOWN_MS } }
    val remaining = remember(snackbarData) { Animatable(1f) }
    LaunchedEffect(snackbarData) {
        if (countdown != null) remaining.animateTo(0f, tween(durationMillis = countdown.toInt(), easing = LinearEasing))
    }
    val showTimer = countdown != null && action != null

    Surface(
        modifier = modifier.widthIn(max = SNACKBAR_MAX_WIDTH),
        shape = RoundedCornerShape(SNACKBAR_CORNER),
        color = container,
        contentColor = content,
        shadowElevation = 4.dp,
    ) {
        CompositionLocalProvider(LocalSnackbarAccent provides accent) {
            val message = @Composable {
                Column {
                    val visuals = snackbarData.visuals as? SnackbarVisuals
                    Text(
                        text = snackbarData.visuals.message,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 2,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    visuals?.subMessage?.let {
                        Text(
                            text = it,
                            overflow = visuals.subMessageTextOverflow,
                            maxLines = 1,
                            style = MaterialTheme.typography.bodySmall,
                            color = content.copy(alpha = 0.7f),
                        )
                    }
                }
            }
            val timer = @Composable {
                if (showTimer && countdown != null) {
                    SnackbarTimer(remaining = { remaining.value }, totalMillis = countdown, color = content)
                }
            }
            if (actionOnNewLine && action != null) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        timer()
                        message()
                    }
                    Row(modifier = Modifier.align(Alignment.End)) {
                        action()
                        dismissAction?.invoke()
                    }
                }
            } else {
                Row(
                    modifier =
                        Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    timer()
                    Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) { message() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        action?.invoke()
                        dismissAction?.invoke()
                    }
                }
            }
        }
    }
}

/**
 * The ring that runs out while an action can still be undone, with the seconds left inside it.
 *
 * @param remaining Share of the time left, from 1 to 0. Read while drawing, so the ring doesn't recompose the card.
 * @param totalMillis How long the snackbar is shown.
 * @param color Colour of the ring and the number.
 */
@Composable
private fun SnackbarTimer(remaining: () -> Float, totalMillis: Long, color: Color) {
    val seconds by remember(totalMillis) {
        derivedStateOf { ceil(remaining() * totalMillis / MILLIS_IN_SECOND).toInt().coerceAtLeast(1) }
    }
    Box(
        modifier =
            Modifier.size(TIMER_SIZE).drawBehind {
                val stroke = TIMER_STROKE.toPx()
                val inset = stroke / 2
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = -360f * remaining(),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = seconds,
            transitionSpec = {
                (slideInVertically { -it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut())
            },
            label = "snackbarSeconds",
        ) { value ->
            Text(text = value.toString(), style = MaterialTheme.typography.labelLarge, color = color)
        }
    }
}

/** Whether [label] undoes something, so the action gets the undo arrow. */
private fun isUndoLabel(label: String): Boolean {
    val text = label.trim().lowercase()
    return UNDO_WORDS.any { text.startsWith(it) }
}

private val UNDO_WORDS = listOf("undo", "отмен", "скасу", "rückgängig", "annuler", "deshacer", "annulla", "desfazer")
private val LocalSnackbarAccent = compositionLocalOf { Color.Unspecified }
private val TIMER_SIZE = 24.dp
private val TIMER_STROKE = 2.dp
private const val MILLIS_IN_SECOND = 1000f
private const val DARK_LUMINANCE = 0.5f

/** The undo arrow from Material Symbols. */
private val UndoIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "RufoxUndo",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
    ).apply {
        group(translationY = 960f) {
            addPath(
                pathData = addPathNodes(
                    "M280-200v-80h284q63 0 109.5-40T720-420q0-60-46.5-100T564-560H312l104 104-56 56-200-200 " +
                        "200-200 56 56-104 104h252q97 0 166.5 63T800-420q0 94-69.5 157T564-200H280Z",
                ),
                fill = SolidColor(Color.Black),
            )
        }
    }.build()
}

private val SNACKBAR_CORNER = 16.dp
private val SNACKBAR_MAX_WIDTH = 560.dp
private const val MAX_COUNTDOWN_MS = 60_000L

/**
 * Rufox: how long the snackbar now being shown stays on screen, so it can draw the time left. A host shows one
 * snackbar at a time, so one value is enough.
 */
internal object SnackbarCountdown {
    @Volatile
    var millis: Long = 0L
}

@Composable
private fun SnackbarAction(actionLabel: String, onClick: () -> Unit) {
    val accent = LocalSnackbarAccent.current.takeOrElse { MaterialTheme.colorScheme.inversePrimary }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "snackbarActionScale",
    )
    androidx.compose.material3.TextButton(
        onClick = onClick,
        interactionSource = interaction,
        colors = ButtonDefaults.textButtonColors(contentColor = accent),
        modifier = Modifier.testTag(SNACKBAR_BUTTON_TEST_TAG).graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        if (isUndoLabel(actionLabel)) {
            Icon(imageVector = UndoIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = actionLabel, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SnackbarDismissButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        contentDescription = stringResource(id = R.string.mozac_compose_base_snackbar_dismiss_content_description),
    ) {
        Icon(
            painter = painterResource(id = iconsR.drawable.mozac_ic_cross_24),
            contentDescription = null,
        )
    }
}

/**
 * Implementation of [M3SnackbarData] representing a Snackbar's state and behavior.
 *
 * @param visuals The visuals used to render the Snackbar.
 * @param dismiss A callback function invoked to dismiss the Snackbar.
 * @param performAction A callback function invoked when the Snackbar's action is performed.
 */
class SnackbarData(
    override val visuals: SnackbarVisuals,
    private val dismiss: () -> Unit,
    private val performAction: () -> Unit,
) : M3SnackbarData {
    override fun dismiss() {
        dismiss.invoke()
    }

    override fun performAction() {
        performAction.invoke()
    }
}

/**
 * Represents the visuals of one particular Snackbar as a piece of the SnackbarData.
 *
 * Extends [M3SnackbarVisuals] to support an optional sub-message shown below the main message.
 *
 * @param message The primary text content of the Snackbar.
 * @param subMessage Optional secondary text displayed below the main message.
 * @param subMessageTextOverflow How visual overflow for the subMessage should be handled.
 * @param actionLabel Optional label for the action button.
 * @param withDismissAction Whether to show a dismiss icon alongside the Snackbar.
 * @param duration The amount of time the Snackbar will be shown.
 */
open class SnackbarVisuals(
    override val message: String,
    open val subMessage: String? = null,
    open val subMessageTextOverflow: TextOverflow = TextOverflow.Ellipsis,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
) : M3SnackbarVisuals {

    /**
     * Creates a copy of this [SnackbarVisuals] with the option to override any of the existing values.
     *
     * @param message The updated primary text content.
     * @param subMessage The updated sub-message.
     * @param subMessageTextOverflow The updated overflow behavior for the sub-message.
     * @param actionLabel The updated label for the action button.
     * @param withDismissAction Whether to show a dismiss icon alongside the Snackbar.
     * @param duration The updated display duration for the Snackbar.
     * @return A new [SnackbarVisuals] instance with the provided values.
     */
    open fun copy(
        message: String = this.message,
        subMessage: String? = this.subMessage,
        subMessageTextOverflow: TextOverflow = this.subMessageTextOverflow,
        actionLabel: String? = this.actionLabel,
        withDismissAction: Boolean = this.withDismissAction,
        duration: SnackbarDuration = this.duration,
    ): SnackbarVisuals =
        SnackbarVisuals(
            message = message,
            subMessage = subMessage,
            subMessageTextOverflow = subMessageTextOverflow,
            actionLabel = actionLabel,
            withDismissAction = withDismissAction,
            duration = duration,
        )
}

private data class SnackbarPreviewState(
    override val message: String,
    override val subMessage: String? = null,
    override val subMessageTextOverflow: TextOverflow = TextOverflow.Ellipsis,
    override val actionLabel: String? = null,
    override val withDismissAction: Boolean = false,
    val actionOnNewLine: Boolean = false,
    override val duration: SnackbarDuration = SnackbarDuration.Short,
) : SnackbarVisuals(message = message)

private class SnackbarParameterProvider : PreviewParameterProvider<SnackbarPreviewState> {
    override val values: Sequence<SnackbarPreviewState>
        get() =
            sequenceOf(
                SnackbarPreviewState(message = "Regular snackbar"),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    actionLabel = "Action",
                    withDismissAction = false,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    withDismissAction = false,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    actionLabel = "Action",
                    withDismissAction = false,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    actionLabel = "Longer action",
                    withDismissAction = false,
                    actionOnNewLine = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "",
                    actionLabel = "Longer action",
                    withDismissAction = true,
                    actionOnNewLine = true,
                ),
                SnackbarPreviewState(message = "Regular snackbar with a very very long wrapping message"),
                SnackbarPreviewState(
                    message = "Regular snackbar with a very very long wrapping message",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar with a very very long wrapping message",
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar with a very very long wrapping message",
                    actionLabel = "Longer action",
                    withDismissAction = true,
                    actionOnNewLine = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "Submessage",
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "Submessage with a very very long wrapping message",
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
                SnackbarPreviewState(
                    message = "Regular snackbar",
                    subMessage = "Submessage with a very very long wrapping message ellipsized in the middle",
                    subMessageTextOverflow = TextOverflow.MiddleEllipsis,
                    actionLabel = "Action",
                    withDismissAction = true,
                ),
            )
}

@Composable
@PreviewLightDark
private fun SnackbarPreview(@PreviewParameter(SnackbarParameterProvider::class) snackbarState: SnackbarPreviewState) {
    AcornTheme {
        Snackbar(
            snackbarData =
                SnackbarData(
                    visuals = snackbarState,
                    dismiss = {},
                    performAction = {},
                ),
            modifier = Modifier,
            actionOnNewLine = snackbarState.actionOnNewLine,
        )
    }
}

@Composable
@Preview
private fun PrivateSnackbarPreview(
    @PreviewParameter(SnackbarParameterProvider::class) snackbarState: SnackbarPreviewState
) {
    AcornTheme(
        colors = privateColorPalette,
        colorScheme = acornPrivateColorScheme(),
    ) {
        Snackbar(
            snackbarData =
                SnackbarData(
                    visuals = snackbarState,
                    dismiss = {},
                    performAction = {},
                ),
            modifier = Modifier,
            actionOnNewLine = snackbarState.actionOnNewLine,
        )
    }
}
