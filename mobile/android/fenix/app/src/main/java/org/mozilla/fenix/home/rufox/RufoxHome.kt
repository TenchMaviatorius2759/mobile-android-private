/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.home.bookmarks.Bookmark
import org.mozilla.fenix.home.interactor.HomepageInteractor
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.FilledTonalIconButton
import org.mozilla.fenix.home.ui.PrivateBrowsingDescription
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.key
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.observePress
import org.mozilla.fenix.utils.rememberPressScale

private const val MAX_FAVORITES = 24
private const val ADD_TILE_KEY = "add"
private const val MAX_SHORTCUTS = 16
private val TileWidth = 76.dp
private val KeyboardBlur = 24.dp
private const val SEARCH_EXTRA_DIM = 0.2f

/**
 * The Rufox home page: shortcuts the user adds, favourites from the top level of mobile
 * bookmarks and an optional wallpaper. Search is the address bar at the bottom. Shown only in
 * normal browsing.
 *
 * @param interactor Handles opening sites, bookmarks and the private mode switch.
 * @param onShown Called once after the first frame, for startup timing.
 * @param modifier The [Modifier] applied to the page.
 */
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

    // Everything sits at the bottom, next to the toolbar, so it can be reached with one hand.
    val scroll = rememberBottomScrollState()

    BoxWithConstraints(modifier = modifier.fillMaxSize().keyboardBlur(force = searchActive).inert(searchActive)) {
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
                TileGrid(items = favorites) { bookmark ->
                    val url = bookmark.url ?: return@TileGrid
                    Tile(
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

/**
 * Rufox: the private home page. Like the normal one, everything sits at the bottom next to the
 * toolbar, including the incognito button that leaves private mode.
 */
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
                // Filled, because private mode is on: tapping it turns it off.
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

/** A scroll state that starts at the bottom once the content has been measured. */
@Composable
private fun rememberBottomScrollState(): ScrollState {
    val scroll = rememberScrollState()
    var scrolledToBottom by remember { mutableStateOf(false) }
    LaunchedEffect(scroll.maxValue) {
        // maxValue is Int.MAX_VALUE until the column has been measured.
        if (!scrolledToBottom && scroll.maxValue in 1 until Int.MAX_VALUE) {
            scroll.scrollTo(scroll.maxValue)
            scrolledToBottom = true
        }
    }
    return scroll
}

/**
 * True on the home page while the user's wallpaper is shown: the search suggestions then use a
 * translucent background, so the blurred wallpaper stays visible behind them.
 */
internal val LocalRufoxSearchOverWallpaper = staticCompositionLocalOf { false }

/** Whether the user has set a wallpaper for the home page. */
@Composable
internal fun rememberRufoxWallpaperActive(): Boolean {
    val context = LocalContext.current
    remember { RufoxHomePrefs.load(context, context.components.settings.preferences) }
    return RufoxHomePrefs.wallpaperVersion != 0L
}

/**
 * The user's wallpaper, darkened so text on top stays readable, and blurred while searching or
 * while the keyboard is open. Without a wallpaper [fallback] is drawn instead.
 *
 * @param searchActive Whether the address bar is being edited.
 * @param fallback The regular background.
 */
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

    Box(modifier = Modifier.fillMaxSize().keyboardBlur(force = searchActive)) {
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
        val dim = RufoxHomePrefs.wallpaperDim + if (searchActive) SEARCH_EXTRA_DIM else 0f
        RufoxWallpaperScrim(dim)
    }
}

/** Draw the same wallpaper dimming on Home and in its settings preview. */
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

/**
 * While [active], the content under the search overlay ignores touches and is hidden from screen
 * readers: the blurred shortcuts and buttons are only a background then.
 */
private fun Modifier.inert(active: Boolean): Modifier =
    if (!active) {
        this
    } else {
        clearAndSetSemantics {}.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // The initial pass reaches this parent before its children, so they never see it.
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
        label = "keyboardBlur",
    )
    return when {
        radius == 0.dp -> this
        // RenderEffect blur exists only on Android 12+; older versions just fade the page.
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

    val loaded by produceState<List<TopSite>?>(initialValue = null, reload) {
        val sites = withContext(Dispatchers.IO) { runCatching { storage.getPinnedSites() }.getOrDefault(emptyList()) }
        val order = RufoxHomePrefs.shortcutOrder()
        // Arranged ones first, in the user's order; new ones after them, as storage returns them.
        value = sites.sortedBy { site -> site.id?.let { order.indexOf(it) }?.takeIf { it >= 0 } ?: Int.MAX_VALUE }
    }
    val list = loaded ?: return

    // The order shown while a tile is being dragged; saved when it's dropped.
    var arranged by remember(list) { mutableStateOf(list) }
    val drag = remember { TileDragState() }

    SectionHeader(
        title = stringResource(R.string.rufox_home_shortcuts),
        onWallpaper = onWallpaper,
        contentColor = contentColor,
    )

    val tiles: List<TopSite?> = if (arranged.size < MAX_SHORTCUTS) arranged + null else arranged
    TileGrid(items = tiles, itemKey = { it?.id ?: ADD_TILE_KEY }) { site ->
        if (site == null) {
            AddTile(onWallpaper = onWallpaper, contentColor = contentColor, onClick = { editing = ShortcutEdit(null) })
        } else {
            val key = site.id ?: return@TileGrid
            var menuOpen by remember(site.id, site.url) { mutableStateOf(false) }
            Box(modifier = Modifier.draggableTile(key = key, state = drag)) {
                Tile(
                    url = site.url,
                    title = site.title?.takeIf { it.isNotBlank() } ?: RufoxShortcuts.displayHost(site.url),
                    onWallpaper = onWallpaper,
                    contentColor = contentColor,
                    onClick = { onOpen(site.url) },
                    // Long press and release opens the menu; long press and move drags the tile.
                    gestures = Modifier.tileGestures(
                        key = key,
                        state = drag,
                        order = { arranged.mapNotNull { it.id } },
                        onMove = { from, to -> arranged = arranged.toMutableList().apply { add(to, removeAt(from)) } },
                        onDrop = { RufoxHomePrefs.saveShortcutOrder(arranged.mapNotNull { it.id }) },
                        onTap = { onOpen(site.url) },
                        onMenu = { menuOpen = true },
                    ),
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.rufox_home_shortcut_edit)) },
                        onClick = {
                            menuOpen = false
                            editing = ShortcutEdit(site)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.rufox_home_shortcut_remove)) },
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
                                storage.addPinnedSite(title, url)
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
}

private data class ShortcutEdit(val site: TopSite?)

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
private fun <T> TileGrid(items: List<T>, itemKey: (T) -> Any? = { it }, tile: @Composable (T) -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val columns = (maxWidth / TileWidth).toInt().coerceIn(3, 8)
        // One parent for all tiles, each keyed by its item: a dragged tile keeps its identity (and
        // its gesture) when it moves to another row, and is drawn over every other tile.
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
private fun Tile(
    url: String,
    title: String,
    onWallpaper: Boolean,
    contentColor: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestures: Modifier? = null,
) {
    TileFrame(
        title = title,
        onWallpaper = onWallpaper,
        contentColor = contentColor,
        onClick = onClick,
        onLongClick = onLongClick,
        gestures = gestures,
    ) {
        Favicon(url = url, size = 28.dp)
    }
}

@Composable
private fun AddTile(onWallpaper: Boolean, contentColor: Color, onClick: () -> Unit) {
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
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    gestures: Modifier? = null,
    iconSize: Dp = 52.dp,
    icon: @Composable () -> Unit,
) {
    val pressed = remember { mutableStateOf(false) }
    val scale by rememberPressScale(pressed.value, pressedScale = TILE_PRESSED_SCALE)
    val corner by animateDpAsState(if (pressed.value) 26.dp else 16.dp, RufoxMotion.fastSpatial(), label = "tileCorner")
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
                        RoundedCornerShape(corner),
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

private const val TILE_PRESSED_SCALE = 0.9f

private fun TextStyle.withShadow(enabled: Boolean): TextStyle =
    if (enabled) copy(shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else this
