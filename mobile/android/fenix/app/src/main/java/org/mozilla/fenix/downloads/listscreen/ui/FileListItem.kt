package org.mozilla.fenix.downloads.listscreen.ui

import androidx.annotation.FloatRange
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.button.IconButton
import mozilla.components.compose.base.menu.DropdownMenu
import mozilla.components.compose.base.menu.MenuItem
import mozilla.components.compose.base.modifier.thenConditional
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.base.theme.ThemedValue
import mozilla.components.compose.base.theme.ThemedValueProvider
import mozilla.components.feature.media.R as mediaR
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.compose.SwipeToDismissBackground
import org.mozilla.fenix.compose.rememberSwipeToDismissBoxState
import org.mozilla.fenix.compose.swipeToDismissFade
import org.mozilla.fenix.downloads.listscreen.DownloadsListTestTag
import org.mozilla.fenix.downloads.listscreen.store.FileItem
import org.mozilla.fenix.downloads.listscreen.store.TimeCategory
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.RufoxMotion

@Composable
@Suppress("LongParameterList")
internal fun FileListItem(
    fileItem: FileItem,
    isSelected: Boolean,
    areAfterListItemIconsVisible: Boolean,
    swipingEnabled: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPauseClick: (id: String) -> Unit,
    onResumeClick: (id: String) -> Unit,
    onRetryClick: (id: String) -> Unit,
    onDeleteClick: (FileItem, Boolean) -> Unit,
    onShareUrlClick: (FileItem) -> Unit,
    onShareFileClick: (FileItem) -> Unit,
    onRenameFileClick: (FileItem) -> Unit,
) {
    val swipeToDismissBoxState = rememberSwipeToDismissBoxState(id = fileItem.id)
    val currentFileItem by rememberUpdatedState(fileItem)
    val currentOnDeleteClick by rememberUpdatedState(onDeleteClick)
    val onDismiss =
        remember<(SwipeToDismissBoxValue) -> Unit> {
            {
                currentOnDeleteClick(currentFileItem, true)
            }
        }

    SwipeToDismissBox(
        modifier = modifier.clip(shape),
        state = swipeToDismissBoxState,
        backgroundContent = {
            SwipeToDismissBackground(swipeToDismissBoxState)
        },
        gesturesEnabled = swipingEnabled,
        onDismiss = onDismiss,
    ) {
        FileListItemMainContent(
            fileItem = fileItem,
            isSelected = isSelected,
            areAfterListItemIconsVisible = areAfterListItemIconsVisible,
            swipeToDismissBoxState = swipeToDismissBoxState,
            shape = shape,
            onClick = onClick,
            onLongClick = onLongClick,
            onPauseClick = onPauseClick,
            onResumeClick = onResumeClick,
            onRetryClick = onRetryClick,
            onDeleteClick = onDeleteClick,
            onShareUrlClick = onShareUrlClick,
            onShareFileClick = onShareFileClick,
            onRenameFileClick = onRenameFileClick,
        )
    }
}

@Composable
@Suppress("LongParameterList")
private fun FileListItemMainContent(
    fileItem: FileItem,
    isSelected: Boolean,
    areAfterListItemIconsVisible: Boolean,
    swipeToDismissBoxState: SwipeToDismissBoxState,
    shape: Shape,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onPauseClick: (id: String) -> Unit,
    onResumeClick: (id: String) -> Unit,
    onRetryClick: (id: String) -> Unit,
    onDeleteClick: (FileItem, Boolean) -> Unit,
    onShareUrlClick: (FileItem) -> Unit,
    onShareFileClick: (FileItem) -> Unit,
    onRenameFileClick: (FileItem) -> Unit,
) {
    val isFailed = fileItem.status == FileItem.Status.Failed
    val colors = MaterialTheme.colorScheme
    val cardColor by animateColorAsState(
        targetValue = if (isSelected) colors.secondaryContainer else colors.surfaceContainerHigh,
        animationSpec = RufoxMotion.fastEffects(),
        label = "downloadCardColor",
    )
    val iconContainerColor =
        when {
            isSelected -> colors.primary
            isFailed -> colors.errorContainer
            else -> colors.secondaryContainer
        }
    val iconTint =
        when {
            isSelected -> colors.onPrimary
            isFailed -> colors.onErrorContainer
            else -> colors.onSecondaryContainer
        }
    val descriptionColor =
        when {
            isFailed -> colors.error
            isSelected -> colors.onSecondaryContainer.copy(alpha = 0.8f)
            else -> colors.onSurfaceVariant
        }

    Surface(
        modifier =
            Modifier.fillMaxWidth()
                .swipeToDismissFade(swipeToDismissBoxState)
                .selectableListItemProgressSemantics(status = fileItem.status),
        shape = shape,
        color = cardColor,
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .thenConditional(
                        Modifier.combinedClickable(
                            onClick = { onClick?.invoke() },
                            onLongClick = { onLongClick?.invoke() },
                        )
                    ) {
                        onClick != null || onLongClick != null
                    }
                    .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.size(40.dp)
                            .clip(if (isSelected) CircleShape else RoundedCornerShape(14.dp))
                            .background(iconContainerColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter =
                            painterResource(
                                when {
                                    isSelected -> iconsR.drawable.mozac_ic_checkmark_24
                                    isFailed -> iconsR.drawable.mozac_ic_critical_24
                                    else -> fileItem.icon
                                },
                            ),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    M3Text(
                        text = fileItem.fileName ?: fileItem.url,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    if (fileItem.description.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        M3Text(
                            text = fileItem.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = descriptionColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (areAfterListItemIconsVisible) {
                    AfterListItemAction(
                        fileItem = fileItem,
                        onPauseClick = onPauseClick,
                        onResumeClick = onResumeClick,
                        onRetryClick = onRetryClick,
                        onDeleteClick = onDeleteClick,
                        onShareUrlClick = onShareUrlClick,
                        onShareFileClick = onShareFileClick,
                        onRenameFileClick = onRenameFileClick,
                    )
                }
            }

            FileListItemProgressIndicator(status = fileItem.status)
        }
    }
}

@Composable
private fun FileListItemProgressIndicator(status: FileItem.Status) {
    when (status) {
        FileItem.Status.Initiated -> {
            DownloadProgressIndicator(progress = null)
        }

        is FileItem.Status.Downloading -> {
            DownloadProgressIndicator(progress = status.progress)
        }

        is FileItem.Status.Paused -> {
            if (status.progress != null) {
                DownloadProgressIndicator(progress = status.progress)
            }
        }

        else -> {}
    }
}

@Composable
@Suppress("LongParameterList")
private fun AfterListItemAction(
    fileItem: FileItem,
    onPauseClick: (id: String) -> Unit,
    onResumeClick: (id: String) -> Unit,
    onRetryClick: (id: String) -> Unit,
    onDeleteClick: (FileItem, Boolean) -> Unit,
    onShareUrlClick: (FileItem) -> Unit,
    onShareFileClick: (FileItem) -> Unit,
    onRenameFileClick: (FileItem) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    when (fileItem.status) {
        FileItem.Status.Completed -> {}
        FileItem.Status.Initiated -> {}
        is FileItem.Status.Downloading -> {
            IconButton(
                onClick = { onPauseClick(fileItem.id) },
                contentDescription = stringResource(R.string.download_pause_action),
            ) {
                Icon(
                    painter = painterResource(mediaR.drawable.mozac_feature_media_action_pause),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        is FileItem.Status.Paused -> {
            IconButton(
                onClick = { onResumeClick(fileItem.id) },
                contentDescription = stringResource(R.string.download_resume_action),
            ) {
                Icon(
                    painter = painterResource(mediaR.drawable.mozac_feature_media_action_play),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        FileItem.Status.Cancelled -> {}
        FileItem.Status.Failed -> {
            IconButton(
                onClick = { onRetryClick(fileItem.id) },
                contentDescription = stringResource(R.string.download_retry_action),
            ) {
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_arrow_counter_clockwise_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    Spacer(modifier = Modifier.width(4.dp))

    IconButton(
        onClick = { menuExpanded = true },
        contentDescription = stringResource(id = R.string.content_description_menu),
        modifier =
            Modifier.size(36.dp).testTag("${DownloadsListTestTag.DOWNLOADS_LIST_ITEM_MENU}.${fileItem.fileName}"),
    ) {
        Icon(
            painter = painterResource(id = iconsR.drawable.mozac_ic_more_vertical_round_24),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        DropdownMenu(
            menuItems =
                getContextMenuItems(
                    status = fileItem.status,
                    onDeleteClick = { onDeleteClick(fileItem, false) },
                    onShareUrlClick = { onShareUrlClick(fileItem) },
                    onShareFileClick = { onShareFileClick(fileItem) },
                    onRenameFileClick = { onRenameFileClick(fileItem) },
                ),
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        )
    }
}

@Composable
private fun DownloadProgressIndicator(@FloatRange(from = 0.0, to = 1.0) progress: Float?) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 54.dp, end = 8.dp, top = 8.dp)) {
        if (progress == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {},
                strokeCap = StrokeCap.Round,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {},
                progress = { progress },
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {},
            )
        }
    }
}

private fun Modifier.selectableListItemProgressSemantics(status: FileItem.Status): Modifier =
    when (status) {
        FileItem.Status.Cancelled,
        FileItem.Status.Initiated -> semantics(mergeDescendants = true) {}

        FileItem.Status.Completed,
        FileItem.Status.Failed -> semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }

        is FileItem.Status.Downloading,
        is FileItem.Status.Paused -> progressSemantics()
    }

private fun getContextMenuItems(
    status: FileItem.Status,
    onDeleteClick: () -> Unit,
    onShareUrlClick: () -> Unit,
    onShareFileClick: () -> Unit,
    onRenameFileClick: () -> Unit,
) =
    when (status) {
        FileItem.Status.Completed ->
            listOf(
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_share_url),
                    onClick = onShareUrlClick,
                    level = MenuItem.FixedItem.Level.Default,
                ),
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_share_file),
                    onClick = onShareFileClick,
                    level = MenuItem.FixedItem.Level.Default,
                ),
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_rename_file),
                    onClick = onRenameFileClick,
                    level = MenuItem.FixedItem.Level.Default,
                ),
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_delete_item),
                    onClick = onDeleteClick,
                    level = MenuItem.FixedItem.Level.Critical,
                ),
            )

        else ->
            listOf(
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_share_url),
                    onClick = onShareUrlClick,
                    level = MenuItem.FixedItem.Level.Default,
                ),
                MenuItem.TextItem(
                    text = Text.Resource(R.string.download_delete_item),
                    onClick = onDeleteClick,
                    level = MenuItem.FixedItem.Level.Critical,
                ),
            )
    }

private data class FileListItemPreviewState(
    val fileItem: FileItem,
    val isSelected: Boolean,
    val areAfterListItemIconsVisible: Boolean,
)

private class FileListItemParameterProvider :
    ThemedValueProvider<FileListItemPreviewState>(
        sequenceOf(
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "1",
                        url = "https://www.mozilla.org",
                        fileName = "TestJPG.jpg",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "mozilla.org",
                        contentType = "image/jpg",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.IN_PROGRESS,
                        description = "3.4 MB • mozilla.org ",
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "2",
                        url = "https://www.google.com",
                        fileName = "TestPDF.pdf",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/pdf",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.YESTERDAY,
                        description = "1.2 GB • example.com",
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "3",
                        url = "https://www.google.com",
                        fileName = "TestVideo.mp4",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "video/mp4",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.LAST_30_DAYS,
                        description = "63 MB • example.com",
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "4",
                        url = "https://www.google.com",
                        fileName = "TestZIP.zip",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.YESTERDAY,
                        description = "30 MB • example.com",
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "5",
                        url = "https://www.google.com",
                        fileName = "TestMSWordDoc.docx",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/msword",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.YESTERDAY,
                        description = "13 kB • example.com",
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "6",
                        url = "https://www.mozilla.org",
                        fileName = "TestJPG.jpg",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "mozilla.org",
                        contentType = "image/jpg",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.OLDER,
                        description = "10 MB • example.com",
                    ),
                isSelected = true,
                areAfterListItemIconsVisible = false,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "7",
                        url = "https://www.google.com",
                        fileName = "TestPDF.pdf",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/pdf",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.YESTERDAY,
                        description = "20 MB • example.com",
                    ),
                isSelected = true,
                areAfterListItemIconsVisible = false,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "8",
                        url = "https://www.google.com",
                        fileName = "TestVideo.mp4",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "video/mp4",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.YESTERDAY,
                        description = "6 GB • example.com",
                    ),
                isSelected = true,
                areAfterListItemIconsVisible = false,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "9",
                        url = "https://www.google.com",
                        fileName = "TestZIP.zip",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.TODAY,
                        description = "31 kB • example.com",
                    ),
                isSelected = true,
                areAfterListItemIconsVisible = false,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "10",
                        url = "https://www.google.com",
                        fileName = "TestMSWordDoc.docx",
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        displayedShortUrl = "google.com",
                        contentType = "application/msword",
                        status = FileItem.Status.Completed,
                        timeCategory = TimeCategory.OLDER,
                        description = "66 MB • example.com",
                    ),
                isSelected = true,
                areAfterListItemIconsVisible = false,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "11",
                        fileName = "File 11",
                        directoryPath = "/storage/emulated/0/Download",
                        url = "https://example.com/file11",
                        description = "5 MB / 10 MB • in 5s",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Downloading(progress = 0.5f),
                        filePath = "",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "12",
                        fileName = "File 12",
                        url = "https://example.com/file12",
                        description = "5 MB / 10 MB",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Downloading(progress = 0.5f),
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "13",
                        fileName = "File 13",
                        url = "https://example.com/file13",
                        description = "5 MB / 10 MB • paused",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Paused(progress = 0.5f),
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "14",
                        fileName = "File 14",
                        url = "https://example.com/file14",
                        description = "Preparing download…",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Initiated,
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "15",
                        fileName = "File 15",
                        url = "https://example.com/file15",
                        description = "Download Failed",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Failed,
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
            FileListItemPreviewState(
                fileItem =
                    FileItem(
                        id = "16",
                        fileName = "Super Super Super Super Super Super Long File.pdf",
                        url = "https://example.com/file16",
                        description = "Download Failed",
                        displayedShortUrl = "example.com",
                        contentType = "application/zip",
                        status = FileItem.Status.Failed,
                        filePath = "",
                        directoryPath = "/storage/emulated/0/Download",
                        timeCategory = TimeCategory.IN_PROGRESS,
                    ),
                isSelected = false,
                areAfterListItemIconsVisible = true,
            ),
        )
    )

@Preview
@Composable
private fun FileListItemPreview(
    @PreviewParameter(FileListItemParameterProvider::class) state: ThemedValue<FileListItemPreviewState>
) {
    FirefoxTheme(state.theme) {
        FileListItem(
            isSelected = state.value.isSelected,
            fileItem = state.value.fileItem,
            areAfterListItemIconsVisible = state.value.areAfterListItemIconsVisible,
            swipingEnabled = true,
            modifier = Modifier.background(MaterialTheme.colorScheme.surface),
            onClick = {},
            onLongClick = {},
            onPauseClick = {},
            onResumeClick = {},
            onRetryClick = {},
            onShareFileClick = {},
            onDeleteClick = { _, _ -> },
            onShareUrlClick = {},
            onRenameFileClick = {},
        )
    }
}
