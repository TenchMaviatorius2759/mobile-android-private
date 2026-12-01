/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.rufox

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.browser.state.search.SearchEngine
import mozilla.components.browser.state.state.searchEngines
import mozilla.components.browser.state.state.selectedOrDefaultSearchEngine
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.lib.state.ext.observeAsComposableState
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.compose.Favicon
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.home.bookmarks.Bookmark
import org.mozilla.fenix.home.interactor.HomepageInteractor
import mozilla.components.ui.icons.R as iconsR

private const val MAX_FAVORITES = 24
private val TileWidth = 76.dp

/**
 * The Rufox home page: a search field with the engine picker, favourites from the top level of
 * mobile bookmarks and, optionally, Bing's photo of the day. Shown only in normal browsing.
 *
 * @param interactor Handles search, opening bookmarks and the private mode switch.
 * @param onShown Called once after the first frame, for startup timing.
 * @param modifier The [Modifier] applied to the page.
 */
@Composable
internal fun RufoxHome(interactor: HomepageInteractor, onShown: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val inPreview = LocalInspectionMode.current
    val prefs = remember { context.components.settings.preferences }
    remember { RufoxBingWallpaper.load(context, prefs) }

    val photo = RufoxBingWallpaper.photo.takeIf { RufoxBingWallpaper.enabled }
    val onPhoto = photo != null
    val contentColor = if (onPhoto) Color.White else MaterialTheme.colorScheme.onSurface

    LaunchedEffect(Unit) { onShown() }

    LaunchedEffect(RufoxBingWallpaper.enabled) {
        if (!inPreview) RufoxBingWallpaper.refreshIfStale(context, prefs, context.components.core.client)
    }

    val favorites by produceState<List<Bookmark>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            context.components.core.bookmarksStorage.getTree(BookmarkRoot.Mobile.id).getOrNull()
                ?.children.orEmpty()
                .filter { it.type == BookmarkNodeType.ITEM }
                .mapNotNull { node ->
                    val url = node.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    url?.let { Bookmark(title = node.title?.takeIf { title -> title.isNotBlank() }, url = it) }
                }
                .take(MAX_FAVORITES)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopActions(interactor = interactor, contentColor = contentColor)

            Spacer(Modifier.height(if (LocalConfiguration.current.screenHeightDp > 640) 72.dp else 24.dp))

            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium.withShadow(onPhoto),
                color = contentColor,
            )

            Spacer(Modifier.height(24.dp))

            SearchField(onPhoto = onPhoto, onSearch = interactor::onNavigateSearch)

            Spacer(Modifier.height(32.dp))

            Favorites(
                favorites = favorites,
                onPhoto = onPhoto,
                contentColor = contentColor,
                onOpen = interactor::onBookmarkClicked,
                onShowAll = interactor::onShowAllBookmarksClicked,
            )

            Spacer(Modifier.weight(1f))

            if (photo != null && photo.caption.isNotEmpty()) {
                Text(
                    text = photo.caption,
                    modifier =
                        Modifier
                            .padding(16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = photo.link != null) {
                                photo.link?.let { interactor.onBookmarkClicked(Bookmark(url = it)) }
                            }
                            .padding(4.dp),
                    style = MaterialTheme.typography.labelSmall.withShadow(true),
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Bing's photo with a dark gradient so text on top stays readable. While the photo is turned off
 * or not downloaded yet, [fallback] is drawn instead.
 *
 * @param fallback The regular wallpaper.
 */
@Composable
internal fun RufoxHomeBackground(fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { RufoxBingWallpaper.load(context, context.components.settings.preferences) }
    val photo = RufoxBingWallpaper.photo.takeIf { RufoxBingWallpaper.enabled }
    val screenWidth = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    val bitmap by produceState<ImageBitmap?>(initialValue = null, photo?.version) {
        value = photo?.let { withContext(Dispatchers.IO) { decode(it, screenWidth) } }
    }
    val image = bitmap
    if (photo == null || image == null) {
        fallback()
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.4f to Color.Black.copy(alpha = 0.15f),
                            1f to Color.Black.copy(alpha = 0.55f),
                        ),
                    ),
        )
    }
}

private fun decode(photo: RufoxBingWallpaper.Photo, targetWidth: Int): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(photo.file.path, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(photo.file.path, options)?.asImageBitmap()
}

@Composable
private fun TopActions(interactor: HomepageInteractor, contentColor: Color) {
    val prefs = LocalContext.current.components.settings.preferences
    var menuOpen by remember { mutableStateOf(false) }

    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_image_24),
                    contentDescription = stringResource(R.string.rufox_home_background),
                    tint = contentColor,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.rufox_home_bing)) },
                    onClick = { RufoxBingWallpaper.setEnabled(prefs, !RufoxBingWallpaper.enabled) },
                    trailingIcon = { Switch(checked = RufoxBingWallpaper.enabled, onCheckedChange = null) },
                )
            }
        }
        IconButton(onClick = { interactor.onPrivateModeButtonClicked(BrowsingMode.Private) }) {
            Icon(
                painter = painterResource(iconsR.drawable.mozac_ic_private_mode_24),
                contentDescription = stringResource(R.string.content_description_private_browsing),
                tint = contentColor,
            )
        }
    }
}

@Composable
private fun SearchField(onPhoto: Boolean, onSearch: () -> Unit) {
    val store = LocalContext.current.components.core.store
    val search by store.observeAsComposableState { it.search }
    val selected = search.selectedOrDefaultSearchEngine
    var pickerOpen by remember { mutableStateOf(false) }
    val searchUseCases = LocalContext.current.components.useCases.searchUseCases
    val background =
        if (onPhoto) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }

    Row(
        modifier =
            Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(background),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(28.dp))
                        .clickable(role = Role.Button) { pickerOpen = true }
                        .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EngineIcon(selected)
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_chevron_down_16),
                    contentDescription = stringResource(R.string.rufox_home_choose_engine),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            DropdownMenu(expanded = pickerOpen, onDismissRequest = { pickerOpen = false }) {
                search.searchEngines.forEach { engine ->
                    DropdownMenuItem(
                        text = { Text(text = engine.name) },
                        leadingIcon = { EngineIcon(engine) },
                        trailingIcon =
                            if (engine.id == selected?.id) {
                                {
                                    Icon(
                                        painter = painterResource(iconsR.drawable.mozac_ic_checkmark_24),
                                        contentDescription = null,
                                    )
                                }
                            } else {
                                null
                            },
                        onClick = {
                            pickerOpen = false
                            searchUseCases.selectSearchEngine(engine)
                        },
                    )
                }
            }
        }
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(onClick = onSearch)
                    .padding(start = 8.dp, end = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = stringResource(R.string.rufox_home_search_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EngineIcon(engine: SearchEngine?) {
    val icon = engine?.icon
    if (icon != null) {
        Image(
            bitmap = remember(icon) { icon.asImageBitmap() },
            contentDescription = engine.name,
            modifier = Modifier.size(24.dp).clip(CircleShape),
        )
    } else {
        Icon(
            painter = painterResource(iconsR.drawable.mozac_ic_search_24),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun Favorites(
    favorites: List<Bookmark>?,
    onPhoto: Boolean,
    contentColor: Color,
    onOpen: (Bookmark) -> Unit,
    onShowAll: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.rufox_home_favorites),
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.titleSmall.withShadow(onPhoto),
                color = contentColor,
            )
            TextButton(onClick = onShowAll) {
                Text(
                    text = stringResource(R.string.rufox_home_all_bookmarks),
                    color = if (onPhoto) Color.White else MaterialTheme.colorScheme.primary,
                )
            }
        }

        when {
            favorites == null -> Unit
            favorites.isEmpty() ->
                Text(
                    text = stringResource(R.string.rufox_home_favorites_empty),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp),
                    style = MaterialTheme.typography.bodyMedium.withShadow(onPhoto),
                    color = if (onPhoto) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            else -> FavoritesGrid(favorites, onPhoto, contentColor, onOpen)
        }
    }
}

@Composable
private fun FavoritesGrid(
    favorites: List<Bookmark>,
    onPhoto: Boolean,
    contentColor: Color,
    onOpen: (Bookmark) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = (maxWidth / TileWidth).toInt().coerceIn(3, 8)
        Column {
            favorites.chunked(columns).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { bookmark -> FavoriteTile(bookmark, onPhoto, contentColor, onOpen) }
                    repeat(columns - row.size) { Spacer(Modifier.width(TileWidth)) }
                }
            }
        }
    }
}

@Composable
private fun FavoriteTile(bookmark: Bookmark, onPhoto: Boolean, contentColor: Color, onOpen: (Bookmark) -> Unit) {
    val url = bookmark.url ?: return
    val title = bookmark.title ?: url.removePrefix("https://").removePrefix("http://").removePrefix("www.")
    Column(
        modifier =
            Modifier
                .width(TileWidth)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onOpen(bookmark) }
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(52.dp)
                    .background(
                        if (onPhoto) {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        RoundedCornerShape(16.dp),
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Favicon(url = url, size = 28.dp)
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
            style = MaterialTheme.typography.labelSmall.withShadow(onPhoto),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun TextStyle.withShadow(enabled: Boolean): TextStyle =
    if (enabled) copy(shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 6f)) else this
