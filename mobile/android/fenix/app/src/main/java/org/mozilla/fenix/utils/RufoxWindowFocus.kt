/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.SystemClock
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.mozilla.fenix.debuglog.RufoxDebugLog

/**
 * Фокус окна после пересоздания активности.
 *
 * Переход в приватный режим пересоздаёт [Activity]. Если в этот момент ещё закрывается
 * всплывающее меню счётчика вкладок, на части прошивок (MIUI) новое окно остаётся без
 * фокуса: нажатия доходят, но клавиатура не открывается, пока не откроется и не закроется
 * любой диалог. Здесь две защиты: дождаться, пока меню отдаст фокус, и, если окно всё же
 * осталось без фокуса, попросить WindowManager пересчитать его.
 */
object RufoxWindowFocus {
    private const val WAIT_STEP_MS = 16L
    private const val NUDGE_INTERVAL_MS = 1_000L

    private var lastNudgeAt = 0L

    /** Ищет [Activity] за обёртками контекста. */
    fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Ждёт, пока окно активности снова получит фокус (то есть всплывающее меню закрылось
     * по-настоящему), но не дольше [timeoutMs].
     */
    suspend fun awaitFocus(context: Context, timeoutMs: Long) {
        val activity = findActivity(context) ?: return
        val gotFocus = withTimeoutOrNull(timeoutMs) {
            while (!activity.hasWindowFocus()) delay(WAIT_STEP_MS)
            true
        }
        if (gotFocus == null) {
            RufoxDebugLog.event("Focus", "Окно не получило фокус за $timeoutMs мс")
        }
    }

    /**
     * Если окно [activity] без фокуса, на мгновение делает его нефокусируемым и сразу
     * возвращает как было. WindowManager после этого заново выбирает окно с фокусом.
     * Окна выше (свои диалоги, системные панели) фокус не теряют, так что это безопасно.
     */
    fun nudgeIfUnfocused(activity: Activity, reason: String) {
        if (activity.hasWindowFocus() || activity.isFinishing || activity.isDestroyed) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastNudgeAt < NUDGE_INTERVAL_MS) return
        lastNudgeAt = now

        val window = activity.window ?: return
        RufoxDebugLog.event("Focus", "Окно без фокуса ($reason), пересчитываю фокус")
        window.addFlags(FLAG_NOT_FOCUSABLE)
        window.decorView.post {
            window.clearFlags(FLAG_NOT_FOCUSABLE)
        }
    }
}
