/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import android.content.Context
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.Request
import mozilla.components.concept.fetch.isSuccess
import mozilla.components.support.base.log.logger.Logger
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Bing's photo of the day behind the Rufox home page. Checked at most once a day, only while the
 * home page is shown, without cookies. The photo is kept on disk, so it also works offline.
 */
internal object RufoxBingWallpaper {

    /**
     * @property file The downloaded JPEG.
     * @property caption Bing's description and credit line.
     * @property link Bing's page about the photo, https only.
     * @property version Changes whenever the file is replaced, so the image is decoded again.
     */
    data class Photo(val file: File, val caption: String, val link: String?, val version: Long)

    private const val KEY_ENABLED = "pref_key_rufox_bing_wallpaper"
    private const val KEY_DAY = "pref_key_rufox_bing_day"
    private const val KEY_ATTEMPT = "pref_key_rufox_bing_attempt"
    private const val KEY_CAPTION = "pref_key_rufox_bing_caption"
    private const val KEY_LINK = "pref_key_rufox_bing_link"
    private const val FILE_NAME = "rufox_bing.jpg"

    private const val HOST = "https://www.bing.com"
    private const val MAX_JSON_BYTES = 64 * 1024
    private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024
    private const val MAX_IMAGE_SIDE = 4096
    private const val RETRY_MS = 60 * 60 * 1000L
    private const val TIMEOUT_S = 15L
    private val URL_BASE = Regex("""/th\?id=[A-Za-z0-9._-]{1,200}""")

    private val logger = Logger("RufoxBingWallpaper")
    private var loaded = false

    var enabled by mutableStateOf(true)
        private set

    var photo by mutableStateOf<Photo?>(null)
        private set

    fun load(context: Context, prefs: SharedPreferences) {
        if (loaded) return
        loaded = true
        enabled = prefs.getBoolean(KEY_ENABLED, true)
        photo = readSaved(context, prefs)
    }

    fun setEnabled(prefs: SharedPreferences, value: Boolean) {
        enabled = value
        prefs.edit { putBoolean(KEY_ENABLED, value) }
    }

    suspend fun refreshIfStale(context: Context, prefs: SharedPreferences, client: Client) {
        if (!enabled) return
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val now = System.currentTimeMillis()
        if (prefs.getString(KEY_DAY, null) == today && photo != null) return
        if (now - prefs.getLong(KEY_ATTEMPT, 0L) in 0 until RETRY_MS) return
        prefs.edit { putLong(KEY_ATTEMPT, now) }

        val fresh = withContext(Dispatchers.IO) {
            runCatching { download(context, client) }
                .onFailure { logger.warn("Could not fetch Bing photo", it) }
                .getOrNull()
        } ?: return

        prefs.edit {
            putString(KEY_DAY, today)
            putString(KEY_CAPTION, fresh.caption)
            putString(KEY_LINK, fresh.link)
        }
        photo = fresh
    }

    private fun readSaved(context: Context, prefs: SharedPreferences): Photo? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return null
        return Photo(
            file = file,
            caption = prefs.getString(KEY_CAPTION, null).orEmpty(),
            link = prefs.getString(KEY_LINK, null),
            version = file.lastModified(),
        )
    }

    private fun download(context: Context, client: Client): Photo? {
        val market = if (Locale.getDefault().language == "ru") "ru-RU" else "en-US"
        val json = fetch(client, "$HOST/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=$market", MAX_JSON_BYTES)
            ?: return null
        val image = JSONObject(String(json, Charsets.UTF_8)).getJSONArray("images").getJSONObject(0)
        if (!image.optBoolean("wp", true)) return null

        val urlBase = image.getString("urlbase")
        if (!URL_BASE.matches(urlBase)) return null
        val bytes = fetch(client, "$HOST${urlBase}_1080x1920.jpg", MAX_IMAGE_BYTES) ?: return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..MAX_IMAGE_SIDE || bounds.outHeight !in 1..MAX_IMAGE_SIDE) return null

        val file = File(context.filesDir, FILE_NAME)
        val tmp = File(context.filesDir, "$FILE_NAME.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            tmp.delete()
            return null
        }

        val caption = listOf(image.optString("title"), image.optString("copyright"))
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .take(300)
        val link = image.optString("copyrightlink").takeIf { it.startsWith("https://") && it.length <= 2048 }
        return Photo(file, caption, link, version = System.nanoTime())
    }

    private fun fetch(client: Client, url: String, limit: Int): ByteArray? {
        val request = Request(
            url = url,
            connectTimeout = TIMEOUT_S to TimeUnit.SECONDS,
            readTimeout = TIMEOUT_S to TimeUnit.SECONDS,
            cookiePolicy = Request.CookiePolicy.OMIT,
            useCaches = false,
            private = true,
        )
        client.fetch(request).use { response ->
            if (!response.isSuccess) return null
            return response.body.useStream { readLimited(it, limit) }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
