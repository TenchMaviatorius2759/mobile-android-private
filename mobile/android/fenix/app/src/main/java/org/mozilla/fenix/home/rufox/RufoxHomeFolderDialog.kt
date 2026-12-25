package org.mozilla.fenix.home.rufox

import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import mozilla.components.feature.top.sites.TopSite
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxListShape

private const val FOLDER_MIN_SCALE = 0.78f
private const val FOLDER_ORIGIN_TRAVEL = 0.52f
private const val FOLDER_SCRIM_ALPHA = 0.34f

@Composable
internal fun RufoxFolderNameDialog(
    initialTitle: String,
    isNew: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isNew) R.string.rufox_home_folder_new else R.string.rufox_home_folder_rename_title,
                ),
            )
        },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(RufoxHomePrefs.MAX_FOLDER_TITLE) },
                label = { Text(text = stringResource(R.string.rufox_home_folder_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            val clean = title.trim().take(RufoxHomePrefs.MAX_FOLDER_TITLE)
                            if (clean.isNotEmpty()) onSave(clean)
                        },
                    ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val clean = title.trim().take(RufoxHomePrefs.MAX_FOLDER_TITLE)
                    if (clean.isNotEmpty()) onSave(clean)
                },
                enabled = title.isNotBlank(),
            ) {
                Text(text = stringResource(R.string.rufox_home_shortcut_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}

@Composable
internal fun RufoxFolderPickerDialog(
    folders: List<RufoxShortcutFolder>,
    excludeFolderId: String? = null,
    onPickFolder: (RufoxShortcutFolder) -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = remember(folders, excludeFolderId) {
        folders.filterNot { it.id == excludeFolderId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_home_folder_pick_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val totalRows = candidates.size + 1
                candidates.forEachIndexed { index, folder ->
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .clip(rufoxListShape(index, totalRows))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .clickable { onPickFolder(folder) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = folder.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = folder.shortcutIds.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(rufoxListShape(candidates.size, totalRows))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(onClick = onCreateNewFolder)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_folder_add_24),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.rufox_home_folder_new),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}

@Composable
internal fun RufoxFolderDeleteConfirmDialog(
    folderTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.rufox_home_folder_delete_title, folderTitle)) },
        text = { Text(text = stringResource(R.string.rufox_home_folder_delete_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.rufox_home_shortcut_remove),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rufox_containers_cancel))
            }
        },
    )
}

@Composable
internal fun RufoxFolderDialog(
    folder: RufoxShortcutFolder,
    sites: List<TopSite>,
    originCenter: Offset? = null,
    canAddMore: Boolean,
    hasOtherFolders: Boolean,
    onOpenSite: (String) -> Unit,
    onAddShortcut: () -> Unit,
    onEditShortcut: (TopSite) -> Unit,
    onRemoveShortcut: (TopSite) -> Unit,
    onMoveShortcutOut: (TopSite) -> Unit,
    onMoveShortcutToAnotherFolder: (TopSite) -> Unit,
    onReorderShortcuts: (List<Long>) -> Unit,
    onRenameFolder: () -> Unit,
    onUngroupFolder: () -> Unit,
    onDeleteFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    var arranged by remember(folder.id, sites) { mutableStateOf(sites) }
    val drag = remember(folder.id) { TileDragState() }
    var headerMenuOpen by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val progress = remember(folder.id) { Animatable(0f) }
    var closing by remember(folder.id) { mutableStateOf(false) }
    var cardCenter by remember(folder.id) { mutableStateOf<Offset?>(null) }

    LaunchedEffect(folder.id) {
        RufoxHomeFolderBlur.isOpen = true
        progress.animateTo(1f, animationSpec = RufoxMotion.sheetSpatial())
    }

    DisposableEffect(folder.id) {
        onDispose {
            RufoxHomeFolderBlur.isOpen = false
        }
    }

    fun requestClose(afterClose: () -> Unit = onDismiss) {
        if (closing) return
        closing = true
        RufoxHomeFolderBlur.isOpen = false
        scope.launch {
            progress.animateTo(0f, animationSpec = RufoxMotion.exitEffects())
            afterClose()
        }
    }

    Dialog(
        onDismissRequest = { requestClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                win.setDimAmount(0f)
                win.setWindowAnimations(0)
            }
        }

        val p = progress.value.coerceIn(0f, 1f)
        val scrimInteraction = remember { MutableInteractionSource() }
        val cardInteraction = remember { MutableInteractionSource() }

        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = FOLDER_SCRIM_ALPHA * p))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = { requestClose() },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .onGloballyPositioned { coords ->
                            cardCenter = coords.boundsInWindow().center
                        },
            ) {
                Surface(
                    modifier =
                        Modifier.fillMaxWidth()
                            .graphicsLayer {
                                val scale = FOLDER_MIN_SCALE + (1f - FOLDER_MIN_SCALE) * p
                                scaleX = scale
                                scaleY = scale
                                alpha = (p / 0.45f).coerceIn(0f, 1f)
                                val origin = originCenter
                                val target = cardCenter
                                if (origin != null && target != null) {
                                    val travel = FOLDER_ORIGIN_TRAVEL * (1f - p)
                                    translationX = (origin.x - target.x) * travel
                                    translationY = (origin.y - target.y) * travel
                                }
                            }
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = null,
                                onClick = {},
                            ),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    tonalElevation = 6.dp,
                    shadowElevation = 12.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 20.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(iconsR.drawable.mozac_ic_folder_24),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = folder.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onRenameFolder) {
                                Icon(
                                    painter = painterResource(iconsR.drawable.mozac_ic_edit_24),
                                    contentDescription = stringResource(R.string.rufox_home_folder_rename),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box {
                                IconButton(onClick = { headerMenuOpen = true }) {
                                    Icon(
                                        painter = painterResource(iconsR.drawable.mozac_ic_more_vertical_round_24),
                                        contentDescription = stringResource(R.string.rufox_bookmarks_more_options),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                DropdownMenu(
                                    expanded = headerMenuOpen,
                                    onDismissRequest = { headerMenuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(text = stringResource(R.string.rufox_home_folder_ungroup)) },
                                        onClick = {
                                            headerMenuOpen = false
                                            requestClose { onUngroupFolder() }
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
                                            headerMenuOpen = false
                                            onDeleteFolder()
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Column(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(max = 380.dp)
                                    .verticalScroll(rememberScrollState()),
                        ) {
                            if (arranged.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.rufox_home_folder_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                                )
                            }

                            val tiles: List<TopSite?> = if (canAddMore) arranged + null else arranged
                            RufoxTileGrid(
                                items = tiles,
                                itemKey = { it?.id?.let(RufoxHomePrefs::shortcutKey) ?: "add" },
                            ) { site ->
                                if (site == null) {
                                    RufoxAddTile(
                                        onWallpaper = false,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        onClick = onAddShortcut,
                                    )
                                } else {
                                    val siteId = site.id ?: return@RufoxTileGrid
                                    val key = RufoxHomePrefs.shortcutKey(siteId)
                                    var menuOpen by remember(site.id, site.url) { mutableStateOf(false) }
                                    Box(modifier = Modifier.draggableTile(key = key, state = drag)) {
                                        RufoxSiteTile(
                                            url = site.url,
                                            title =
                                                site.title?.takeIf { it.isNotBlank() }
                                                    ?: RufoxShortcuts.displayHost(site.url),
                                            onWallpaper = false,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            highlighted = false,
                                            onClick = {
                                                RufoxHomeFolderBlur.isOpen = false
                                                onDismiss()
                                                onOpenSite(site.url)
                                            },
                                            gestures = Modifier.tileGestures(
                                                key = key,
                                                state = drag,
                                                order = {
                                                    arranged.mapNotNull { it.id?.let(RufoxHomePrefs::shortcutKey) }
                                                },
                                                onMove = { from, to ->
                                                    arranged =
                                                        arranged.toMutableList().apply { add(to, removeAt(from)) }
                                                },
                                                onDrop = { onReorderShortcuts(arranged.mapNotNull { it.id }) },
                                                onTap = {
                                                    RufoxHomeFolderBlur.isOpen = false
                                                    onDismiss()
                                                    onOpenSite(site.url)
                                                },
                                                onMenu = { menuOpen = true },
                                            ),
                                        )
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(text = stringResource(R.string.rufox_home_shortcut_edit))
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    onEditShortcut(site)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(text = stringResource(R.string.rufox_home_folder_move_out))
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    onMoveShortcutOut(site)
                                                },
                                            )
                                            if (hasOtherFolders) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            text =
                                                                stringResource(R.string.rufox_home_folder_move_to),
                                                        )
                                                    },
                                                    onClick = {
                                                        menuOpen = false
                                                        onMoveShortcutToAnotherFolder(site)
                                                    },
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = stringResource(R.string.rufox_home_shortcut_remove),
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    onRemoveShortcut(site)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
