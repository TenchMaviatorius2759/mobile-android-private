package org.mozilla.fenix.utils

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import org.mozilla.fenix.ext.components

internal object RufoxHaptics {
    private const val PROGRESS_DRAG_MAX_SCALE = 0.2f
    private const val VELOCITY_MAX_BUMP = 0.15f
    private const val DRAG_PROGRESS_THRESHOLD = 0.015f
    private const val LOW_TICK_BURST = 5
    private const val MAX_PROGRESS_SPEED = 2.8f
    private const val LOWER_BOOKEND_SCALE = 0.2f
    private const val UPPER_BOOKEND_SCALE = 0.85f
    private const val AMPLITUDE_EXPONENT = 1f / 0.89f
    private const val FALLBACK_TICK_MS = 4L
    private const val FALLBACK_CLICK_MS = 10L
    private const val FALLBACK_LONG_PRESS_MS = 18L
    private const val FALLBACK_INTERVAL_MS = 40L

    @Volatile
    private var cachedEnabled: Boolean? = null

    @Volatile
    private var cachedPrimitivesSupported: Boolean? = null

    @Volatile
    private var cachedDragIntervalMs: Long = FALLBACK_INTERVAL_MS

    fun setEnabled(enabled: Boolean) {
        cachedEnabled = enabled
    }

    fun isEnabled(context: Context): Boolean {
        cachedEnabled?.let { return it }
        val resolved =
            runCatching { context.applicationContext.components.settings.rufoxHapticsEnabled }
                .getOrDefault(true)
        cachedEnabled = resolved
        return resolved
    }

    fun click(context: Context, scale: Float = 0.55f) {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val clamped = scale.coerceIn(0.05f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsPrimitives(context)) {
            emit(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped)
                    .compose(),
            )
        } else {
            emitOneShot(context, FALLBACK_CLICK_MS, clamped)
        }
    }

    fun tick(context: Context, scale: Float = 0.35f) {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val clamped = scale.coerceIn(0.05f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsPrimitives(context)) {
            emit(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped)
                    .compose(),
            )
        } else {
            emitOneShot(context, FALLBACK_TICK_MS, clamped)
        }
    }

    fun longPressConfirm(context: Context) {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsPrimitives(context)) {
            emit(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
                    .compose(),
            )
        } else {
            emitOneShot(context, FALLBACK_LONG_PRESS_MS, 0.7f)
        }
    }

    internal fun dragTick(context: Context, progress: Float, speed: Float, continuous: Boolean) {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val v = (speed / MAX_PROGRESS_SPEED).coerceIn(0f, 1f)
        val p = progress.coerceIn(0f, 1f)
        val raw = PROGRESS_DRAG_MAX_SCALE * p * p + VELOCITY_MAX_BUMP * v * v
        val scale = raw.toDouble().pow(AMPLITUDE_EXPONENT.toDouble()).toFloat().coerceIn(0.05f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsPrimitives(context)) {
            val composition = VibrationEffect.startComposition()
            if (continuous) {
                repeat(LOW_TICK_BURST) {
                    composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, scale)
                }
            } else {
                composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, scale)
            }
            emit(context, composition.compose())
        } else {
            emitOneShot(context, FALLBACK_TICK_MS, scale)
        }
    }

    internal fun edgeBookend(context: Context, speed: Float) {
        if (!isEnabled(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val v = (speed / MAX_PROGRESS_SPEED).coerceIn(0f, 1f)
        val raw = (UPPER_BOOKEND_SCALE - LOWER_BOOKEND_SCALE) * v * v + LOWER_BOOKEND_SCALE
        val scale = raw.toDouble().pow(AMPLITUDE_EXPONENT.toDouble()).toFloat().coerceIn(0.15f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && supportsPrimitives(context)) {
            emit(
                context,
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, scale)
                    .compose(),
            )
        } else {
            emitOneShot(context, FALLBACK_CLICK_MS, scale)
        }
    }

    internal fun dragIntervalMs(context: Context): Long =
        if (supportsPrimitives(context)) cachedDragIntervalMs else FALLBACK_INTERVAL_MS

    internal fun dragProgressThreshold(): Float = DRAG_PROGRESS_THRESHOLD

    private fun supportsPrimitives(context: Context): Boolean {
        cachedPrimitivesSupported?.let { return it }
        var supported = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val vibrator = resolveVibrator(context)
                if (
                    vibrator != null &&
                    vibrator.hasVibrator() &&
                    vibrator.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                    )
                ) {
                    supported = true
                    val lowTickMs =
                        vibrator.getPrimitiveDurations(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)[0].toLong()
                    cachedDragIntervalMs = (lowTickMs * LOW_TICK_BURST).coerceAtLeast(24L)
                }
            }
        }
        cachedPrimitivesSupported = supported
        return supported
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        val appContext = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun emitOneShot(context: Context, durationMs: Long, scale: Float) {
        val vibrator = resolveVibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        val amplitude =
            if (vibrator.hasAmplitudeControl()) {
                (scale * 255f).roundToInt().coerceIn(1, 255)
            } else {
                VibrationEffect.DEFAULT_AMPLITUDE
            }
        emit(context, VibrationEffect.createOneShot(durationMs, amplitude))
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun emit(context: Context, effect: VibrationEffect) {
        runCatching {
            val vibrator = resolveVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    effect,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .build(),
                )
            }
        }
    }
}

internal class RufoxSliderHaptics {
    private var lastEventTimeMs: Long = 0L
    private var lastTickTimeMs: Long = 0L
    private var lastProgress: Float = -1f
    private var lastTickProgress: Float = -1f
    private var atLowerBookend: Boolean = false
    private var atUpperBookend: Boolean = false

    fun onContinuousChange(context: Context, progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        val now = SystemClock.elapsedRealtime()
        val speed = computeSpeed(now, clamped)
        val atLower = clamped <= EDGE_EPSILON
        val atUpper = clamped >= 1f - EDGE_EPSILON
        if (atLower || atUpper) {
            val shouldFire = if (atLower) !atLowerBookend else !atUpperBookend
            if (shouldFire) {
                RufoxHaptics.edgeBookend(context, speed)
                atLowerBookend = atLower
                atUpperBookend = atUpper
            }
            return
        }
        atLowerBookend = false
        atUpperBookend = false
        val interval = RufoxHaptics.dragIntervalMs(context)
        if (now - lastTickTimeMs < interval) return
        if (lastTickProgress >= 0f && abs(clamped - lastTickProgress) < RufoxHaptics.dragProgressThreshold()) return
        RufoxHaptics.dragTick(context, clamped, speed, continuous = true)
        lastTickTimeMs = now
        lastTickProgress = clamped
    }

    fun onSteppedChange(context: Context, progress: Float, stepChanged: Boolean) {
        val clamped = progress.coerceIn(0f, 1f)
        val now = SystemClock.elapsedRealtime()
        val speed = computeSpeed(now, clamped)
        if (!stepChanged) return
        if (clamped <= EDGE_EPSILON || clamped >= 1f - EDGE_EPSILON) {
            RufoxHaptics.edgeBookend(context, speed)
        } else {
            RufoxHaptics.dragTick(context, clamped, speed, continuous = false)
        }
        lastTickTimeMs = now
        lastTickProgress = clamped
    }

    fun reset() {
        lastEventTimeMs = 0L
        lastProgress = -1f
        lastTickProgress = -1f
        atLowerBookend = false
        atUpperBookend = false
    }

    private fun computeSpeed(now: Long, progress: Float): Float {
        val dtMs = now - lastEventTimeMs
        val speed =
            if (lastProgress >= 0f && dtMs in 1L..500L) {
                abs(progress - lastProgress) / (dtMs / 1000f)
            } else {
                0f
            }
        lastEventTimeMs = now
        lastProgress = progress
        return speed
    }

    private companion object {
        const val EDGE_EPSILON = 0.002f
    }
}

@Composable
internal fun rememberRufoxSliderHaptics(): RufoxSliderHaptics = remember { RufoxSliderHaptics() }
