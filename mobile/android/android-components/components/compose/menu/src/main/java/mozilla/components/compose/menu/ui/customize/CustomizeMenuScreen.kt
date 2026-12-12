/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.compose.menu.ui.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.isActive
import mozilla.components.compose.base.button.OutlinedButton
import mozilla.components.compose.base.button.TextButton
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.base.text.value
import mozilla.components.compose.base.theme.AcornTheme
import mozilla.components.compose.menu.R
import mozilla.components.compose.menu.data.MenuItemTitle
import mozilla.components.compose.menu.data.MenuItemsGroup
import mozilla.components.compose.menu.data.StandardMenuItem
import mozilla.components.compose.menu.store.CustomizableMenuAction.MenuStructureChanged
import mozilla.components.compose.menu.store.CustomizableMenuState
import mozilla.components.compose.menu.store.CustomizableMenuStore
import mozilla.components.compose.menu.store.MenuEvent
import mozilla.components.compose.menu.store.MenuGroupReorderAction
import mozilla.components.compose.menu.store.reorderGroup
import mozilla.components.compose.menu.store.toggleGroupVisibility
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.ui.icons.R as iconsR

/**
 * Content composable for the customize menu screen.
 *
 * @param store The [CustomizableMenuStore] managing the state and dispatching events for menu customization.
 * @param modifier The [Modifier] to be applied to the layout.
 * @param onResetToDefault Callback invoked when the "Reset to default" button is clicked.
 * @param onPreviewClick Callback invoked when the "Preview" button is clicked.
 * @param header Shown above the sections and scrolled with them. It is drawn above the sections, so what is dragged in
 *   it stays visible over them.
 */
@Composable
fun CustomizeMenuContent(
    store: CustomizableMenuStore,
    modifier: Modifier = Modifier,
    onResetToDefault: () -> Unit = {},
    onPreviewClick: () -> Unit = {},
    header: @Composable () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val dragState = remember { SectionDragState() }
    var actionsForGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    LaunchedEffect(dragState.dragged) {
        if (dragState.dragged == null) return@LaunchedEffect
        val edge = with(density) { AUTO_SCROLL_EDGE.toPx() }
        val maxStep = with(density) { AUTO_SCROLL_MAX_STEP.toPx() }
        while (isActive) {
            withFrameNanos {}
            val step = dragState.autoScrollStep(edge, maxStep)
            if (step != 0f) dragState.offsetY += scrollState.scrollBy(step)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .onGloballyPositioned { dragState.viewport = it.boundsInRoot() }
                .verticalScroll(scrollState),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.zIndex(1f)) { header() }
        Column(modifier = Modifier.widthIn(max = AcornTheme.layout.size.containerMaxWidth).fillMaxWidth()) {
            CustomizeMenuDragBar(onPreviewClick = onPreviewClick)

            val menuState by store.observeAsComposableState { it }
            val (hiddenGroups, shownGroups) =
                remember(menuState.menuGroups, menuState.hiddenGroupIds) {
                    menuState.menuGroups.partition { it.id in menuState.hiddenGroupIds }
                }
            val keys = shownGroups.map { it.id } + HIDDEN_HEADER_KEY + hiddenGroups.map { it.id }
            val gap = AcornTheme.layout.space.static150
            val haptics = LocalHapticFeedback.current
            val gapPx = with(density) { gap.toPx() }
            val dragged = dragState.dragged
            LaunchedEffect(keys, dragged, gapPx) {
                if (dragged == null) return@LaunchedEffect
                val canHide = dragged !in menuState.mandatoryGroupIds
                // Runs again whenever the finger moves or the list scrolls under it.
                snapshotFlow { dragState.fingerY to dragState.bounds.toMap() }
                    .collect { dragState.updateTarget(keys, gapPx, canHide) }
            }
            // Derived, so the list recomposes only when the drop place changes, not on every frame of the drag.
            val target by remember { derivedStateOf { dragState.target } }
            val preview by remember(keys) { derivedStateOf { dragState.reordered(keys) } }
            LaunchedEffect(target) {
                if (target != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }

            val onDrop: () -> Unit = {
                val moved = dragState.dragged
                val order = dragState.reordered(keys)
                val header = order.indexOf(HIDDEN_HEADER_KEY)
                val newShown = order.subList(0, header)
                val newHidden = order.subList(header + 1, order.size)
                val hidesMandatory = moved != null && moved in menuState.mandatoryGroupIds && moved in newHidden
                if (order != keys && !hidesMandatory) {
                    val byId = menuState.menuGroups.associateBy { it.id }
                    store.dispatch(
                        MenuStructureChanged(
                            items = (newShown + newHidden).mapNotNull { byId[it] },
                            hiddenGroupIds = newHidden.toSet(),
                        )
                    )
                }
            }

            val toggleVisibility: (String) -> Unit = { groupId ->
                store.state.toggleGroupVisibility(groupId)?.let(store::dispatch)
            }
            ReorderableSections(
                groups = shownGroups,
                keys = keys,
                preview = preview,
                dragState = dragState,
                gap = gap,
                mandatoryGroupIds = menuState.mandatoryGroupIds,
                isHidden = false,
                onDrop = onDrop,
                onToggleVisibility = toggleVisibility,
                actionsForGroupId = actionsForGroupId,
                menuState = menuState,
                onOpenActions = { actionsForGroupId = it },
                onReorderAction = { id, action -> store.state.reorderGroup(id, action)?.let(store::dispatch) },
            )

            CustomizeMenuHiddenSections(
                hasHiddenItems = hiddenGroups.isNotEmpty(),
                modifier = Modifier.reorderable(HIDDEN_HEADER_KEY, keys, preview, dragState, gap),
                onTitleHeight = { dragState.headerTitleHeight = it },
            )

            if (hiddenGroups.isNotEmpty()) {
                ReorderableSections(
                    groups = hiddenGroups,
                    keys = keys,
                    preview = preview,
                    dragState = dragState,
                    gap = gap,
                    mandatoryGroupIds = emptySet(),
                    isHidden = true,
                    onDrop = onDrop,
                    onToggleVisibility = toggleVisibility,
                    actionsForGroupId = actionsForGroupId,
                    menuState = menuState,
                    onOpenActions = { actionsForGroupId = it },
                    onReorderAction = { id, action -> store.state.reorderGroup(id, action)?.let(store::dispatch) },
                )
            }

            val selectedGroup = menuState.menuGroups.firstOrNull { it.id == actionsForGroupId }
            if (selectedGroup != null) {
                val groupId = selectedGroup.id
                CustomizeMenuReorderSheet(
                    groupTitle = selectedGroup.displayTitle(),
                    actions = menuState.reorderActions(groupId),
                    isEnabled = { menuState.reorderGroup(groupId, it) != null },
                    onAction = { action ->
                        store.state.reorderGroup(groupId, action)?.let(store::dispatch)
                        actionsForGroupId = null
                    },
                    onDismiss = { actionsForGroupId = null },
                )
            }

            if (menuState.isCustomized) {
                CustomizeMenuResetButton(onClick = onResetToDefault)
            }
        }
    }
}

private val AUTO_SCROLL_EDGE = 72.dp
private val AUTO_SCROLL_MAX_STEP = 14.dp

@Composable
private fun ReorderableSections(
    groups: List<MenuItemsGroup>,
    keys: List<String>,
    preview: List<String>,
    dragState: SectionDragState,
    gap: Dp,
    mandatoryGroupIds: Set<String>,
    isHidden: Boolean,
    onDrop: () -> Unit,
    onToggleVisibility: (String) -> Unit,
    actionsForGroupId: String?,
    menuState: CustomizableMenuState,
    onOpenActions: (String) -> Unit,
    onReorderAction: (String, MenuGroupReorderAction) -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    top = AcornTheme.layout.space.static100,
                    start = AcornTheme.layout.space.static200,
                    end = AcornTheme.layout.space.static25,
                    bottom = AcornTheme.layout.space.static300,
                ),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        groups.forEach { group ->
            key(group.id) {
                val availableActions =
                    menuState.reorderActions(group.id).filter {
                        menuState.reorderGroup(group.id, it) != null
                    }
                val accessibilityActions = availableActions.map { action ->
                    CustomAccessibilityAction(stringResource(action.label)) {
                        onReorderAction(group.id, action)
                        true
                    }
                }
                val handleLabel = stringResource(R.string.mozac_menu_reorder_handle, group.displayTitle())
                val highlightColor = MaterialTheme.colorScheme.primary
                val highlightShape = MaterialTheme.shapes.extraLarge
                val openActions = { onOpenActions(group.id) }
                CustomizeMenuGroupContent(
                    group = group,
                    state =
                        when {
                            isHidden -> CustomizeMenuGroupState.HIDDEN
                            group.id in mandatoryGroupIds -> CustomizeMenuGroupState.MANDATORY
                            else -> CustomizeMenuGroupState.SHOWN
                        },
                    // The drag detector goes outside the moving layer, so the finger is tracked in the list's
                    // coordinates.
                    modifier =
                        Modifier.dragSection(group.id, dragState, onDrop = onDrop, onHandleLongPress = openActions)
                            .reorderable(group.id, keys, preview, dragState, gap)
                            .then(
                                if (actionsForGroupId == group.id) {
                                    Modifier.border(2.dp, highlightColor, highlightShape)
                                } else {
                                    Modifier
                                }
                            ),
                    handleModifier =
                        Modifier.sectionHandle(group.id, dragState).semantics {
                            contentDescription = handleLabel
                            role = Role.Button
                            onClick {
                                openActions()
                                true
                            }
                            customActions = accessibilityActions
                        },
                    onToggleVisibility =
                        if (group.id in mandatoryGroupIds) {
                            null
                        } else {
                            { if (dragState.dragged == null) onToggleVisibility(group.id) }
                        },
                    visibilityToggleEnabled = dragState.dragged == null,
                )
            }
        }
    }
}

private fun CustomizableMenuState.reorderActions(groupId: String): List<MenuGroupReorderAction> =
    if (groupId in hiddenGroupIds) {
        listOf(MenuGroupReorderAction.SHOW)
    } else {
        buildList {
            add(MenuGroupReorderAction.MOVE_UP)
            add(MenuGroupReorderAction.MOVE_DOWN)
            if (groupId !in mandatoryGroupIds) add(MenuGroupReorderAction.HIDE)
        }
    }

@Composable
private fun MenuItemsGroup.displayTitle(): String =
    items.map { it.title.text.value }.joinToString().ifBlank { stringResource(R.string.mozac_menu_reorder_title) }

@Composable
private fun CustomizeMenuResetButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    horizontal = AcornTheme.layout.space.static200,
                    vertical = AcornTheme.layout.space.static300,
                ),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedButton(
            text = stringResource(R.string.mozac_menu_customize_reset_to_default),
            onClick = onClick,
        )
    }
}

@Composable
private fun CustomizeMenuDragBar(
    onPreviewClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = AcornTheme.layout.space.static600)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(
                    start = AcornTheme.layout.space.static200,
                    end = AcornTheme.layout.space.static100,
                ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.mozac_menu_customize_drag_to_reorder),
            modifier = Modifier.weight(1f).basicMarquee(),
            style = AcornTheme.typography.headline8,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        TextButton(
            text = stringResource(R.string.mozac_menu_customize_preview),
            onClick = onPreviewClick,
        )
    }
}

@Composable
private fun CustomizeMenuHiddenSections(
    hasHiddenItems: Boolean,
    modifier: Modifier = Modifier,
    onTitleHeight: (Float) -> Unit = {},
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.mozac_menu_customize_hidden_sections),
            modifier =
                Modifier.fillMaxWidth()
                    .onSizeChanged { onTitleHeight(it.height.toFloat()) }
                    .defaultMinSize(minHeight = AcornTheme.layout.space.static600)
                    .padding(
                        start = AcornTheme.layout.space.static200,
                        end = AcornTheme.layout.space.static100,
                        top = AcornTheme.layout.space.static100,
                        bottom = AcornTheme.layout.space.static100,
                    )
                    .wrapContentHeight(Alignment.CenterVertically),
            style = AcornTheme.typography.headline8,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!hasHiddenItems) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                            start = AcornTheme.layout.space.static200,
                            end = AcornTheme.layout.space.static200,
                            bottom = AcornTheme.layout.space.static300,
                        )
                        .hiddenSectionBorder()
                        .defaultMinSize(minHeight = 72.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.mozac_menu_customize_drag_to_hide),
                    style = AcornTheme.typography.body2,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun CustomizeMenuScreenPreview() {
    AcornTheme {
        CustomizeMenuContent(
            CustomizableMenuStore(
                initialState =
                    CustomizableMenuState(
                        menuGroups =
                            listOf(
                                MenuItemsGroup.Grid(
                                    id = "navigation",
                                    items =
                                        listOf(
                                            StandardMenuItem(
                                                title = MenuItemTitle(Text.String("Back")),
                                                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_back_24),
                                                onClickEvent = object : MenuEvent {},
                                            ),
                                            StandardMenuItem(
                                                title = MenuItemTitle(Text.String("Forward")),
                                                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_forward_24),
                                                onClickEvent = object : MenuEvent {},
                                            ),
                                        ),
                                    isSticky = true,
                                ),
                                MenuItemsGroup.Row(
                                    id = "group1",
                                    items =
                                        listOf(
                                            StandardMenuItem(
                                                title = MenuItemTitle(Text.String("Bookmarks")),
                                                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_star_fill_20),
                                                onClickEvent = object : MenuEvent {},
                                            )
                                        ),
                                ),
                                MenuItemsGroup.Row(
                                    id = "group2",
                                    items =
                                        listOf(
                                            StandardMenuItem(
                                                title = MenuItemTitle(Text.String("History")),
                                                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_history_24),
                                                onClickEvent = object : MenuEvent {},
                                            )
                                        ),
                                ),
                            )
                    )
            )
        )
    }
}
