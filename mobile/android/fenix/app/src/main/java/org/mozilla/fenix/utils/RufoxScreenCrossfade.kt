/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Choreographer
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.PathInterpolator
import android.widget.ImageView
import mozilla.components.support.base.log.logger.Logger

/**
 * Softens the switch between normal and private browsing (and any other recreation of the
 * activity): the old screen is copied before the activity is recreated and faded out over the new
 * one. When the screen can't be copied, for example from private browsing with screenshots
 * blocked, the old background color fades out instead.
 */
internal object RufoxScreenCrossfade {
    private const val FADE_MS = 560L
    private const val HOLD_MS = 90L
    private const val SETTLE_FRAMES = 3
    private const val MAX_WAIT_MS = 600L
    private const val COPY_TIMEOUT_MS = 250L

    private val logger = Logger("RufoxScreenCrossfade")
    private var snapshot: Bitmap? = null
    private var backgroundColor: Int? = null

    /**
     * Remembers how [activity] looks right now, then calls [recreate]. Always calls [recreate]
     * exactly once, at the latest after a short timeout.
     */
    fun captureThen(activity: Activity, recreate: () -> Unit) {
        backgroundColor = themeBackground(activity)
        val window = activity.window
        val decor = window?.decorView
        if (window == null || decor == null || decor.width <= 0 || decor.height <= 0) {
            recreate()
            return
        }
        val bitmap =
            try {
                Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            } catch (e: OutOfMemoryError) {
                recreate()
                return
            }

        val handler = Handler(Looper.getMainLooper())
        var done = false
        val finish = { copied: Boolean ->
            if (!done) {
                done = true
                if (copied) snapshot = bitmap else bitmap.recycle()
                recreate()
            }
        }
        try {
            PixelCopy.request(window, bitmap, { result -> finish(result == PixelCopy.SUCCESS) }, handler)
            handler.postDelayed({ finish(false) }, COPY_TIMEOUT_MS)
        } catch (e: IllegalArgumentException) {
            logger.warn("Could not copy the screen", e)
            finish(false)
        }
    }

    /** Fades the remembered screen out over the freshly created [activity]. */
    fun play(activity: Activity) {
        val bitmap = snapshot
        val color = backgroundColor
        snapshot = null
        backgroundColor = null
        if (bitmap == null && color == null) return
        val decor = activity.window?.decorView as? ViewGroup
        if (decor == null) {
            bitmap?.recycle()
            return
        }

        val overlay =
            ImageView(activity).apply {
                if (bitmap != null) {
                    setImageBitmap(bitmap)
                    scaleType = ImageView.ScaleType.FIT_XY
                } else if (color != null) {
                    setBackgroundColor(color)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        decor.addView(overlay, ViewGroup.LayoutParams(match, match))
        // The new screen needs a few frames to lay out (Compose, the toolbar, the home page). Until
        // then the old picture stays fully opaque, so the fade only ever shows finished content.
        whenSettled(decor) {
            overlay.animate()
                .alpha(0f)
                .setStartDelay(HOLD_MS)
                .setDuration(FADE_MS)
                .setInterpolator(PathInterpolator(0.33f, 0f, 0.2f, 1f))
                .withEndAction {
                    decor.removeView(overlay)
                    bitmap?.recycle()
                }
                .start()
        }
    }

    /** Runs [action] once [view] has drawn its first frame and a few more after it. */
    private fun whenSettled(view: View, action: () -> Unit) {
        var started = false
        val start: () -> Unit = {
            if (!started) {
                started = true
                waitFrames(SETTLE_FRAMES, action)
            }
        }
        view.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnPreDrawListener(this)
                    start()
                    return true
                }
            },
        )
        // Never keep the old picture forever if nothing gets drawn.
        view.postDelayed({ start() }, MAX_WAIT_MS)
    }

    private fun waitFrames(count: Int, action: () -> Unit) {
        if (count <= 0) {
            action()
            return
        }
        Choreographer.getInstance().postFrameCallback { waitFrames(count - 1, action) }
    }

    private fun themeBackground(activity: Activity): Int? {
        val value = TypedValue()
        if (!activity.theme.resolveAttribute(android.R.attr.colorBackground, value, true)) return null
        return if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            value.data
        } else {
            null
        }
    }
}
