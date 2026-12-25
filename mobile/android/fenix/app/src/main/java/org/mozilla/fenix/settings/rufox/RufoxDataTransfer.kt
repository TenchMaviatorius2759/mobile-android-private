package org.mozilla.fenix.settings.rufox

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.bookmark.parser.BookmarksFileParser
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.preferences.BrowserPreference
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.concept.storage.BookmarksStorage
import mozilla.components.concept.storage.bookmarks.InsertableBookmarkTreeNode
import mozilla.components.feature.top.sites.TopSite
import mozilla.components.lib.bookmark.parser.jsoup.jsoupParser
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.components.Components
import org.mozilla.fenix.components.menu.configuration.RufoxMenuTiles
import org.mozilla.fenix.containers.RufoxContainers
import org.mozilla.fenix.home.rufox.RufoxHomePrefs
import org.mozilla.fenix.home.rufox.RufoxShortcutFolder

internal enum class RufoxBackupCategory {
    COOKIES,
    SETTINGS,
    BOOKMARKS,
    HOMEPAGE,
}

internal data class RufoxBackupStats(
    val cookieCount: Int = 0,
    val containerCookieCount: Int = 0,
    val settingsPrefCount: Int = 0,
    val bookmarkCount: Int = 0,
    val bookmarkFolderCount: Int = 0,
    val pinnedShortcutCount: Int = 0,
    val homeFolderCount: Int = 0,
    val hasWallpaper: Boolean = false,
)

internal data class RufoxBackupDocument(
    val cookies: List<RufoxCookie>? = null,
    val settings: RufoxSettingsSnapshot? = null,
    val bookmarks: Map<String, List<RufoxBookmarkEntry>>? = null,
    val homepage: RufoxHomepageSnapshot? = null,
) {
    val availableCategories: Set<RufoxBackupCategory>
        get() = buildSet {
            if (cookies != null) add(RufoxBackupCategory.COOKIES)
            if (settings != null) add(RufoxBackupCategory.SETTINGS)
            if (bookmarks != null) add(RufoxBackupCategory.BOOKMARKS)
            if (homepage != null) add(RufoxBackupCategory.HOMEPAGE)
        }

    fun stats(): RufoxBackupStats {
        val cookieList = cookies.orEmpty()
        val containerCookies = cookieList.count { RufoxCookieTransfer.isValidContainerStoreId(it.storeId) }
        var bmItems = 0
        var bmFolders = 0
        fun walk(entries: List<RufoxBookmarkEntry>) {
            for (entry in entries) {
                when (entry) {
                    is RufoxBookmarkEntry.Item -> bmItems++
                    is RufoxBookmarkEntry.Folder -> {
                        bmFolders++
                        walk(entry.children)
                    }
                }
            }
        }
        bookmarks?.values?.forEach(::walk)
        return RufoxBackupStats(
            cookieCount = cookieList.size,
            containerCookieCount = containerCookies,
            settingsPrefCount =
                (settings?.prefs?.size ?: 0) + (settings?.geckoPrefs?.size ?: 0),
            bookmarkCount = bmItems,
            bookmarkFolderCount = bmFolders,
            pinnedShortcutCount = homepage?.pinned?.size ?: 0,
            homeFolderCount = homepage?.folders?.size ?: 0,
            hasWallpaper = homepage?.wallpaperBase64?.isNotEmpty() == true,
        )
    }
}

internal data class RufoxSettingsSnapshot(
    val prefs: Map<String, Any>,
    val menuVisible: List<String>?,
    val menuHidden: List<String>?,
    val geckoPrefs: List<RufoxGeckoPrefEntry>,
)

internal data class RufoxGeckoPrefEntry(
    val name: String,
    val value: Any,
)

internal sealed interface RufoxBookmarkEntry {
    data class Item(val title: String, val url: String) : RufoxBookmarkEntry

    data class Folder(val title: String, val children: List<RufoxBookmarkEntry>) : RufoxBookmarkEntry
}

internal data class RufoxPinnedEntry(
    val key: String,
    val title: String,
    val url: String,
)

internal data class RufoxHomeFolderEntry(
    val id: String,
    val title: String,
    val shortcutKeys: List<String>,
)

internal data class RufoxHomepageSnapshot(
    val showTitle: Boolean,
    val showShortcuts: Boolean,
    val showFavorites: Boolean,
    val wallpaperDim: Float,
    val pinned: List<RufoxPinnedEntry>,
    val folders: List<RufoxHomeFolderEntry>,
    val gridOrder: List<String>,
    val wallpaperBase64: String?,
)

internal sealed interface RufoxParsedTransferFile {
    data class EncryptedBackup(val envelope: JSONObject) : RufoxParsedTransferFile

    data class EncryptedCookies(val envelope: JSONObject) : RufoxParsedTransferFile

    data class Ready(val document: RufoxBackupDocument) : RufoxParsedTransferFile
}

internal data class RufoxTransferSummary(
    val cookiesWritten: Int = 0,
    val settingsRestored: Boolean = false,
    val bookmarksAdded: Int = 0,
    val homepageRestored: Boolean = false,
)

@OptIn(ExperimentalAndroidComponentsApi::class)
internal object RufoxDataTransfer {
    private const val BACKUP_FORMAT = "rufox-backup"
    private const val ENCRYPTED_BACKUP_FORMAT = "rufox-backup-encrypted"
    private const val COOKIE_ENCRYPTED_FORMAT = "rufox-cookies"
    private const val VERSION = 1

    const val MAX_FILE_BYTES = 16 * 1024 * 1024
    private const val MAX_WALLPAPER_BYTES = 6 * 1024 * 1024
    private const val MAX_BOOKMARKS = 20_000
    private const val MAX_BOOKMARK_DEPTH = 32
    private const val MAX_PREFS = 600
    private const val MAX_PREF_STRING_LEN = 65_536
    private const val MAX_PINNED = 200
    private const val GECKO_PREF_TIMEOUT_MS = 5_000L

    private val allowedBookmarkSchemes = setOf("http", "https", "about")
    private val allowedPinnedSchemes = setOf("http", "https")

    private val excludedPrefPrefixes =
        listOf(
            "pref_key_rufox_home_",
            "pref_key_rufox_bing_",
            "pref_key_cfr_",
            "pref_key_last_cfr",
            "pref_key_fxa_",
            "pref_key_sync_",
            "pref_key_nimbus_",
            "pref_key_glean_",
            "pref_key_metrics_",
        )

    private val excludedPrefKeys =
        setOf(
            "pref_key_private_browsing_locked_enabled",
            "pref_key_last_review_prompt_shown_time",
            "pref_key_number_of_app_launches",
            "pref_key_open_tabs_count",
            "pref_key_top_sites_size",
            "pref_key_installed_search_addons_count",
            "pref_key_installed_search_addons_list",
            "pref_key_installed_addons_count",
            "pref_key_installed_addons_list",
            "pref_key_enabled_addons_count",
            "pref_key_enabled_addons_list",
            "pref_key_search_widget_installed",
            "pref_key_last_maintenance_storage_validation_time",
        )

    private val allowedGeckoPrefNames: Set<String>
        get() = (RufoxGeckoPrefsCatalog.allNames + RufoxTrackingChecks.names + RufoxMinistryTrust.PREF).toSet()

    private val bookmarkRoots =
        listOf(
            "mobile" to BookmarkRoot.Mobile.id,
            "toolbar" to BookmarkRoot.Toolbar.id,
            "menu" to BookmarkRoot.Menu.id,
            "unfiled" to BookmarkRoot.Unfiled.id,
        )

    suspend fun inspectCurrentDevice(
        context: Context,
        components: Components,
        cookieManager: RufoxCookieManager,
    ): RufoxBackupStats {
        val prefs = components.settings.preferences
        RufoxHomePrefs.load(context, prefs)
        val cookies =
            runCatching { cookieManager.listAll(RufoxContainers.all.map { it.contextId }) }
                .getOrDefault(emptyList())
        val containerCookies = cookies.count { RufoxCookieTransfer.isValidContainerStoreId(it.storeId) }
        val (bmItems, bmFolders) = countBookmarks(components.core.bookmarksStorage)
        val pinnedCount =
            withContext(Dispatchers.IO) {
                runCatching { components.core.pinnedSiteStorage.getPinnedSites().filterIsInstance<TopSite.Pinned>().size }
                    .getOrDefault(0)
            }
        val prefCount = exportablePrefs(prefs).size
        return RufoxBackupStats(
            cookieCount = cookies.size,
            containerCookieCount = containerCookies,
            settingsPrefCount = prefCount,
            bookmarkCount = bmItems,
            bookmarkFolderCount = bmFolders,
            pinnedShortcutCount = pinnedCount,
            homeFolderCount = RufoxHomePrefs.shortcutFolders.size,
            hasWallpaper = RufoxHomePrefs.wallpaperFile(context).isFile,
        )
    }

    suspend fun exportToJson(
        context: Context,
        components: Components,
        cookieManager: RufoxCookieManager,
        categories: Set<RufoxBackupCategory>,
        password: CharArray?,
    ): Pair<String, RufoxBackupStats> {
        val prefs = components.settings.preferences
        RufoxHomePrefs.load(context, prefs)
        val cookies =
            if (RufoxBackupCategory.COOKIES in categories) {
                cookieManager.listAll(RufoxContainers.all.map { it.contextId })
            } else {
                null
            }
        val settings =
            if (RufoxBackupCategory.SETTINGS in categories) {
                collectSettings(components, prefs)
            } else {
                null
            }
        val bookmarks =
            if (RufoxBackupCategory.BOOKMARKS in categories) {
                collectBookmarks(components.core.bookmarksStorage)
            } else {
                null
            }
        val homepage =
            if (RufoxBackupCategory.HOMEPAGE in categories) {
                collectHomepage(context, components)
            } else {
                null
            }
        val document =
            RufoxBackupDocument(
                cookies = cookies,
                settings = settings,
                bookmarks = bookmarks,
                homepage = homepage,
            )
        val plain = serializeDocument(document).toString(2)
        val output =
            if (password != null) {
                RufoxCookieTransfer.encryptPayload(
                    plainText = plain,
                    password = password,
                    format = ENCRYPTED_BACKUP_FORMAT,
                    version = VERSION,
                )
            } else {
                plain
            }
        return output to document.stats()
    }

    suspend fun parseIncomingFile(context: Context, text: String): RufoxParsedTransferFile {
        val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (trimmed.isEmpty()) throw IllegalArgumentException("empty file")
        if (trimmed.startsWith("<") || trimmed.contains("NETSCAPE-Bookmark-file", ignoreCase = true)) {
            val parser =
                BookmarksFileParser.jsoupParser(
                    rootFolderName = context.getString(R.string.bookmark_import_destination_default_name),
                )
            val parsed =
                parser.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8))).getOrThrow()
            val entries = convertInsertableChildren(parsed.folder.children, 0)
            require(entries.isNotEmpty()) { "no bookmarks in html" }
            return RufoxParsedTransferFile.Ready(
                RufoxBackupDocument(bookmarks = mapOf("mobile" to entries)),
            )
        }
        return try {
            when {
                trimmed.startsWith("{") -> {
                    val json = JSONObject(trimmed)
                    when (json.optString("format")) {
                        ENCRYPTED_BACKUP_FORMAT -> RufoxParsedTransferFile.EncryptedBackup(json)
                        COOKIE_ENCRYPTED_FORMAT -> RufoxParsedTransferFile.EncryptedCookies(json)
                        BACKUP_FORMAT -> RufoxParsedTransferFile.Ready(deserializeDocument(json))
                        else -> throw IllegalArgumentException("unsupported format")
                    }
                }
                else -> {
                    when (val parsed = RufoxCookieTransfer.read(trimmed)) {
                        is RufoxCookieFile.Plain ->
                            RufoxParsedTransferFile.Ready(RufoxBackupDocument(cookies = parsed.cookies))
                        is RufoxCookieFile.Encrypted ->
                            RufoxParsedTransferFile.EncryptedCookies(parsed.envelope)
                    }
                }
            }
        } catch (e: JSONException) {
            throw IllegalArgumentException("invalid json", e)
        }
    }

    fun unlockBackup(envelope: JSONObject, password: CharArray): RufoxBackupDocument {
        val plain =
            RufoxCookieTransfer.decryptPayload(
                envelope = envelope,
                password = password,
                expectedFormat = ENCRYPTED_BACKUP_FORMAT,
                expectedVersion = VERSION,
            )
        return deserializeDocument(JSONObject(plain))
    }

    fun unlockCookies(envelope: JSONObject, password: CharArray): RufoxBackupDocument =
        RufoxBackupDocument(cookies = RufoxCookieTransfer.decrypt(envelope, password))

    suspend fun importDocument(
        context: Context,
        components: Components,
        cookieManager: RufoxCookieManager,
        document: RufoxBackupDocument,
        categories: Set<RufoxBackupCategory>,
    ): RufoxTransferSummary {
        var settingsRestored = false
        var cookiesWritten = 0
        var bookmarksAdded = 0
        var homepageRestored = false

        if (RufoxBackupCategory.SETTINGS in categories && document.settings != null) {
            restoreSettings(components, document.settings)
            settingsRestored = true
        }
        if (RufoxBackupCategory.COOKIES in categories && document.cookies != null) {
            cookiesWritten = cookieManager.set(document.cookies)
        }
        if (RufoxBackupCategory.BOOKMARKS in categories && document.bookmarks != null) {
            bookmarksAdded = restoreBookmarks(components.core.bookmarksStorage, document.bookmarks)
        }
        if (RufoxBackupCategory.HOMEPAGE in categories && document.homepage != null) {
            restoreHomepage(context, components, document.homepage)
            homepageRestored = true
        }

        return RufoxTransferSummary(
            cookiesWritten = cookiesWritten,
            settingsRestored = settingsRestored,
            bookmarksAdded = bookmarksAdded,
            homepageRestored = homepageRestored,
        )
    }

    private fun isExportablePrefKey(key: String): Boolean {
        if (key in excludedPrefKeys) return false
        return excludedPrefPrefixes.none { key.startsWith(it) }
    }

    private fun exportablePrefs(prefs: SharedPreferences): Map<String, Any> =
        prefs.all.entries
            .asSequence()
            .mapNotNull { (key, value) ->
                if (value != null && isExportablePrefKey(key)) key to value else null
            }
            .take(MAX_PREFS)
            .toMap()

    private suspend fun collectSettings(
        components: Components,
        prefs: SharedPreferences,
    ): RufoxSettingsSnapshot {
        val exportedPrefs = exportablePrefs(prefs)
        val menuInfo = components.menuCustomizationRepository.customizedMenuInfo.value
        val geckoPrefs = readModifiedGeckoPrefs(components.core.engine)
        return RufoxSettingsSnapshot(
            prefs = exportedPrefs,
            menuVisible = menuInfo?.visibleSectionIds,
            menuHidden = menuInfo?.hiddenSectionIds,
            geckoPrefs = geckoPrefs,
        )
    }

    private suspend fun readModifiedGeckoPrefs(engine: Engine): List<RufoxGeckoPrefEntry> {
        val names = allowedGeckoPrefNames.toList()
        val fetched: List<BrowserPreference<*>> =
            withTimeoutOrNull(GECKO_PREF_TIMEOUT_MS) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine { cont ->
                        engine.getBrowserPrefs(
                            prefs = names,
                            onSuccess = { list -> if (cont.isActive) cont.resume(list) },
                            onError = { if (cont.isActive) cont.resume(emptyList()) },
                        )
                    }
                }
            } ?: emptyList()
        return fetched.mapNotNull { pref ->
            if (!pref.hasUserChangedValue) return@mapNotNull null
            val v = pref.userValue ?: return@mapNotNull null
            if (v is Boolean || v is Int || v is String) {
                RufoxGeckoPrefEntry(pref.pref, v)
            } else {
                null
            }
        }
    }

    private suspend fun restoreSettings(components: Components, snapshot: RufoxSettingsSnapshot) {
        val prefs = components.settings.preferences
        prefs.edit {
            for ((key, value) in snapshot.prefs) {
                if (!isExportablePrefKey(key)) continue
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value.take(MAX_PREF_STRING_LEN))
                    is Set<*> -> {
                        val strings =
                            value.mapNotNull { (it as? String)?.take(MAX_PREF_STRING_LEN) }.toSet()
                        putStringSet(key, strings)
                    }
                }
            }
        }
        RufoxContainers.init(prefs)
        RufoxMenuTiles.init(prefs)
        if (snapshot.menuVisible != null && snapshot.menuHidden != null) {
            components.menuCustomizationRepository.save(snapshot.menuVisible, snapshot.menuHidden)
        }
        val engine = components.core.engine
        val allowed = allowedGeckoPrefNames
        for (entry in snapshot.geckoPrefs) {
            if (entry.name !in allowed) continue
            writeGeckoPref(engine, entry)
        }
        withContext(Dispatchers.Main) {
            runCatching { components.core.rufoxDarkMode.apply(engine) }
            runCatching { components.core.rufoxPageTranslator.apply(engine) }
        }
    }

    private suspend fun writeGeckoPref(engine: Engine, entry: RufoxGeckoPrefEntry) {
        withTimeoutOrNull(GECKO_PREF_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<Unit> { cont ->
                    val onDone = { if (cont.isActive) cont.resume(Unit) }
                    val onErr: (Throwable) -> Unit = { if (cont.isActive) cont.resume(Unit) }
                    when (val v = entry.value) {
                        is Boolean -> engine.setBrowserPref(entry.name, v, Branch.USER, onDone, onErr)
                        is Int -> engine.setBrowserPref(entry.name, v, Branch.USER, onDone, onErr)
                        is String -> engine.setBrowserPref(entry.name, v, Branch.USER, onDone, onErr)
                        else -> onDone()
                    }
                }
            }
        }
    }

    private suspend fun countBookmarks(storage: BookmarksStorage): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            var items = 0
            var folders = 0
            fun walk(node: BookmarkNode, depth: Int) {
                if (depth > MAX_BOOKMARK_DEPTH) return
                for (child in node.children.orEmpty()) {
                    when (child.type) {
                        BookmarkNodeType.ITEM -> items++
                        BookmarkNodeType.FOLDER -> {
                            folders++
                            walk(child, depth + 1)
                        }
                        BookmarkNodeType.SEPARATOR -> Unit
                    }
                }
            }
            for ((_, rootGuid) in bookmarkRoots) {
                storage.getTree(rootGuid, recursive = true).getOrNull()?.let { walk(it, 0) }
            }
            items to folders
        }

    private suspend fun collectBookmarks(storage: BookmarksStorage): Map<String, List<RufoxBookmarkEntry>> =
        withContext(Dispatchers.IO) {
            val counter = IntArray(1)
            fun convert(node: BookmarkNode, depth: Int): List<RufoxBookmarkEntry> {
                if (depth > MAX_BOOKMARK_DEPTH || counter[0] >= MAX_BOOKMARKS) return emptyList()
                return node.children.orEmpty().mapNotNull { child ->
                    if (counter[0] >= MAX_BOOKMARKS) return@mapNotNull null
                    when (child.type) {
                        BookmarkNodeType.ITEM -> {
                            val url = child.url?.takeIf(::isSafeBookmarkUrl) ?: return@mapNotNull null
                            counter[0]++
                            RufoxBookmarkEntry.Item(title = child.title.orEmpty(), url = url)
                        }
                        BookmarkNodeType.FOLDER -> {
                            counter[0]++
                            RufoxBookmarkEntry.Folder(
                                title = child.title.orEmpty(),
                                children = convert(child, depth + 1),
                            )
                        }
                        BookmarkNodeType.SEPARATOR -> null
                    }
                }
            }
            buildMap {
                for ((key, rootGuid) in bookmarkRoots) {
                    val root = storage.getTree(rootGuid, recursive = true).getOrNull() ?: continue
                    val entries = convert(root, 0)
                    if (entries.isNotEmpty()) put(key, entries)
                }
            }
        }

    private suspend fun restoreBookmarks(
        storage: BookmarksStorage,
        roots: Map<String, List<RufoxBookmarkEntry>>,
    ): Int =
        withContext(Dispatchers.IO) {
            var added = 0
            suspend fun insertList(parentGuid: String, entries: List<RufoxBookmarkEntry>, depth: Int) {
                if (depth > MAX_BOOKMARK_DEPTH || added >= MAX_BOOKMARKS) return
                val existing = storage.getTree(parentGuid, recursive = false).getOrNull()?.children.orEmpty()
                val existingUrls =
                    existing.filter { it.type == BookmarkNodeType.ITEM }.mapNotNull { it.url }.toMutableSet()
                val existingFolders =
                    existing
                        .mapNotNull { node ->
                            if (node.type != BookmarkNodeType.FOLDER) return@mapNotNull null
                            node.title?.takeIf { it.isNotEmpty() }?.let { it to node.guid }
                        }
                        .toMap(mutableMapOf())
                for (entry in entries) {
                    if (added >= MAX_BOOKMARKS) break
                    when (entry) {
                        is RufoxBookmarkEntry.Item -> {
                            if (!isSafeBookmarkUrl(entry.url) || entry.url in existingUrls) continue
                            storage.addItem(
                                parentGuid = parentGuid,
                                url = entry.url,
                                title = entry.title.take(512),
                                position = null,
                            ).onSuccess {
                                existingUrls.add(entry.url)
                                added++
                            }
                        }
                        is RufoxBookmarkEntry.Folder -> {
                            val title = entry.title.trim().take(256).ifEmpty { "Folder" }
                            val folderGuid =
                                existingFolders[title]
                                    ?: storage
                                        .addFolder(parentGuid = parentGuid, title = title, position = null)
                                        .getOrNull()
                                        ?.also { existingFolders[title] = it }
                                    ?: continue
                            insertList(folderGuid, entry.children, depth + 1)
                        }
                    }
                }
            }
            for ((key, rootGuid) in bookmarkRoots) {
                val entries = roots[key] ?: continue
                insertList(rootGuid, entries, 0)
            }
            added
        }

    private suspend fun collectHomepage(
        context: Context,
        components: Components,
    ): RufoxHomepageSnapshot {
        val pinnedSites =
            withContext(Dispatchers.IO) {
                components.core.pinnedSiteStorage
                    .getPinnedSites()
                    .filterIsInstance<TopSite.Pinned>()
                    .take(MAX_PINNED)
            }
        val idToKey = HashMap<Long, String>()
        val pinnedEntries =
            pinnedSites.mapIndexed { idx, site ->
                val key = "p$idx"
                site.id?.let { idToKey[it] = key }
                RufoxPinnedEntry(
                    key = key,
                    title = site.title.orEmpty(),
                    url = site.url,
                )
            }
        val folders =
            RufoxHomePrefs.shortcutFolders.map { folder ->
                RufoxHomeFolderEntry(
                    id = folder.id,
                    title = folder.title,
                    shortcutKeys = folder.shortcutIds.mapNotNull { idToKey[it] },
                )
            }
        val gridOrder =
            RufoxHomePrefs.homeGridOrder.mapNotNull { itemKey ->
                when {
                    itemKey.startsWith("s:") -> {
                        val sid = itemKey.removePrefix("s:").toLongOrNull() ?: return@mapNotNull null
                        idToKey[sid]?.let { "s:$it" }
                    }
                    itemKey.startsWith("f:") -> itemKey
                    else -> null
                }
            }
        val wallpaperBase64 =
            withContext(Dispatchers.IO) {
                val file = RufoxHomePrefs.wallpaperFile(context)
                if (file.isFile && file.length() in 1..MAX_WALLPAPER_BYTES) {
                    runCatching { Base64.getEncoder().encodeToString(file.readBytes()) }.getOrNull()
                } else {
                    null
                }
            }
        return RufoxHomepageSnapshot(
            showTitle = RufoxHomePrefs.showTitle,
            showShortcuts = RufoxHomePrefs.showShortcuts,
            showFavorites = RufoxHomePrefs.showFavorites,
            wallpaperDim = RufoxHomePrefs.wallpaperDim,
            pinned = pinnedEntries,
            folders = folders,
            gridOrder = gridOrder,
            wallpaperBase64 = wallpaperBase64,
        )
    }

    private suspend fun restoreHomepage(
        context: Context,
        components: Components,
        snapshot: RufoxHomepageSnapshot,
    ) {
        val prefs = components.settings.preferences
        RufoxHomePrefs.load(context, prefs)
        val storage = components.core.pinnedSiteStorage
        val existingByUrl =
            withContext(Dispatchers.IO) {
                storage
                    .getPinnedSites()
                    .filterIsInstance<TopSite.Pinned>()
                    .associateBy { it.url }
            }
        val toAdd =
            snapshot.pinned
                .filter { isSafePinnedUrl(it.url) && it.url !in existingByUrl }
                .take(MAX_PINNED)
        withContext(Dispatchers.IO) {
            for (item in toAdd) {
                storage.addPinnedSite(title = item.title.take(256), url = item.url, isDefault = false)
            }
        }
        val allPinned =
            withContext(Dispatchers.IO) {
                storage.getPinnedSites().filterIsInstance<TopSite.Pinned>()
            }
        val urlToId = allPinned.mapNotNull { site -> site.id?.let { site.url to it } }.toMap()
        val keyToNewId =
            snapshot.pinned.mapNotNull { entry -> urlToId[entry.url]?.let { entry.key to it } }.toMap()

        val restoredFolders =
            snapshot.folders.take(RufoxHomePrefs.MAX_FOLDERS).mapNotNull { entry ->
                val cleanId = entry.id.trim().take(16).ifEmpty { UUID.randomUUID().toString().take(8) }
                val cleanTitle = entry.title.trim().take(RufoxHomePrefs.MAX_FOLDER_TITLE)
                if (cleanTitle.isEmpty()) return@mapNotNull null
                val ids = entry.shortcutKeys.mapNotNull { keyToNewId[it] }.distinct()
                RufoxShortcutFolder(id = cleanId, title = cleanTitle, shortcutIds = ids)
            }
        val restoredOrder =
            snapshot.gridOrder.mapNotNull { token ->
                when {
                    token.startsWith("s:") -> {
                        val ref = token.removePrefix("s:")
                        keyToNewId[ref]?.let(RufoxHomePrefs::shortcutKey)
                    }
                    token.startsWith("f:") -> token
                    else -> null
                }
            }
        withContext(Dispatchers.Main) {
            RufoxHomePrefs.restoreLayout(
                showTitleValue = snapshot.showTitle,
                showShortcutsValue = snapshot.showShortcuts,
                showFavoritesValue = snapshot.showFavorites,
                wallpaperDimValue = snapshot.wallpaperDim,
                folders = restoredFolders,
                gridOrder = restoredOrder,
            )
        }
        val b64 = snapshot.wallpaperBase64
        if (!b64.isNullOrEmpty()) {
            val bytes = runCatching { Base64.getDecoder().decode(b64) }.getOrNull()
            if (bytes != null && bytes.size <= MAX_WALLPAPER_BYTES) {
                RufoxHomePrefs.importWallpaperBytes(context, bytes)
            }
        }
        withContext(Dispatchers.IO) {
            runCatching { components.core.topSitesStorage.getTopSites(targetSitesCount = MAX_PINNED) }
        }
    }

    private fun serializeDocument(doc: RufoxBackupDocument): JSONObject {
        val sections = JSONObject()
        doc.cookies?.let { sections.put("cookies", RufoxCookieTransfer.toJsonArray(it)) }
        doc.settings?.let { settings ->
            val prefsObj = JSONObject()
            for ((k, v) in settings.prefs) {
                val entry =
                    when (v) {
                        is Boolean -> JSONObject().put("t", "b").put("v", v)
                        is Int -> JSONObject().put("t", "i").put("v", v)
                        is Long -> JSONObject().put("t", "l").put("v", v)
                        is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                        is String -> JSONObject().put("t", "s").put("v", v)
                        is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(v.filterIsInstance<String>()))
                        else -> null
                    }
                if (entry != null) prefsObj.put(k, entry)
            }
            val geckoArr = JSONArray()
            for (g in settings.geckoPrefs) {
                val obj =
                    when (val v = g.value) {
                        is Boolean -> JSONObject().put("n", g.name).put("t", "b").put("v", v)
                        is Int -> JSONObject().put("n", g.name).put("t", "i").put("v", v)
                        is String -> JSONObject().put("n", g.name).put("t", "s").put("v", v)
                        else -> null
                    }
                if (obj != null) geckoArr.put(obj)
            }
            val settingsJson =
                JSONObject()
                    .put("prefs", prefsObj)
                    .put("geckoPrefs", geckoArr)
            if (settings.menuVisible != null && settings.menuHidden != null) {
                settingsJson.put(
                    "menu",
                    JSONObject()
                        .put("visible", JSONArray(settings.menuVisible))
                        .put("hidden", JSONArray(settings.menuHidden)),
                )
            }
            sections.put("settings", settingsJson)
        }
        doc.bookmarks?.let { roots ->
            val bmObj = JSONObject()
            for ((key, list) in roots) {
                bmObj.put(key, serializeBookmarkList(list))
            }
            sections.put("bookmarks", bmObj)
        }
        doc.homepage?.let { home ->
            val pinnedArr =
                JSONArray(
                    home.pinned.map { p ->
                        JSONObject().put("k", p.key).put("title", p.title).put("url", p.url)
                    },
                )
            val foldersArr =
                JSONArray(
                    home.folders.map { f ->
                        JSONObject()
                            .put("id", f.id)
                            .put("title", f.title)
                            .put("keys", JSONArray(f.shortcutKeys))
                    },
                )
            val homeJson =
                JSONObject()
                    .put("showTitle", home.showTitle)
                    .put("showShortcuts", home.showShortcuts)
                    .put("showFavorites", home.showFavorites)
                    .put("wallpaperDim", home.wallpaperDim.toDouble())
                    .put("pinned", pinnedArr)
                    .put("folders", foldersArr)
                    .put("gridOrder", JSONArray(home.gridOrder))
            if (!home.wallpaperBase64.isNullOrEmpty()) {
                homeJson.put("wallpaperBase64", home.wallpaperBase64)
            }
            sections.put("homepage", homeJson)
        }
        return JSONObject()
            .put("format", BACKUP_FORMAT)
            .put("version", VERSION)
            .put("createdAt", System.currentTimeMillis())
            .put("sections", sections)
    }

    private fun deserializeDocument(root: JSONObject): RufoxBackupDocument {
        require(root.optString("format") == BACKUP_FORMAT) { "unexpected backup format" }
        require(root.optInt("version") == VERSION) { "unsupported backup version" }
        val sections = root.optJSONObject("sections") ?: throw IllegalArgumentException("missing sections")

        val cookies = sections.optJSONArray("cookies")?.let(RufoxCookieTransfer::parseJsonList)
        val settings = sections.optJSONObject("settings")?.let(::deserializeSettings)
        val bookmarks = sections.optJSONObject("bookmarks")?.let(::deserializeBookmarks)
        val homepage = sections.optJSONObject("homepage")?.let(::deserializeHomepage)
        val doc =
            RufoxBackupDocument(
                cookies = cookies,
                settings = settings,
                bookmarks = bookmarks,
                homepage = homepage,
            )
        require(doc.availableCategories.isNotEmpty()) { "empty backup" }
        return doc
    }

    private fun deserializeSettings(obj: JSONObject): RufoxSettingsSnapshot {
        val prefsMap = LinkedHashMap<String, Any>()
        val prefsObj = obj.optJSONObject("prefs")
        if (prefsObj != null) {
            val keys = prefsObj.keys()
            while (keys.hasNext() && prefsMap.size < MAX_PREFS) {
                val key = keys.next()
                if (!isExportablePrefKey(key)) continue
                val entry = prefsObj.optJSONObject(key) ?: continue
                val value: Any? =
                    when (entry.optString("t")) {
                        "b" -> entry.optBoolean("v")
                        "i" -> entry.optInt("v")
                        "l" -> entry.optLong("v")
                        "f" -> entry.optDouble("v").takeIf { it.isFinite() }?.toFloat()
                        "s" -> entry.optString("v").take(MAX_PREF_STRING_LEN)
                        "ss" -> {
                            val arr = entry.optJSONArray("v") ?: JSONArray()
                            (0 until arr.length()).map { idx ->
                                arr.optString(idx).take(MAX_PREF_STRING_LEN)
                            }.toSet()
                        }
                        else -> null
                    }
                if (value != null) prefsMap[key] = value
            }
        }
        val menuObj = obj.optJSONObject("menu")
        val visible = menuObj?.optJSONArray("visible")?.toStringList()
        val hidden = menuObj?.optJSONArray("hidden")?.toStringList()
        val geckoArr = obj.optJSONArray("geckoPrefs") ?: JSONArray()
        val allowed = allowedGeckoPrefNames
        val geckoList =
            (0 until minOf(geckoArr.length(), MAX_PREFS)).mapNotNull { idx ->
                val item = geckoArr.optJSONObject(idx) ?: return@mapNotNull null
                val name = item.optString("n").takeIf { it in allowed } ?: return@mapNotNull null
                val value: Any? =
                    when (item.optString("t")) {
                        "b" -> item.optBoolean("v")
                        "i" -> item.optInt("v")
                        "s" -> item.optString("v").take(MAX_PREF_STRING_LEN)
                        else -> null
                    }
                value?.let { RufoxGeckoPrefEntry(name, it) }
            }
        return RufoxSettingsSnapshot(
            prefs = prefsMap,
            menuVisible = visible,
            menuHidden = hidden,
            geckoPrefs = geckoList,
        )
    }

    private fun serializeBookmarkList(list: List<RufoxBookmarkEntry>): JSONArray =
        JSONArray(
            list.map { entry ->
                when (entry) {
                    is RufoxBookmarkEntry.Item ->
                        JSONObject().put("t", "i").put("title", entry.title).put("url", entry.url)
                    is RufoxBookmarkEntry.Folder ->
                        JSONObject()
                            .put("t", "f")
                            .put("title", entry.title)
                            .put("children", serializeBookmarkList(entry.children))
                }
            },
        )

    private fun deserializeBookmarks(obj: JSONObject): Map<String, List<RufoxBookmarkEntry>> {
        val counter = IntArray(1)
        fun parseArray(arr: JSONArray, depth: Int): List<RufoxBookmarkEntry> {
            if (depth > MAX_BOOKMARK_DEPTH || counter[0] >= MAX_BOOKMARKS) return emptyList()
            return (0 until arr.length()).mapNotNull { idx ->
                if (counter[0] >= MAX_BOOKMARKS) return@mapNotNull null
                val item = arr.optJSONObject(idx) ?: return@mapNotNull null
                when (item.optString("t")) {
                    "i" -> {
                        val url = item.optString("url").takeIf(::isSafeBookmarkUrl) ?: return@mapNotNull null
                        counter[0]++
                        RufoxBookmarkEntry.Item(title = item.optString("title"), url = url)
                    }
                    "f" -> {
                        counter[0]++
                        val children = item.optJSONArray("children")?.let { parseArray(it, depth + 1) }.orEmpty()
                        RufoxBookmarkEntry.Folder(title = item.optString("title"), children = children)
                    }
                    else -> null
                }
            }
        }
        return buildMap {
            for ((key, _) in bookmarkRoots) {
                val arr = obj.optJSONArray(key) ?: continue
                put(key, parseArray(arr, 0))
            }
        }
    }

    private fun deserializeHomepage(obj: JSONObject): RufoxHomepageSnapshot {
        val pinnedArr = obj.optJSONArray("pinned") ?: JSONArray()
        val pinned =
            (0 until minOf(pinnedArr.length(), MAX_PINNED)).mapNotNull { idx ->
                val item = pinnedArr.optJSONObject(idx) ?: return@mapNotNull null
                val url = item.optString("url").takeIf(::isSafePinnedUrl) ?: return@mapNotNull null
                val key = item.optString("k").ifEmpty { "p$idx" }
                RufoxPinnedEntry(key = key, title = item.optString("title"), url = url)
            }
        val foldersArr = obj.optJSONArray("folders") ?: JSONArray()
        val folders =
            (0 until minOf(foldersArr.length(), RufoxHomePrefs.MAX_FOLDERS)).mapNotNull { idx ->
                val item = foldersArr.optJSONObject(idx) ?: return@mapNotNull null
                val title = item.optString("title").trim()
                if (title.isEmpty()) return@mapNotNull null
                val id = item.optString("id").trim().ifEmpty { UUID.randomUUID().toString().take(8) }
                val keys = item.optJSONArray("keys")?.toStringList().orEmpty()
                RufoxHomeFolderEntry(id = id, title = title, shortcutKeys = keys)
            }
        val gridOrder = obj.optJSONArray("gridOrder")?.toStringList().orEmpty()
        val wallpaper = obj.optString("wallpaperBase64").takeIf { it.isNotEmpty() }
        return RufoxHomepageSnapshot(
            showTitle = obj.optBoolean("showTitle", true),
            showShortcuts = obj.optBoolean("showShortcuts", true),
            showFavorites = obj.optBoolean("showFavorites", true),
            wallpaperDim =
                obj.optDouble("wallpaperDim", 0.25)
                    .takeIf { it.isFinite() }
                    ?.toFloat()
                    ?.coerceIn(0f, RufoxHomePrefs.MAX_DIM) ?: 0.25f,
            pinned = pinned,
            folders = folders,
            gridOrder = gridOrder,
            wallpaperBase64 = wallpaper,
        )
    }

    private fun convertInsertableChildren(
        children: List<InsertableBookmarkTreeNode>,
        depth: Int,
    ): List<RufoxBookmarkEntry> {
        if (depth > MAX_BOOKMARK_DEPTH) return emptyList()
        return children.mapNotNull { node ->
            when (node) {
                is InsertableBookmarkTreeNode.Item ->
                    node.url.takeIf(::isSafeBookmarkUrl)?.let {
                        RufoxBookmarkEntry.Item(title = node.title.orEmpty(), url = it)
                    }
                is InsertableBookmarkTreeNode.Folder ->
                    RufoxBookmarkEntry.Folder(
                        title = node.title.orEmpty(),
                        children = convertInsertableChildren(node.children, depth + 1),
                    )
                is InsertableBookmarkTreeNode.Separator -> null
            }
        }
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).mapNotNull { idx -> optString(idx).takeIf { it.isNotEmpty() } }

    private fun isSafeBookmarkUrl(url: String): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        return scheme in allowedBookmarkSchemes && url.length <= 8192
    }

    private fun isSafePinnedUrl(url: String): Boolean {
        val scheme = url.substringBefore(':', "").lowercase()
        return scheme in allowedPinnedSchemes && url.length <= 4096
    }
}
