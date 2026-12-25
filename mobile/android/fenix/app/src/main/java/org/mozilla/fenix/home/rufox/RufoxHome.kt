package org.mozilla.fenix.home.rufox

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.Navigation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.feature.top.sites.TopSite
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.home.bookmarks.Bookmark
import org.mozilla.fenix.home.interactor.HomepageInteractor
import org.mozilla.fenix.home.ui.PrivateBrowsingDescription
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.observePress
import org.mozilla.fenix.utils.rememberPressScale

private const val MAX_FAVORITES = 24
private const val ADD_TILE_KEY = "add"
private const val MAX_SHORTCUTS = 64
private val TileWidth = 76.dp
private val KeyboardBlur = 24.dp
private const val SEARCH_EXTRA_DIM = 0.2f
private const val TILE_PRESSED_SCALE = 0.96f

internal object RufoxHomeFolderBlur {
    var isOpen by mutableStateOf(false)
}

private sealed interface HomeGridEntry {
    val key: String

    data class ShortcutEntry(val site: TopSite, val id: Long) : HomeGridEntry {
        override val key: String = RufoxHomePrefs.shortcutKey(id)
    }

    data class FolderEntry(val folder: RufoxShortcutFolder, val sites: List<TopSite>) : HomeGridEntry {
        override val key: String = RufoxHomePrefs.folderKey(folder.id)
    }
}

private data class ShortcutEdit(val site: TopSite?, val targetFolderId: String? = null)

@Composable
internal fun RufoxHome(interactor: HomepageInteractor, onShown: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember { RufoxHomePrefs.load(context, context.components.settings.preferences) }
    val onWallpaper = RufoxHomePrefs.wallpaperVersion != 0L
    val contentColor = if (onWallpaper) Color.White else MaterialTheme.colorScheme.onSurface

    LaunchedEffect(Unit) { onShown() }

    val favorites by produceState<List<Bookmark>>(initialValue = emptyList(), RufoxHomePrefs.showFavorites) {
        if (!RufoxHomePrefs.showFavorites) {
            value = emptyList()
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            context.components.core.bookmarksStorage.getTree(BookmarkRoot.Mobile.id).getOrNull()
                ?.children.orEmpty()
                .filter { it.type == BookmarkNodeType.ITEM }
                .mapNotNull { node ->
                    val url = node.url?.takeIf { RufoxShortcuts.isWebUrl(it) }
                    url?.let { Bookmark(title = node.title?.takeIf { title -> title.isNotBlank() }, url = it) }
                }
                .take(MAX_FAVORITES)
        }
    }

    val searchActive by context.components.appStore.observeAsComposableState { it.searchState.isSearchActive }
    val blurActive = searchActive || RufoxHomeFolderBlur.isOpen
    val scroll = rememberBottomScrollState()

    BoxWithConstraints(modifier = modifier.fillMaxSize().keyboardBlur(force = blurActive).inert(searchActive)) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            Spacer(Modifier.height(24.dp))

            if (RufoxHomePrefs.showTitle) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium.withShadow(onWallpaper),
                    color = contentColor,
                )
                Spacer(Modifier.height(32.dp))
            }

            if (favorites.isNotEmpty()) {
                SectionHeader(
                    title = stringResource(R.string.rufox_home_favorites),
                    onWallpaper = onWallpaper,
                    contentColor = contentColor,
                ) {
                    TextButton(onClick = interactor::onShowAllBookmarksClicked) {
                        Text(
                            text = stringResource(R.string.rufox_home_all_bookmarks),
                            color = if (onWallpaper) Color.White else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                RufoxTileGrid(items = favorites) { bookmark ->
                    val url = bookmark.url ?: return@RufoxTileGrid
                    RufoxSiteTile(
                        url = url,
                        title = bookmark.title ?: RufoxShortcuts.displayHost(url),
                        onWallpaper = onWallpaper,
                        contentColor = contentColor,
                        onClick = { interactor.onBookmarkClicked(bookmark) },
                    )
                }
                Spacer(Modifier.height(16.dp))
            }

            if (RufoxHomePrefs.showShortcuts) {
                Shortcuts(
                    onWallpaper = onWallpaper,
                    contentColor = contentColor,
                    onOpen = { url -> interactor.onBookmarkClicked(Bookmark(url = url)) },
                )
            }

            BottomActions(interactor = interactor, contentColor = contentColor)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun RufoxPrivateHome(interactor: HomepageInteractor, modifier: Modifier = Modifier) {
    val scroll = rememberBottomScrollState()
    val searchActive by LocalContext.current.components.appStore.observeAsComposableState { it.searchState.isSearchActive }

    BoxWithConstraints(modifier = modifier.fillMaxSize().inert(searchActive)) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            Spacer(Modifier.height(24.dp))
            Image(
                painter = painterResource(iconsR.drawable.mozac_ic_private_mode_circle_fill_72),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
            Spacer(Modifier.height(16.dp))
            PrivateBrowsingDescription(onLearnMoreClick = interactor::onLearnMoreClicked)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalIconButton(onClick = { interactor.onPrivateModeButtonClicked(BrowsingMode.Normal) }) {
                    Icon(
                        painter = painterResource(R.drawable.rufox_ic_incognito_24),
                        contentDescription = stringResource(R.string.content_description_private_browsing),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun rememberBottomScrollState(): ScrollState {
    val scroll = rememberScrollState()
    var scrolledToBottom by remember { mutableStateOf(false) }
    LaunchedEffect(scroll.maxValue) {
        if (!scrolledToBottom && scroll.maxValue in 1 until Int.MAX_VALUE) {
            scroll.scrollTo(scroll.maxValue)
            scrolledToBottom = true
        }
    }
    return scroll
}

internal val LocalRufoxSearchOverWallpaper = staticCompositionLocalOf { false }

@Composable
internal fun rememberRufoxWallpaperActive(): Boolean {
    val context = LocalContext.current
    remember { RufoxHomePrefs.load(context, context.components.settings.preferences) }
    return RufoxHomePrefs.wallpaperVersion != 0L
}

@Composable
internal fun RufoxHomeBackground(searchActive: Boolean, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { RufoxHomePrefs.load(context, context.components.settings.preferences) }
    val version = RufoxHomePrefs.wallpaperVersion
    val screen = LocalConfiguration.current
    val targetWidth = with(LocalDensity.current) { maxOf(screen.screenWidthDp, screen.screenHeightDp).dp.roundToPx() }

    val bitmap by produceState<ImageBitmap?>(initialValue = null, version) {
        value =
            if (version == 0L) {
                null
            } else {
                withContext(Dispatchers.IO) { decode(RufoxHomePrefs.wallpaperFile(context).path, targetWidth) }
            }
    }

    val blurActive = searchActive || RufoxHomeFolderBlur.isOpen
    Box(modifier = Modifier.fillMaxSize().keyboardBlur(force = blurActive)) {
        val image = bitmap
        if (version == 0L || image == null) {
            fallback()
            return@Box
        }
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        val dim = RufoxHomePrefs.wallpaperDim + if (blurActive) SEARCH_EXTRA_DIM else 0f
        RufoxWallpaperScrim(dim)
    }
}

@Composable
internal fun RufoxWallpaperScrim(dim: Float) {
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = (dim + 0.15f).coerceAtMost(1f)),
                        0.5f to Color.Black.copy(alpha = dim),
                        1f to Color.Black.copy(alpha = (dim + 0.2f).coerceAtMost(1f)),
                    )
                )
    )
}

private fun Modifier.inert(active: Boolean): Modifier =
    if (!active) {
        this
    } else {
        clearAndSetSemantics {}.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Modifier.keyboardBlur(force: Boolean = false): Modifier {
    val imeVisible = WindowInsets.isImeVisible
    val radius by animateDpAsState(
        targetValue = if (imeVisible || force) KeyboardBlur else 0.dp,
        animationSpec = RufoxMotion.defaultEffects(),
        label = "keyboardBlur",
    )
    return when {
        radius == 0.dp -> this
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> this.blur(radius)
        else -> this.then(Modifier.background(Color.Black.copy(alpha = 0.35f * (radius / KeyboardBlur))))
    }
}

private fun decode(path: String, targetSide: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetSide) sample *= 2
    return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

@Composable
private fun BottomActions(interactor: HomepageInteractor, contentColor: Color) {
    val view = LocalView.current
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
        IconButton(
            onClick = {
                runCatching {
                    Navigation.findNavController(view).navigate(NavGraphDirections.actionGlobalHomeSettingsFragment())
                }
            },
        ) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_image_24),
                contentDescription = stringResource(R.string.rufox_home_settings),
                tint = contentColor,
            )
        }
        IconButton(onClick = { interactor.onPrivateModeButtonClicked(BrowsingMode.Private) }) {
            Icon(
                painter = painterResource(R.drawable.rufox_ic_incognito_24),
                contentDescription = stringResource(R.string.content_description_private_browsing),
                tint = contentColor,
            )
        }
    }
}

@Composable
private fun Shortcuts(onWallpaper: Boolean, contentColor: Color, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val storage = remember { context.components.core.pinnedSiteStorage }
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<ShortcutEdit?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    val folderOrigins = remember { mutableMapOf<String, Offset>() }
    var renamingFolder by remember { mutableStateOf<RufoxShortcutFolder?>(null) }
    var creatingFolderWithIds by remember { mutableStateOf<List<Long>?>(null) }
    var pickingFolderForSite by remember { mutableStateOf<Pair<TopSite, String?>?>(null) }
    var deletingFolder by remember { mutableStateOf<RufoxShortcutFolder?>(null) }
    val defaultFolderTitle = stringResource(R.string.rufox_home_folder_default_name)

    val loaded by produceState<List<TopSite>?>(initialValue = null, reload) {
        val sites = withContext(Dispatchers.IO) { runCatching { storage.getPinnedSites() }.getOrDefault(emptyList()) }
        RufoxHomePrefs.pruneDeletedShortcuts(sites.mapNotNull { it.id }.toSet())
        value = sites
    }
    val allSites = loaded ?: return
    val folders = RufoxHomePrefs.shortcutFolders
    val gridOrder = RufoxHomePrefs.homeGridOrder

    val sitesById = remember(allSites) { allSites.mapNotNull { s -> s.id?.let { it to s } }.toMap() }
    val entries = remember(allSites, folders, gridOrder) {
        val inFolderIds = folders.flatMap { it.shortcutIds }.toSet()
        val standalone =
            allSites.mapNotNull { site ->
                val id = site.id
                if (id != null && id !in inFolderIds) HomeGridEntry.ShortcutEntry(site, id) else null
            }
        val folderEntries =
            folders.map { folder ->
                HomeGridEntry.FolderEntry(folder, folder.shortcutIds.mapNotNull { sitesById[it] })
            }
        val combined = standalone + folderEntries
        combined.sortedBy { entry -> gridOrder.indexOf(entry.key).takeIf { it >= 0 } ?: Int.MAX_VALUE }
    }

    var arranged by remember(entries) { mutableStateOf(entries) }
    val drag = remember { TileDragState() }
    val canAddMore = allSites.size < MAX_SHORTCUTS

    fun removeFolderAndSites(folder: RufoxShortcutFolder) {
        val idsToRemove = RufoxHomePrefs.deleteFolder(folder.id).toSet()
        if (openFolderId == folder.id) openFolderId = null
        if (idsToRemove.isNotEmpty()) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    allSites.filter { it.id in idsToRemove }.forEach { site ->
                        runCatching { storage.removePinnedSite(site) }
                    }
                }
                reload++
            }
        }
    }

    SectionHeader(
        title = stringResource(R.string.rufox_home_shortcuts),
        onWallpaper = onWallpaper,
        contentColor = contentColor,
    ) {
        if (folders.size < RufoxHomePrefs.MAX_FOLDERS) {
            TextButton(onClick = { creatingFolderWithIds = emptyList() }) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_folder_add_24),
                    contentDescription = null,
                    tint = if (onWallpaper) Color.White else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.rufox_home_folder_new),
                    color = if (onWallpaper) Color.White else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    val tiles: List<HomeGridEntry?> = if (canAddMore) arranged + null else arranged
    RufoxTileGrid(items = tiles, itemKey = { it?.key ?: ADD_TILE_KEY }) { entry ->
        when (entry) {
            null -> {
                RufoxAddTile(
                    onWallpaper = onWallpaper,
                    contentColor = contentColor,
                    onClick = { editing = ShortcutEdit(null) },
                )
            }

            is HomeGridEntry.ShortcutEntry -> {
                val site = entry.site
                val key = entry.key
                var menuOpen by remember(key, site.url) { mutableStateOf(false) }
                Box(modifier = Modifier.draggableTile(key = key, state = drag)) {
                    RufoxSiteTile(
                        url = site.url,
                        title = site.title?.takeIf { it.isNotBlank() } ?: RufoxShortcuts.displayHost(site.url),
                        onWallpaper = onWallpaper,
                        contentColor = contentColor,
                        highlighted = drag.mergeTarget == key,
                        onClick = { onOpen(site.url) },
                        gestures = Modifier.tileGestures(
                            key = key,
                            state = drag,
                            order = { arranged.map { it.key } },
                            canMerge = { draggedKey, targetKey ->
                                draggedKey.startsWith("s:") &&
                                    targetKey != draggedKey &&
                                    (targetKey.startsWith("f:") || folders.size < RufoxHomePrefs.MAX_FOLDERS)
                            },
                            onMove = { from, to ->
                                arranged = arranged.toMutableList().apply { add(to, removeAt(from)) }
                            },
                            onMerge = { draggedKey, targetKey ->
                                val draggedId = draggedKey.removePrefix("s:").toLongOrNull() ?: return@tileGestures
                                if (targetKey.startsWith("f:")) {
                                    RufoxHomePrefs.addShortcutToFolder(targetKey.removePrefix("f:"), draggedId)
                                } else if (targetKey.startsWith("s:")) {
                                    val targetId = targetKey.removePrefix("s:").toLongOrNull() ?: return@tileGestures
                                    val created =
                                        RufoxHomePrefs.createFolder(
                                            title = defaultFolderTitle,
                                            shortcutIds = listOf(targetId, draggedId),
                                            insertAtKey = targetKey,
                                            currentOrderKeys = arranged.map { it.key },
                                        )
                                    if (created != null) {
                                        renamingFolder = created
                                    }
                                }
                            },
                            onDrop = { RufoxHomePrefs.saveHomeGridOrder(arranged.map { it.key }) },
                            onTap = { onOpen(site.url) },
                            onMenu = { menuOpen = true },
                        ),
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.rufox_home_folder_move_to)) },
                            onClick = {
                                menuOpen = false
                                pickingFolderForSite = site to null
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.rufox_home_shortcut_edit)) },
                            onClick = {
                                menuOpen = false
                                editing = ShortcutEdit(site)
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.rufox_home_shortcut_remove),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                scope.launch {
                                    withContext(Dispatchers.IO) { runCatching { storage.removePinnedSite(site) } }
                                    reload++
                                }
                            },
                        )
                    }
                }
            }

            is HomeGridEntry.FolderEntry -> {
                val folder = entry.folder
                val key = entry.key
                var menuOpen by remember(key) { mutableStateOf(false) }
                Box(
                    modifier =
                        Modifier.draggableTile(key = key, state = drag)
                            .onGloballyPositioned { coords ->
                                folderOrigins[folder.id] = coords.boundsInWindow().center
                            },
                ) {
                    RufoxFolderTile(
                        title = folder.title,
                        sites = entry.sites,
                        onWallpaper = onWallpaper,
                        contentColor = contentColor,
                        highlighted = drag.mergeTarget == key,
                        onClick = { openFolderId = folder.id },
                        gestures = Modifier.tileGestures(
                            key = key,
                            state = drag,
                            order = { arranged.map { it.key } },
                            onMove = { from, to ->
                                arranged = arranged.toMutableList().apply { add(to, removeAt(from)) }
                            },
                            onDrop = { RufoxHomePrefs.saveHomeGridOrder(arranged.map { it.key }) },
                            onTap = { openFolderId = folder.id },
                            onMenu = { menuOpen = true },
                        ),
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (canAddMore) {
                            DropdownMenuItem(
                                text = { Text(text = stringResource(R.string.rufox_home_folder_add_shortcut)) },
                                onClick = {
                                    menuOpen = false
                                    editing = ShortcutEdit(site = null, targetFolderId = folder.id)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.rufox_home_folder_rename)) },
                            onClick = {
                                menuOpen = false
                                renamingFolder = folder
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.rufox_home_folder_ungroup)) },
                            onClick = {
                                menuOpen = false
                                RufoxHomePrefs.ungroupFolder(folder.id)
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.rufox_home_folder_delete),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                if (entry.sites.isEmpty()) {
                                    removeFolderAndSites(folder)
                                } else {
                                    deletingFolder = folder
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    openFolderId?.let { folderId ->
        val activeFolder = folders.firstOrNull { it.id == folderId }
        if (activeFolder == null) {
            openFolderId = null
        } else {
            val folderSites = activeFolder.shortcutIds.mapNotNull { sitesById[it] }
            RufoxFolderDialog(
                folder = activeFolder,
                sites = folderSites,
                originCenter = folderOrigins[activeFolder.id],
                canAddMore = canAddMore,
                hasOtherFolders = folders.size > 1,
                onOpenSite = onOpen,
                onAddShortcut = { editing = ShortcutEdit(site = null, targetFolderId = activeFolder.id) },
                onEditShortcut = { site -> editing = ShortcutEdit(site = site) },
                onRemoveShortcut = { site ->
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { storage.removePinnedSite(site) } }
                        reload++
                    }
                },
                onMoveShortcutOut = { site ->
                    site.id?.let { RufoxHomePrefs.removeShortcutFromFolder(activeFolder.id, it) }
                },
                onMoveShortcutToAnotherFolder = { site ->
                    pickingFolderForSite = site to activeFolder.id
                },
                onReorderShortcuts = { ids -> RufoxHomePrefs.reorderFolderShortcuts(activeFolder.id, ids) },
                onRenameFolder = { renamingFolder = activeFolder },
                onUngroupFolder = {
                    openFolderId = null
                    RufoxHomePrefs.ungroupFolder(activeFolder.id)
                },
                onDeleteFolder = {
                    if (folderSites.isEmpty()) {
                        removeFolderAndSites(activeFolder)
                    } else {
                        deletingFolder = activeFolder
                    }
                },
                onDismiss = { openFolderId = null },
            )
        }
    }

    editing?.let { edit ->
        RufoxShortcutDialog(
            initialTitle = edit.site?.title.orEmpty(),
            initialUrl = edit.site?.url.orEmpty(),
            isNew = edit.site == null,
            onSave = { title, url ->
                editing = null
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val site = edit.site
                            if (site == null) {
                                val beforeIds = storage.getPinnedSites().mapNotNull { it.id }.toSet()
                                storage.addPinnedSite(title, url)
                                val folderId = edit.targetFolderId
                                if (folderId != null) {
                                    val after = storage.getPinnedSites()
                                    val added =
                                        after.firstOrNull { it.id != null && it.id !in beforeIds }
                                            ?: after.lastOrNull { it.url == url }
                                    added?.id?.let { newId ->
                                        withContext(Dispatchers.Main) {
                                            RufoxHomePrefs.addShortcutToFolder(folderId, newId)
                                        }
                                    }
                                }
                            } else {
                                storage.updatePinnedSite(site, title, url)
                            }
                        }
                    }
                    reload++
                }
            },
            onDismiss = { editing = null },
        )
    }

    creatingFolderWithIds?.let { initialIds ->
        RufoxFolderNameDialog(
            initialTitle = "",
            isNew = true,
            onSave = { title ->
                creatingFolderWithIds = null
                val created = RufoxHomePrefs.createFolder(title = title, shortcutIds = initialIds)
                if (created != null && initialIds.isEmpty()) {
                    openFolderId = created.id
                }
            },
            onDismiss = { creatingFolderWithIds = null },
        )
    }

    renamingFolder?.let { folder ->
        RufoxFolderNameDialog(
            initialTitle = folder.title,
            isNew = false,
            onSave = { newTitle ->
                renamingFolder = null
                RufoxHomePrefs.renameFolder(folder.id, newTitle)
            },
            onDismiss = { renamingFolder = null },
        )
    }

    pickingFolderForSite?.let { (site, excludeFolderId) ->
        RufoxFolderPickerDialog(
            folders = folders,
            excludeFolderId = excludeFolderId,
            onPickFolder = { target ->
                pickingFolderForSite = null
                site.id?.let { RufoxHomePrefs.addShortcutToFolder(target.id, it) }
            },
            onCreateNewFolder = {
                pickingFolderForSite = null
                val id = site.id
                creatingFolderWithIds = if (id != null) listOf(id) else emptyList()
            },
            onDismiss = { pickingFolderForSite = null },
        )
    }

    deletingFolder?.let { folder ->
        RufoxFolderDeleteConfirmDialog(
            folderTitle = folder.title,
            onConfirm = {
                deletingFolder = null
                removeFolderAndSites(folder)
            },
            onDismiss = { deletingFolder = null },
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    onWallpaper: Boolean,
    contentColor: Color,
    action: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            style = MaterialTheme.typography.titleSmall.withShadow(onWallpaper),
            color = contentColor,
        )
        action()
    }
}

@Composable
internal fun <T> RufoxTileGrid(items: List<T>, itemKey: (T) -> Any? = { it }, tile: @Composable (T) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val columns = (maxWidth / TileWidth).toInt().coerceIn(3, 8)
        Layout(
            content = {
                items.forEach { item ->
                    key(itemKey(item)) { tile(item) }
                }
            },
        ) { measurables, constraints ->
            val cellWidth = constraints.maxWidth / columns
            val placeables = measurables.map { it.measure(Constraints(maxWidth = cellWidth)) }
            val rows = placeables.chunked(columns)
            val rowHeights = rows.map { row -> row.maxOf { it.height } }
            layout(constraints.maxWidth, rowHeights.sum()) {
                var y = 0
                rows.forEachIndexed { rowIndex, row ->
                    row.forEachIndexed { column, placeable ->
                        placeable.place(column * cellWidth + (cellWidth - placeable.width) / 2, y)
                    }
                    y += rowHeights[rowIndex]
                }
            }
        }
    }
}

@Composable
internal fun RufoxSiteTile(
    url: String,
    title: String,
    onWallpaper: Boolean,
    contentColor: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestures: Modifier? = null,
) {
    TileFrame(
        title = title,
        onWallpaper = onWallpaper,
        contentColor = contentColor,
        highlighted = highlighted,
        onClick = onClick,
        onLongClick = onLongClick,
        gestures = gestures,
    ) {
        Favicon(url = url, size = 28.dp)
    }
}

@Composable
private fun RufoxFolderTile(
    title: String,
    sites: List<TopSite>,
    onWallpaper: Boolean,
    contentColor: Color,
    highlighted: Boolean,
    onClick: () -> Unit,
    gestures: Modifier? = null,
) {
    TileFrame(
        title = title,
        onWallpaper = onWallpaper,
        contentColor = contentColor,
        highlighted = highlighted,
        onClick = onClick,
        gestures = gestures,
    ) {
        if (sites.isEmpty()) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        } else {
            val preview = sites.take(4)
            Column(
                modifier = Modifier.padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FolderMiniIcon(preview.getOrNull(0)?.url)
                    FolderMiniIcon(preview.getOrNull(1)?.url)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FolderMiniIcon(preview.getOrNull(2)?.url)
                    FolderMiniIcon(preview.getOrNull(3)?.url)
                }
            }
        }
    }
}

@Composable
private fun FolderMiniIcon(url: String?) {
    Box(
        modifier = Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            Favicon(url = url, size = 18.dp)
        } else {
            Box(
                modifier =
                    Modifier.size(18.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f),
                            RoundedCornerShape(5.dp),
                        ),
            )
        }
    }
}

@Composable
internal fun RufoxAddTile(onWallpaper: Boolean, contentColor: Color, onClick: () -> Unit) {
    TileFrame(
        title = stringResource(R.string.rufox_home_shortcut_add),
        onWallpaper = onWallpaper,
        contentColor = contentColor,
        onClick = onClick,
    ) {
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TileFrame(
    title: String,
    onWallpaper: Boolean,
    contentColor: Color,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestures: Modifier? = null,
    iconSize: Dp = 52.dp,
    icon: @Composable () -> Unit,
) {
    val pressed = remember { mutableStateOf(false) }
    val scale by rememberPressScale(pressed.value, pressedScale = TILE_PRESSED_SCALE)
    val corner by animateDpAsState(if (pressed.value) 22.dp else 16.dp, RufoxMotion.fastSpatial(), label = "tileCorner")
    val shape = RoundedCornerShape(corner)
    Column(
        modifier =
            Modifier
                .width(TileWidth)
                .clip(RoundedCornerShape(12.dp))
                .observePress(pressed)
                .then(gestures ?: Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick))
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (onWallpaper) 0.92f else 1f),
                        shape,
                    )
                    .then(
                        if (highlighted) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                        } else {
                            Modifier
                        }
                    ),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            style = MaterialTheme.typography.labelSmall.withShadow(onWallpaper),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun TextStyle.withShadow(enabled: Boolean): TextStyle =
    if (enabled) copy(shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else this
