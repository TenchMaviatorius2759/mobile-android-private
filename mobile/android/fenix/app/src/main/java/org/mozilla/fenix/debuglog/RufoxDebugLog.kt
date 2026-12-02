/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.debuglog

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import mozilla.components.support.base.log.Log
import mozilla.components.support.base.log.sink.LogSink
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Rufox debug log. Off by default; while on, it writes to a file in the app's private storage:
 * - everything android-components logs, including the action names of the app, browser and
 *   toolbar stores (LogMiddleware), so the order of events behind a bug can be seen;
 * - screen changes, private mode switches and activity lifecycle;
 * - uncaught exceptions with their stack traces.
 *
 * Web addresses are cut down to the site (https://example.com/…) and local ones (file:, content:,
 * data:) are dropped, so paths, search queries and tokens in links never reach the file. The file
 * stays on the device until the user shares it.
 */
object RufoxDebugLog {
    private const val PREFS_KEY_ENABLED = "pref_key_rufox_debug_log"
    private const val PREFS_KEY_LOGCAT = "pref_key_rufox_debug_log_logcat"
    private const val DIR = "debug"
    private const val FILE = "rufox-debug.log"
    private const val OLD_FILE = "rufox-debug.1.log"
    private const val MAX_FILE_BYTES = 1024 * 1024
    private const val MAX_LINE_CHARS = 4000
    private const val FLUSH_TIMEOUT_S = 2L

    private val URL =
        Regex("""\b((?:https?|wss?|ftp)://[^/\s"'<>]+)[^\s"'<>]*""", RegexOption.IGNORE_CASE)
    private val LOCAL_URL = Regex("""\b(file|content|blob|data):[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "RufoxDebugLog").apply { isDaemon = true } }

    private lateinit var dir: File
    private lateinit var prefs: SharedPreferences
    private var installed = false

    /** Whether events are being written. */
    var enabled by mutableStateOf(false)
        private set

    /** Whether the shared report also includes the Android system log of the app. */
    var includeLogcat by mutableStateOf(true)
        private set

    private val sink =
        object : LogSink {
            override fun log(priority: Log.Priority, tag: String?, throwable: Throwable?, message: String) {
                if (!enabled) return
                write(priority.name.first(), tag ?: "-", message, throwable)
            }
        }

    /** Called once from the application process start. */
    fun init(application: Application, preferences: SharedPreferences) {
        if (installed) return
        installed = true
        prefs = preferences
        dir = File(application.filesDir, DIR)
        enabled = prefs.getBoolean(PREFS_KEY_ENABLED, false)
        includeLogcat = prefs.getBoolean(PREFS_KEY_LOGCAT, true)

        Log.addSink(sink)
        application.registerActivityLifecycleCallbacks(LifecycleLogger)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (enabled) {
                write('E', "Crash", "Uncaught exception in thread ${thread.name}", throwable)
                writer.shutdown()
                writer.awaitTermination(FLUSH_TIMEOUT_S, TimeUnit.SECONDS)
            }
            previous?.uncaughtException(thread, throwable)
        }
        if (enabled) event("Log", "Process ${Process.myPid()} started")
    }

    fun updateEnabled(value: Boolean) {
        if (value) {
            enabled = true
            event("Log", "Debug log turned on, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        } else {
            event("Log", "Debug log turned off")
            enabled = false
        }
        prefs.edit { putBoolean(PREFS_KEY_ENABLED, value) }
    }

    fun updateIncludeLogcat(value: Boolean) {
        includeLogcat = value
        prefs.edit { putBoolean(PREFS_KEY_LOGCAT, value) }
    }

    /** Records one app event, for example a screen change. Does nothing while the log is off. */
    fun event(tag: String, message: String) {
        if (enabled) write('I', tag, message, null)
    }

    /** Removes everything written so far. */
    fun clear() {
        writer.execute {
            File(dir, FILE).delete()
            File(dir, OLD_FILE).delete()
        }
    }

    /** Size of the log on disk in bytes. */
    fun size(): Long = File(dir, FILE).length() + File(dir, OLD_FILE).length()

    /** The last [maxLines] lines, oldest first, for the viewer. */
    fun tail(maxLines: Int): List<String> {
        val lines = ArrayDeque<String>(maxLines)
        listOf(File(dir, OLD_FILE), File(dir, FILE)).filter { it.isFile }.forEach { file ->
            file.forEachLine { line ->
                if (lines.size == maxLines) lines.removeFirst()
                lines.addLast(line)
            }
        }
        return lines.toList()
    }

    /**
     * Writes a report for sharing into the app cache: build details, the debug log and, if
     * [includeLogcat] is on, the app's own lines of the Android system log (Gecko writes there).
     */
    fun buildReport(context: Context, header: String): File {
        flush()
        val out = File(File(context.cacheDir, DIR).apply { mkdirs() }, "rufox-debug-${fileStamp()}.txt")
        out.bufferedWriter().use { w ->
            w.appendLine(header).appendLine()
            w.appendLine("===== Debug log =====")
            listOf(File(dir, OLD_FILE), File(dir, FILE)).filter { it.isFile }.forEach { file ->
                file.forEachLine { w.appendLine(it) }
            }
            if (includeLogcat) {
                w.appendLine().appendLine("===== Android log (this app only) =====")
                runCatching {
                    // Since Android 4.1 an app sees only the log lines of its own user id.
                    val process = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", "5000")
                        .redirectErrorStream(true)
                        .start()
                    process.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { w.appendLine(redact(it)) }
                    }
                    process.waitFor()
                }.onFailure { w.appendLine("logcat unavailable: ${it.message}") }
            }
        }
        return out
    }

    /** Cuts web addresses down to their site. */
    fun redact(text: String): String =
        URL.replace(text) { "${it.groupValues[1]}/…" }
            .let { LOCAL_URL.replace(it) { m -> "${m.groupValues[1]}:…" } }

    private fun flush() {
        runCatching { writer.submit {}.get(FLUSH_TIMEOUT_S, TimeUnit.SECONDS) }
    }

    private fun write(level: Char, tag: String, message: String, throwable: Throwable?) {
        val stamp = synchronized(time) { time.format(Date()) }
        val thread = Thread.currentThread().name
        val body = buildString {
            append(redact(message).take(MAX_LINE_CHARS))
            if (throwable != null) {
                val trace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()
                append('\n').append(redact(trace))
            }
        }
        val line = "$stamp $level/$tag [$thread] $body"
        runCatching {
            writer.execute {
                runCatching {
                    dir.mkdirs()
                    val file = File(dir, FILE)
                    if (file.length() > MAX_FILE_BYTES) {
                        File(dir, OLD_FILE).delete()
                        file.renameTo(File(dir, OLD_FILE))
                    }
                    file.appendText(line + "\n")
                }
            }
        }
    }

    private fun fileStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private object LifecycleLogger : Application.ActivityLifecycleCallbacks {
        private fun name(activity: Activity) =
            activity.javaClass.simpleName + "@" + Integer.toHexString(activity.hashCode())

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
            event("Lifecycle", "${name(activity)} created${if (savedInstanceState != null) " (recreated)" else ""}")

        override fun onActivityStarted(activity: Activity) = event("Lifecycle", "${name(activity)} started")

        override fun onActivityResumed(activity: Activity) = event("Lifecycle", "${name(activity)} resumed")

        override fun onActivityPaused(activity: Activity) = event("Lifecycle", "${name(activity)} paused")

        override fun onActivityStopped(activity: Activity) = event("Lifecycle", "${name(activity)} stopped")

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) {
            val reason = if (activity.isChangingConfigurations) " (recreating)" else ""
            event("Lifecycle", "${name(activity)} destroyed$reason")
        }
    }
}
