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
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.UUID

internal data class RufoxShortcutFolder(
    val id: String,
    val title: String,
    val shortcutIds: List<Long>,
)

internal object RufoxHomePrefs {
    const val MAX_DIM = 0.6f
    const val MAX_FOLDER_TITLE = 40
    const val MAX_FOLDERS = 24

    private const val KEY_TITLE = "pref_key_rufox_home_title"
    private const val KEY_SHORTCUTS = "pref_key_rufox_home_shortcuts"
    private const val KEY_FAVORITES = "pref_key_rufox_home_favorites"
    private const val KEY_WALLPAPER = "pref_key_rufox_home_wallpaper_version"
    private const val KEY_DIM = "pref_key_rufox_home_wallpaper_dim"
    private const val KEY_SHORTCUT_ORDER = "pref_key_rufox_home_shortcut_order"
    private const val KEY_SHORTCUT_FOLDERS = "pref_key_rufox_home_shortcut_folders"
    private const val KEY_GRID_ORDER = "pref_key_rufox_home_grid_order"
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
    var wallpaperVersion by mutableLongStateOf(0L)
        private set
    var wallpaperDim by mutableStateOf(DEFAULT_DIM)
        private set
    var shortcutFolders by mutableStateOf<List<RufoxShortcutFolder>>(emptyList())
        private set
    var homeGridOrder by mutableStateOf<List<String>>(emptyList())
        private set

    fun shortcutKey(id: Long): String = "s:$id"

    fun folderKey(id: String): String = "f:$id"

    fun load(context: Context, preferences: SharedPreferences) {
        if (loaded) return
        loaded = true
        prefs = preferences
        showTitle = prefs.getBoolean(KEY_TITLE, true)
        showShortcuts = prefs.getBoolean(KEY_SHORTCUTS, true)
        showFavorites = prefs.getBoolean(KEY_FAVORITES, true)
        wallpaperDim = prefs.getFloat(KEY_DIM, DEFAULT_DIM)
        wallpaperVersion = if (wallpaperFile(context).isFile) prefs.getLong(KEY_WALLPAPER, 1L) else 0L
        shortcutFolders = prefs.getString(KEY_SHORTCUT_FOLDERS, null)?.let(::parseFolders).orEmpty()
        homeGridOrder = loadGridOrder()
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

    fun saveHomeGridOrder(keys: List<String>) {
        val cleaned = keys.filter { it.startsWith("s:") || it.startsWith("f:") }.distinct()
        homeGridOrder = cleaned
        prefs.edit { putString(KEY_GRID_ORDER, cleaned.joinToString(",")) }
    }

    fun restoreLayout(
        showTitleValue: Boolean,
        showShortcutsValue: Boolean,
        showFavoritesValue: Boolean,
        wallpaperDimValue: Float,
        folders: List<RufoxShortcutFolder>,
        gridOrder: List<String>,
    ) {
        saveShowTitle(showTitleValue)
        saveShowShortcuts(showShortcutsValue)
        saveShowFavorites(showFavoritesValue)
        saveWallpaperDim(wallpaperDimValue)
        saveFolders(folders.take(MAX_FOLDERS))
        saveHomeGridOrder(gridOrder)
    }

    fun createFolder(
        title: String,
        shortcutIds: List<Long> = emptyList(),
        insertAtKey: String? = null,
        currentOrderKeys: List<String> = emptyList(),
    ): RufoxShortcutFolder? {
        if (shortcutFolders.size >= MAX_FOLDERS) return null
        val cleanTitle = cleanFolderTitle(title)
        if (cleanTitle.isEmpty()) return null
        val uniqueIds = shortcutIds.distinct()
        val id = UUID.randomUUID().toString().take(8)
        val folder = RufoxShortcutFolder(id = id, title = cleanTitle, shortcutIds = uniqueIds)

        val cleanedExisting =
            shortcutFolders.map { existing ->
                if (uniqueIds.isEmpty()) {
                    existing
                } else {
                    existing.copy(shortcutIds = existing.shortcutIds.filterNot { it in uniqueIds })
                }
            }
        saveFolders(cleanedExisting + folder)

        val removedKeys = uniqueIds.map(::shortcutKey).toSet()
        val baseOrder = if (currentOrderKeys.isNotEmpty()) currentOrderKeys else homeGridOrder
        val newOrder = baseOrder.toMutableList()
        val targetIndex = insertAtKey?.let { newOrder.indexOf(it) }?.takeIf { it >= 0 }
        newOrder.removeAll(removedKeys)
        val fKey = folderKey(id)
        if (targetIndex != null) {
            val adjusted = targetIndex.coerceAtMost(newOrder.size)
            newOrder.add(adjusted, fKey)
        } else {
            newOrder.add(fKey)
        }
        saveHomeGridOrder(newOrder)
        return folder
    }

    fun renameFolder(folderId: String, title: String) {
        val cleanTitle = cleanFolderTitle(title)
        if (cleanTitle.isEmpty()) return
        saveFolders(
            shortcutFolders.map { folder ->
                if (folder.id == folderId) folder.copy(title = cleanTitle) else folder
            },
        )
    }

    fun addShortcutToFolder(folderId: String, shortcutId: Long) {
        if (shortcutFolders.none { it.id == folderId }) return
        saveFolders(
            shortcutFolders.map { folder ->
                val without = folder.shortcutIds.filterNot { it == shortcutId }
                if (folder.id == folderId) {
                    folder.copy(shortcutIds = without + shortcutId)
                } else {
                    folder.copy(shortcutIds = without)
                }
            },
        )
        saveHomeGridOrder(homeGridOrder.filterNot { it == shortcutKey(shortcutId) })
    }

    fun removeShortcutFromFolder(folderId: String, shortcutId: Long) {
        saveFolders(
            shortcutFolders.map { folder ->
                if (folder.id == folderId) {
                    folder.copy(shortcutIds = folder.shortcutIds.filterNot { it == shortcutId })
                } else {
                    folder
                }
            },
        )
        val sKey = shortcutKey(shortcutId)
        val newOrder = homeGridOrder.toMutableList()
        newOrder.remove(sKey)
        val folderIndex = newOrder.indexOf(folderKey(folderId))
        if (folderIndex >= 0) {
            newOrder.add(folderIndex + 1, sKey)
        } else {
            newOrder.add(sKey)
        }
        saveHomeGridOrder(newOrder)
    }

    fun reorderFolderShortcuts(folderId: String, shortcutIds: List<Long>) {
        val unique = shortcutIds.distinct()
        saveFolders(
            shortcutFolders.map { folder ->
                if (folder.id == folderId) folder.copy(shortcutIds = unique) else folder
            },
        )
    }

    fun ungroupFolder(folderId: String) {
        val target = shortcutFolders.firstOrNull { it.id == folderId } ?: return
        saveFolders(shortcutFolders.filterNot { it.id == folderId })
        val fKey = folderKey(folderId)
        val releasedKeys = target.shortcutIds.map(::shortcutKey)
        val newOrder = homeGridOrder.toMutableList()
        val index = newOrder.indexOf(fKey)
        newOrder.remove(fKey)
        newOrder.removeAll(releasedKeys.toSet())
        if (index >= 0) {
            newOrder.addAll(index, releasedKeys)
        } else {
            newOrder.addAll(releasedKeys)
        }
        saveHomeGridOrder(newOrder)
    }

    fun deleteFolder(folderId: String): List<Long> {
        val target = shortcutFolders.firstOrNull { it.id == folderId } ?: return emptyList()
        saveFolders(shortcutFolders.filterNot { it.id == folderId })
        saveHomeGridOrder(homeGridOrder.filterNot { it == folderKey(folderId) })
        return target.shortcutIds
    }

    fun pruneDeletedShortcuts(validIds: Set<Long>) {
        var foldersChanged = false
        val prunedFolders =
            shortcutFolders.map { folder ->
                val kept = folder.shortcutIds.filter { it in validIds }
                if (kept.size != folder.shortcutIds.size) {
                    foldersChanged = true
                    folder.copy(shortcutIds = kept)
                } else {
                    folder
                }
            }
        if (foldersChanged) {
            saveFolders(prunedFolders)
        }
        val validFolderKeys = prunedFolders.map { folderKey(it.id) }.toSet()
        val cleanedOrder =
            homeGridOrder.filter { key ->
                when {
                    key.startsWith("s:") -> key.removePrefix("s:").toLongOrNull()?.let { it in validIds } == true
                    key.startsWith("f:") -> key in validFolderKeys
                    else -> false
                }
            }
        if (cleanedOrder != homeGridOrder) {
            saveHomeGridOrder(cleanedOrder)
        }
    }

    fun wallpaperFile(context: Context) = File(context.filesDir, WALLPAPER_FILE)

    fun removeWallpaper(context: Context) {
        wallpaperFile(context).delete()
        wallpaperVersion = 0L
        prefs.edit { remove(KEY_WALLPAPER) }
    }

    suspend fun importWallpaper(context: Context, uri: Uri): Boolean {
        val bytes =
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
                }.getOrNull()
            } ?: return false
        return importWallpaperBytes(context, bytes)
    }

    suspend fun importWallpaperBytes(context: Context, bytes: ByteArray): Boolean {
        if (bytes.isEmpty() || bytes.size > MAX_INPUT_BYTES) return false
        val ok = withContext(Dispatchers.IO) {
            runCatching {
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

    private fun cleanFolderTitle(title: String): String =
        title.filterNot { it.isISOControl() }.trim().take(MAX_FOLDER_TITLE)

    private fun saveFolders(list: List<RufoxShortcutFolder>) {
        shortcutFolders = list
        prefs.edit { putString(KEY_SHORTCUT_FOLDERS, serializeFolders(list)) }
    }

    private fun loadGridOrder(): List<String> {
        val stored = prefs.getString(KEY_GRID_ORDER, null)
        if (!stored.isNullOrEmpty()) {
            return stored.split(',').filter { it.startsWith("s:") || it.startsWith("f:") }.distinct()
        }
        val legacy = prefs.getString(KEY_SHORTCUT_ORDER, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        return legacy.map(::shortcutKey)
    }

    private fun serializeFolders(list: List<RufoxShortcutFolder>): String =
        JSONArray(
            list.map { folder ->
                JSONObject()
                    .put("id", folder.id)
                    .put("title", folder.title)
                    .put("ids", JSONArray(folder.shortcutIds))
            },
        ).toString()

    private fun parseFolders(json: String): List<RufoxShortcutFolder>? =
        runCatching {
            val array = JSONArray(json)
            val seenIds = mutableSetOf<Long>()
            (0 until minOf(array.length(), MAX_FOLDERS)).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").trim().take(16).ifEmpty { return@mapNotNull null }
                val title = cleanFolderTitle(item.optString("title")).ifEmpty { return@mapNotNull null }
                val idsArray = item.optJSONArray("ids")
                val ids =
                    if (idsArray != null) {
                        (0 until idsArray.length()).mapNotNull { idx ->
                            val sid = idsArray.optLong(idx, -1L).takeIf { it >= 0L } ?: return@mapNotNull null
                            if (seenIds.add(sid)) sid else null
                        }
                    } else {
                        emptyList()
                    }
                RufoxShortcutFolder(id = id, title = title, shortcutIds = ids)
            }.distinctBy { it.id }
        }.getOrNull()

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

    private fun forgetBing(context: Context) {
        File(context.filesDir, "rufox_bing.jpg").delete()
        prefs.edit {
            listOf("wallpaper", "day", "attempt", "caption", "link").forEach { remove("pref_key_rufox_bing_$it") }
        }
    }
}
