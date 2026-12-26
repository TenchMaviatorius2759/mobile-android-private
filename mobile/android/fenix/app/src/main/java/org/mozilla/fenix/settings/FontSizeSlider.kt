/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import mozilla.components.compose.base.theme.PreviewThemeProvider
import mozilla.components.compose.base.theme.Theme
import org.mozilla.fenix.R
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.rememberRufoxSliderHaptics

private const val HALF_ALPHA = 0.5F
private const val BASE_SAMPLE_TEXT_SIZE = 14
private const val BASE_SAMPLE_HEIGHT_LINE_DIFFERENCE = 6
private const val START_VALUE = 50
private const val END_VALUE = 200
private const val INCREASE_STEP = 5

/**
 * The slider that changes websites font size.
 *
 * @param isEnabled Whether or not the slider can be used.
 * @param value The current value of the slider.
 * @param onValueChange Callback invoked continuously while the user moves the thumb.
 * @param onValueChangeFinished Callback invoked once the dragging end.
 */
@Composable
fun FontSizePreference(
    isEnabled: Boolean,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val alpha = if (isEnabled) 1f else HALF_ALPHA
    // Rufox: the slider sits on a settings card, so it keeps the card's inset and lets the card show through.
    val paddingFontSizeSection = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp)

    Surface(color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(modifier = Modifier.alpha(alpha).padding(paddingFontSizeSection)) {
            Text(
                text = stringResource(id = R.string.preference_accessibility_font_size_title),
                modifier =
                    Modifier.semantics {
                        testTagsAsResourceId = true
                        testTag = "fontSizeTitle"
                    },
                style = MaterialTheme.typography.bodyLarge,
            )

            Text(
                text = stringResource(id = R.string.preference_accessibility_text_size_summary),
                modifier =
                    Modifier.semantics {
                        testTagsAsResourceId = true
                        testTag = "fontSizeSubtitle"
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(12.dp))

            FontSizeSlider(
                isEnabled = isEnabled,
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
            )

            Spacer(modifier = Modifier.height(12.dp))

            SampleText(fontSize = value)
        }
    }
}

@Composable
private fun SampleText(fontSize: Float) {
    val textSize = (BASE_SAMPLE_TEXT_SIZE * (fontSize / 100f))

    Box(
        modifier =
            Modifier.wrapContentSize()
                .background(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.extraLarge,
                )
                .padding(16.dp)
    ) {
        Text(
            text = stringResource(id = R.string.accessibility_text_size_sample_text_1),
            modifier =
                Modifier.semantics {
                    testTagsAsResourceId = true
                    testTag = "sampleText"
                },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontSize = textSize.sp,
            lineHeight = (textSize + BASE_SAMPLE_HEIGHT_LINE_DIFFERENCE).sp,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontSizeSlider(
    isEnabled: Boolean,
    start: Int = START_VALUE,
    end: Int = END_VALUE,
    step: Int = INCREASE_STEP,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val context = LocalContext.current
    val sliderHaptics = rememberRufoxSliderHaptics()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Slider(
            value = value.coerceIn(start.toFloat(), end.toFloat()),
            onValueChange = { newInput ->
                val newSliderValue = newInput.snapToStep(start, step).toFloat()
                val stepChanged = newSliderValue != value
                val progress = ((newSliderValue - start) / (end - start)).coerceIn(0f, 1f)
                sliderHaptics.onSteppedChange(context, progress, stepChanged)
                onValueChange(newSliderValue)
            },
            valueRange = start.toFloat()..end.toFloat(),
            modifier =
                Modifier.weight(1f).semantics {
                    testTagsAsResourceId = true
                    testTag = "fontSizeSlider"
                },
            enabled = isEnabled,
            onValueChangeFinished = {
                sliderHaptics.reset()
                onValueChangeFinished()
            },
            steps = (end - start) / step - 1,
            thumb = { Thumb(isEnabled) },
            track = { Track(((value - start) / (end - start)).coerceIn(0f, 1f), isEnabled) },
        )

        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            shape = CircleShape,
            modifier = Modifier.padding(start = 12.dp),
        ) {
            Text(
                text = "${value.toInt()} %",
                style = MaterialTheme.typography.labelLarge,
                modifier =
                    Modifier.padding(horizontal = 12.dp, vertical = 7.dp).semantics {
                        testTagsAsResourceId = true
                        testTag = "fontSizeSliderValue"
                    },
            )
        }
    }
}

/** Rounds the value to the nearest step. */
fun Float.snapToStep(start: Int, step: Int) = ((this - start) / step).roundToInt() * step + start

@Composable
private fun Thumb(isEnabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val color = if (isEnabled) colors.primary else colors.onSurfaceVariant
    Box(modifier = Modifier.width(4.dp).height(28.dp).background(color, CircleShape))
}

@Composable
private fun Track(fraction: Float, isEnabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val activeColor = if (isEnabled) colors.primary else colors.onSurfaceVariant
    val inactiveColor = if (isEnabled) colors.secondaryContainer else colors.surfaceContainerHighest
    Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
        val gap = 6.dp.toPx()
        val progress = size.width * fraction
        val activeEnd = progress - gap
        val inactiveStart = progress + gap

        fun segment(start: Float, end: Float, color: Color) {
            val width = end - start
            if (width <= 0f) return
            val radius = minOf(size.height / 2f, width / 2f)
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - end else start
            drawRoundRect(
                color = color,
                topLeft = Offset(left, 0f),
                size = Size(width, size.height),
                cornerRadius = CornerRadius(radius, radius),
            )
        }

        segment(0f, activeEnd, activeColor)
        segment(inactiveStart, size.width, inactiveColor)
    }
}

@Preview
@Composable
private fun FontSizePreferencePreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        FontSizePreference(
            isEnabled = true,
            value = 100f,
            onValueChange = {},
            onValueChangeFinished = {},
        )
    }
}

@Preview
@Composable
private fun FontSizePreferenceDisabledPreview(@PreviewParameter(PreviewThemeProvider::class) theme: Theme) {
    FirefoxTheme(theme) {
        FontSizePreference(
            isEnabled = false,
            value = 200f,
            onValueChange = {},
            onValueChangeFinished = {},
        )
    }
}
