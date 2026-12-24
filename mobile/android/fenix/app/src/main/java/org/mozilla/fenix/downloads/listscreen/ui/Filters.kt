package org.mozilla.fenix.downloads.listscreen.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import org.mozilla.fenix.compose.ext.isItemPartiallyVisible
import org.mozilla.fenix.downloads.listscreen.store.FileItem
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxPressScale

@Composable
internal fun Filters(
    selectedContentTypeFilter: FileItem.ContentTypeFilter,
    contentTypeFilters: List<FileItem.ContentTypeFilter>,
    modifier: Modifier = Modifier,
    onContentTypeSelected: (FileItem.ContentTypeFilter) -> Unit,
) {
    val listState = rememberLazyListState()
    LazyRow(
        modifier = modifier,
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        items(
            items = contentTypeFilters,
            key = { it },
        ) { contentTypeParam ->
            val selected = selectedContentTypeFilter == contentTypeParam
            val colors = MaterialTheme.colorScheme
            val containerColor by animateColorAsState(
                targetValue = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                animationSpec = RufoxMotion.fastEffects(),
                label = "filterChipBg",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                animationSpec = RufoxMotion.fastEffects(),
                label = "filterChipFg",
            )
            val interaction = remember { MutableInteractionSource() }
            Row(
                modifier =
                    Modifier.height(36.dp)
                        .rufoxPressScale(interaction)
                        .clip(CircleShape)
                        .background(containerColor)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onContentTypeSelected(contentTypeParam) },
                        )
                        .semantics { this.selected = selected }
                        .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(id = contentTypeParam.stringRes),
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                    color = contentColor,
                )
            }
        }
    }

    LaunchedEffect(selectedContentTypeFilter) {
        val selectedItemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == selectedContentTypeFilter }

        if (selectedItemInfo == null || listState.isItemPartiallyVisible(selectedItemInfo)) {
            listState.animateScrollToItem(contentTypeFilters.indexOf(selectedContentTypeFilter))
        }
    }
}

@PreviewLightDark
@Composable
private fun FiltersPreview() {
    FirefoxTheme {
        var selectedContentTypeFilter by remember { mutableStateOf(FileItem.ContentTypeFilter.All) }

        Surface {
            Filters(
                selectedContentTypeFilter = selectedContentTypeFilter,
                contentTypeFilters = FileItem.ContentTypeFilter.entries,
                onContentTypeSelected = { filterType ->
                    selectedContentTypeFilter = filterType
                },
            )
        }
    }
}
