/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * Settings of the Rufox home page, kept as Compose state so the page and the settings screen
 * stay in sync. The wallpaper is a re-encoded copy of the picked image in the app's files: the
 * original is never referenced again and its metadata (location, camera) is not kept.
 */
internal object RufoxHomePrefs {
    const val MAX_DIM = 0.6f

    private const val KEY_TITLE = "pref_key_rufox_home_title"
    private const val KEY_SHORTCUTS = "pref_key_rufox_home_shortcuts"
    private const val KEY_FAVORITES = "pref_key_rufox_home_favorites"
    private const val KEY_WALLPAPER = "pref_key_rufox_home_wallpaper_version"
    private const val KEY_DIM = "pref_key_rufox_home_wallpaper_dim"
    private const val KEY_SHORTCUT_ORDER = "pref_key_rufox_home_shortcut_order"
    private const val WALLPAPER_FILE = "rufox_wallpaper.jpg"

    private const val MAX_INPUT_BYTES = 40 * 1024 * 1024
    private const val MAX_SIDE = 2560
    private const val JPEG_QUALITY = 90
    private const val DEFAULT_DIM = 0.25f

    private var loaded = false
    private lateinit var prefs: SharedPreferences

    var showTitle by mutableStateOf(true)
        private set
    var showShortcuts by mutableStateOf(true)
        private set
    var showFavorites by mutableStateOf(true)
        private set

    /** 0 when there is no wallpaper; changes every time a new one is set. */
    var wallpaperVersion by mutableLongStateOf(0L)
        private set

    /** How much the wallpaper is darkened under the page content, 0..0.6. */
    var wallpaperDim by mutableStateOf(DEFAULT_DIM)
        private set

    fun load(context: Context, preferences: SharedPreferences) {
        if (loaded) return
        loaded = true
        prefs = preferences
        showTitle = prefs.getBoolean(KEY_TITLE, true)
        showShortcuts = prefs.getBoolean(KEY_SHORTCUTS, true)
        showFavorites = prefs.getBoolean(KEY_FAVORITES, true)
        wallpaperDim = prefs.getFloat(KEY_DIM, DEFAULT_DIM)
        wallpaperVersion = if (wallpaperFile(context).isFile) prefs.getLong(KEY_WALLPAPER, 1L) else 0L
        forgetBing(context)
    }

    fun saveShowTitle(value: Boolean) {
        showTitle = value
        prefs.edit { putBoolean(KEY_TITLE, value) }
    }

    fun saveShowShortcuts(value: Boolean) {
        showShortcuts = value
        prefs.edit { putBoolean(KEY_SHORTCUTS, value) }
    }

    fun saveShowFavorites(value: Boolean) {
        showFavorites = value
        prefs.edit { putBoolean(KEY_FAVORITES, value) }
    }

    fun saveWallpaperDim(value: Float) {
        wallpaperDim = value.coerceIn(0f, MAX_DIM)
        prefs.edit { putFloat(KEY_DIM, wallpaperDim) }
    }

    /** IDs of the home page shortcuts in the order the user arranged them. */
    fun shortcutOrder(): List<Long> =
        prefs.getString(KEY_SHORTCUT_ORDER, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    fun saveShortcutOrder(ids: List<Long>) {
        prefs.edit { putString(KEY_SHORTCUT_ORDER, ids.joinToString(",")) }
    }

    fun wallpaperFile(context: Context) = File(context.filesDir, WALLPAPER_FILE)

    fun removeWallpaper(context: Context) {
        wallpaperFile(context).delete()
        wallpaperVersion = 0L
        prefs.edit { remove(KEY_WALLPAPER) }
    }

    /**
     * Copies the image at [uri] into the app as the wallpaper.
     *
     * @return false if the file is not a readable image or is too large.
     */
    suspend fun importWallpaper(context: Context, uri: Uri): Boolean {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
                    ?: return@runCatching false
                val bitmap = decodeScaled(bytes) ?: return@runCatching false
                val target = wallpaperFile(context)
                val tmp = File(context.filesDir, "$WALLPAPER_FILE.tmp")
                tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                bitmap.recycle()
                tmp.renameTo(target) || run {
                    tmp.delete()
                    false
                }
            }.getOrDefault(false)
        }
        if (ok) {
            val version = System.currentTimeMillis()
            wallpaperVersion = version
            prefs.edit { putLong(KEY_WALLPAPER, version) }
        }
        return ok
    }

    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > MAX_INPUT_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeScaled(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null

        val rotation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).rotationDegrees
        }.getOrDefault(0)
        if (rotation == 0) return decoded
        val rotated = Bitmap.createBitmap(
            decoded,
            0,
            0,
            decoded.width,
            decoded.height,
            Matrix().apply { postRotate(rotation.toFloat()) },
            true,
        )
        if (rotated != decoded) decoded.recycle()
        return rotated
    }

    /** Batch 3 showed Bing's photo of the day; it is gone, so is everything it stored. */
    private fun forgetBing(context: Context) {
        File(context.filesDir, "rufox_bing.jpg").delete()
        prefs.edit {
            listOf("wallpaper", "day", "attempt", "caption", "link").forEach { remove("pref_key_rufox_bing_$it") }
        }
    }

}
