/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import mozilla.components.browser.state.selector.normalTabs
import mozilla.components.browser.state.state.selectedOrDefaultSearchEngine
import mozilla.components.feature.search.ext.buildSearchUrl
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.support.ktx.kotlin.toNormalizedUrl
import mozilla.components.support.ktx.util.URLStringUtils
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.NavGraphDirections
import org.mozilla.fenix.R
import org.mozilla.fenix.containers.RufoxContainerBadge
import org.mozilla.fenix.containers.RufoxContainerDetails
import org.mozilla.fenix.containers.RufoxContainers
import org.mozilla.fenix.containers.displayName
import org.mozilla.fenix.containers.rufoxContainerDetails
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.utils.RufoxMotion
import org.mozilla.fenix.utils.rufoxPressScale

/**
 * Settings → Privacy and security → Containers. Lists the containers with their open tabs and
 * lets the user open a tab in one, close its tabs, wipe its site data, change its name, colour and
 * icon, delete it or add a new one.
 */
class RufoxContainersFragment : Fragment(), SystemInsetsPaddedFragment {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    val containers by RufoxContainers.containers.collectAsState()
                    val tabDetails by requireComponents.core.store.observeAsComposableState { state ->
                        state.rufoxContainerDetails()
                    }
                    RufoxContainersScreen(
                        containers = containers,
                        tabDetails = tabDetails,
                        actions =
                            ContainerActions(
                                open = ::openTab,
                                closeTabs = ::closeTabs,
                                clear = { clearData(it, notify = true) },
                                delete = ::deleteContainer,
                                save = ::saveContainer,
                                restoreDefaults = RufoxContainers::restoreDefaults,
                            ),
                    )
                }
            }
        }

    override fun onResume() {
        super.onResume()
        showToolbar(getString(R.string.rufox_containers_title))
    }

    private fun openTab(container: RufoxContainers.Container, input: String) {
        val url = urlFor(input) ?: return
        requireComponents.useCases.tabsUseCases.addTab(
            url = url,
            selectTab = true,
            startLoading = true,
            contextId = container.contextId,
        )
        findNavController().navigate(NavGraphDirections.actionGlobalBrowser())
    }

    /**
     * Turns what the user typed into a page address. Only http and https addresses are opened
     * as typed; anything else, including javascript: and file: links, becomes a search.
     */
    private fun urlFor(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (URLStringUtils.isURLLike(text)) {
            val url = text.toNormalizedUrl()
            if (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                return url
            }
        }
        return requireComponents.core.store.state.search.selectedOrDefaultSearchEngine?.buildSearchUrl(text)
    }

    private fun closeTabs(container: RufoxContainers.Container) {
        val store = requireComponents.core.store
        val ids = store.state.normalTabs.filter { it.contextId == container.contextId }.map { it.id }
        if (ids.isNotEmpty()) requireComponents.useCases.tabsUseCases.removeTabs(ids)
    }

    private fun clearData(container: RufoxContainers.Container, notify: Boolean) {
        requireComponents.core.geckoRuntime.storageController.clearDataForSessionContext(container.contextId)
        if (notify) Toast.makeText(requireContext(), R.string.rufox_containers_cleared, Toast.LENGTH_SHORT).show()
    }

    // Nothing of a deleted container is left behind: its tabs close and its site data goes.
    private fun deleteContainer(container: RufoxContainers.Container) {
        closeTabs(container)
        clearData(container, notify = false)
        RufoxContainers.remove(container.contextId)
    }

    private fun saveContainer(edit: ContainerEdit) {
        val existing = edit.contextId
        if (existing == null) {
            RufoxContainers.add(edit.name, edit.colorKey, edit.iconKey)
        } else {
            RufoxContainers.update(existing, edit.name, edit.colorKey, edit.iconKey)
        }
    }
}

/**
 * What the user can do on the containers screen.
 *
 * @property open Opens what was typed in a new tab of the container.
 * @property closeTabs Closes every tab of the container.
 * @property clear Deletes the container's cookies and site data.
 * @property delete Deletes the container with its tabs and data.
 * @property save Stores a new or changed container.
 * @property restoreDefaults Brings back the containers Rufox starts with.
 */
private class ContainerActions(
    val open: (RufoxContainers.Container, String) -> Unit,
    val closeTabs: (RufoxContainers.Container) -> Unit,
    val clear: (RufoxContainers.Container) -> Unit,
    val delete: (RufoxContainers.Container) -> Unit,
    val save: (ContainerEdit) -> Unit,
    val restoreDefaults: () -> Unit,
)

/**
 * A container being added or changed.
 *
 * @property contextId The container being changed, or null for a new one.
 */
private data class ContainerEdit(
    val contextId: String?,
    val name: String,
    val colorKey: String,
    val iconKey: String,
    val isBuiltIn: Boolean,
)

private val outerCorner = 24.dp
private val innerCorner = 6.dp

@Composable
private fun RufoxContainersScreen(
    containers: List<RufoxContainers.Container>,
    tabDetails: Map<String, RufoxContainerDetails>,
    actions: ContainerActions,
) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    var newTabFor by remember { mutableStateOf<RufoxContainers.Container?>(null) }
    var clearFor by remember { mutableStateOf<RufoxContainers.Container?>(null) }
    var deleteFor by remember { mutableStateOf<RufoxContainers.Container?>(null) }
    var editing by remember { mutableStateOf<ContainerEdit?>(null) }
    val untitled = stringResource(R.string.rufox_container_untitled)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "intro") { IntroCard(containers) }
        item(key = "header") {
            Text(
                text = stringResource(R.string.rufox_containers_yours),
                modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        itemsIndexed(containers, key = { _, it -> it.contextId }) { index, container ->
            ContainerCard(
                container = container,
                details = tabDetails[container.contextId] ?: RufoxContainerDetails.Empty,
                isFirst = index == 0,
                isLast = index == containers.lastIndex,
                isExpanded = expanded == container.contextId,
                onToggle = { expanded = container.contextId.takeUnless { it == expanded } },
                onNewTab = { newTabFor = container },
                onEdit = {
                    editing =
                        ContainerEdit(
                            contextId = container.contextId,
                            name = container.customName.orEmpty(),
                            colorKey = container.colorKey,
                            iconKey = container.iconKey,
                            isBuiltIn = container.defaultNameRes != null,
                        )
                },
                onCloseTabs = { actions.closeTabs(container) },
                onClear = { clearFor = container },
                onDelete = { deleteFor = container },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "add") {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val interaction = remember { MutableInteractionSource() }
                FilledTonalButton(
                    onClick = {
                        editing =
                            ContainerEdit(
                                contextId = null,
                                name = "",
                                colorKey = RufoxContainers.colors.keys.elementAt(containers.size % RufoxContainers.colors.size),
                                iconKey = RufoxContainers.icons.keys.first(),
                                isBuiltIn = false,
                            )
                    },
                    interactionSource = interaction,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                    modifier = Modifier.fillMaxWidth().rufoxPressScale(interaction),
                ) {
                    Icon(painterResource(iconsR.drawable.mozac_ic_plus_24), contentDescription = null)
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.rufox_containers_add))
                }
                if (containers.count { it.defaultNameRes != null } < DEFAULT_COUNT) {
                    TextButton(onClick = actions.restoreDefaults, modifier = Modifier.padding(top = 4.dp)) {
                        Text(stringResource(R.string.rufox_containers_restore))
                    }
                }
            }
        }
    }

    newTabFor?.let { container ->
        NewTabDialog(
            container = container,
            onOpen = { input ->
                newTabFor = null
                actions.open(container, input)
            },
            onDismiss = { newTabFor = null },
        )
    }

    clearFor?.let { container ->
        ConfirmDialog(
            title = stringResource(R.string.rufox_containers_clear_title, container.displayName()),
            message = stringResource(R.string.rufox_containers_clear_message),
            confirm = stringResource(R.string.rufox_containers_clear_confirm),
            onConfirm = {
                clearFor = null
                actions.clear(container)
            },
            onDismiss = { clearFor = null },
        )
    }

    deleteFor?.let { container ->
        ConfirmDialog(
            title = stringResource(R.string.rufox_containers_delete_title, container.displayName()),
            message = stringResource(R.string.rufox_containers_delete_message),
            confirm = stringResource(R.string.rufox_containers_delete),
            onConfirm = {
                deleteFor = null
                if (expanded == container.contextId) expanded = null
                actions.delete(container)
            },
            onDismiss = { deleteFor = null },
        )
    }

    editing?.let { edit ->
        EditContainerDialog(
            initial = edit,
            untitled = untitled,
            onSave = {
                editing = null
                actions.save(it)
            },
            onDismiss = { editing = null },
        )
    }
}

private const val DEFAULT_COUNT = 4

@Composable
private fun IntroCard(containers: List<RufoxContainers.Container>) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row {
                containers.take(INTRO_BADGES).forEachIndexed { index, container ->
                    Box(
                        modifier =
                            Modifier
                                .offset(x = (-8 * index).dp)
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                                .padding(2.dp),
                    ) {
                        RufoxContainerBadge(container = container, size = 36.dp)
                    }
                }
            }
            Text(
                text = stringResource(R.string.rufox_containers_intro),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

private const val INTRO_BADGES = 5

@Suppress("LongParameterList")
@Composable
private fun ContainerCard(
    container: RufoxContainers.Container,
    details: RufoxContainerDetails,
    isFirst: Boolean,
    isLast: Boolean,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onNewTab: () -> Unit,
    onEdit: () -> Unit,
    onCloseTabs: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val top by animateDpAsState(if (isFirst || isExpanded) outerCorner else innerCorner, RufoxMotion.defaultSpatial(), label = "top")
    val bottom by animateDpAsState(if (isLast || isExpanded) outerCorner else innerCorner, RufoxMotion.defaultSpatial(), label = "bottom")
    val color by animateColorAsState(
        if (isExpanded) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
        RufoxMotion.effects(),
        label = "color",
    )
    val chevron by animateFloatAsState(if (isExpanded) 180f else 0f, RufoxMotion.defaultSpatial(), label = "chevron")
    // No bounce here: a spring overshooting below zero would make the padding negative.
    val spacing by animateDpAsState(if (isExpanded) 6.dp else 0.dp, RufoxMotion.effects(), label = "spacing")
    val toggleDetails =
        stringResource(
            if (isExpanded) R.string.rufox_container_hide_details else R.string.rufox_container_show_details,
        )
    val tabCount = details.tabCount
    val interaction = remember { MutableInteractionSource() }

    Surface(
        shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
        color = color,
        modifier = modifier.fillMaxWidth().padding(vertical = spacing.coerceAtLeast(0.dp)),
    ) {
        Column {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = interaction,
                            indication = ripple(),
                            role = Role.Button,
                            onClickLabel = toggleDetails,
                            onClick = onToggle,
                        )
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RufoxContainerBadge(container = container, size = 44.dp, modifier = Modifier.rufoxPressScale(interaction))
                Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(
                        text = container.displayName(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (tabCount > 0) {
                                pluralStringResource(R.plurals.rufox_tabs_count, tabCount, tabCount)
                            } else {
                                stringResource(R.string.rufox_containers_no_tabs)
                            },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    painter = painterResource(iconsR.drawable.mozac_ic_chevron_down_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevron),
                )
                val plus = remember { MutableInteractionSource() }
                FilledTonalIconButton(
                    onClick = onNewTab,
                    interactionSource = plus,
                    modifier = Modifier.padding(start = 4.dp).rufoxPressScale(plus, pressedScale = 0.88f),
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                        contentDescription = stringResource(R.string.rufox_containers_new_tab),
                    )
                }
            }
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(RufoxMotion.defaultSpatial()) + fadeIn(RufoxMotion.effects()),
                exit = shrinkVertically(RufoxMotion.defaultSpatial()) + fadeOut(RufoxMotion.effects()),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ContainerDetailsPanel(container, details)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ActionButton(R.string.rufox_containers_edit, iconsR.drawable.mozac_ic_edit_24, onEdit)
                        if (tabCount > 0) {
                            ActionButton(R.string.rufox_containers_close_tabs, iconsR.drawable.mozac_ic_cross_24, onCloseTabs)
                        }
                        ActionButton(R.string.rufox_containers_clear, iconsR.drawable.mozac_ic_data_clearance_24, onClear)
                        ActionButton(R.string.rufox_containers_delete, iconsR.drawable.mozac_ic_delete_24, onDelete, danger = true)
                    }
                }
            }
        }
    }
}

private const val OPEN_SITE_PREVIEW_LIMIT = 6

@Composable
private fun ContainerDetailsPanel(
    container: RufoxContainers.Container,
    details: RufoxContainerDetails,
) {
    var showAll by rememberSaveable(container.contextId) { mutableStateOf(false) }
    val sites = details.sites
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text =
                    stringResource(
                        if (container.defaultNameRes == null) {
                            R.string.rufox_container_type_custom
                        } else {
                            R.string.rufox_container_type_builtin
                        }
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.rufox_container_open_sites),
                style = MaterialTheme.typography.titleSmall,
            )
            if (sites.isEmpty()) {
                Text(
                    text = stringResource(R.string.rufox_container_no_open_sites),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                (if (showAll) sites else sites.take(OPEN_SITE_PREVIEW_LIMIT)).forEach { site ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = site.host,
                            modifier = Modifier.weight(1f),
                            style =
                                MaterialTheme.typography.bodyMedium.copy(
                                    textDirection = TextDirection.Ltr
                                ),
                        )
                        Text(
                            text =
                                pluralStringResource(
                                    R.plurals.rufox_tabs_count,
                                    site.tabCount,
                                    site.tabCount,
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (sites.size > OPEN_SITE_PREVIEW_LIMIT) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(
                            text =
                                if (showAll) {
                                    stringResource(R.string.rufox_container_show_fewer_sites)
                                } else {
                                    stringResource(
                                        R.string.rufox_container_show_all_sites,
                                        sites.size,
                                    )
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButton(label: Int, icon: Int, onClick: () -> Unit, danger: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        interactionSource = interaction,
        border = BorderStroke(1.dp, if (danger) colors.error.copy(alpha = 0.5f) else colors.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) colors.error else colors.onSurface),
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = Modifier.rufoxPressScale(interaction),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(label))
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(text = confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) } },
    )
}

@Suppress("LongMethod")
@Composable
private fun EditContainerDialog(
    initial: ContainerEdit,
    untitled: String,
    onSave: (ContainerEdit) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var colorKey by remember { mutableStateOf(initial.colorKey) }
    var iconKey by remember { mutableStateOf(initial.iconKey) }
    val canSave = initial.isBuiltIn || name.isNotBlank()
    val preview =
        RufoxContainers.Container(
            contextId = initial.contextId ?: "rufox-preview",
            customName = name.ifBlank { null } ?: untitled.takeUnless { initial.isBuiltIn },
            defaultNameRes = null,
            colorKey = colorKey,
            iconKey = iconKey,
        )
    val save = { if (canSave) onSave(initial.copy(name = name, colorKey = colorKey, iconKey = iconKey)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { RufoxContainerBadge(container = preview, size = 56.dp) },
        title = {
            Text(
                text =
                    stringResource(
                        if (initial.contextId == null) R.string.rufox_containers_add_title else R.string.rufox_containers_edit_title,
                    ),
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(RufoxContainers.MAX_NAME_LENGTH) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.rufox_containers_name)) },
                    placeholder = { if (initial.isBuiltIn) Text(stringResource(R.string.rufox_containers_name_default)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                PickerLabel(R.string.rufox_containers_color)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RufoxContainers.colors.forEach { (key, color) ->
                        ColorChoice(key = key, color = color, selected = key == colorKey, onClick = { colorKey = key })
                    }
                }
                PickerLabel(R.string.rufox_containers_icon)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    RufoxContainers.icons.forEach { (key, icon) ->
                        IconChoice(
                            key = key,
                            icon = icon,
                            color = preview.color,
                            selected = key == iconKey,
                            onClick = { iconKey = key },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = save, enabled = canSave) { Text(stringResource(R.string.rufox_containers_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}

@Composable
private fun PickerLabel(text: Int) {
    Text(
        text = stringResource(text),
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ColorChoice(key: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val ring by animateDpAsState(if (selected) 3.dp else 0.dp, RufoxMotion.fastSpatial(), label = "ring")
    val label = stringResource(colorNames[key] ?: R.string.rufox_containers_color)
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .rufoxPressScale(interaction, pressedScale = 0.85f)
                .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                }
                .then(if (ring > 0.5.dp) Modifier.border(ring, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                .padding(5.dp)
                .background(color, CircleShape),
    )
}

@Composable
private fun IconChoice(key: String, icon: Int, color: Color, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val background by animateColorAsState(
        if (selected) color.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainerHighest,
        RufoxMotion.effects(),
        label = "iconBackground",
    )
    val corner by animateDpAsState(if (selected) 14.dp else 22.dp, RufoxMotion.fastSpatial(), label = "iconCorner")
    val label = stringResource(iconNames[key] ?: R.string.rufox_containers_icon)
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .rufoxPressScale(interaction, pressedScale = 0.85f)
                .background(background, RoundedCornerShape(corner))
                .clickable(interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
                .semantics {
                    contentDescription = label
                    this.selected = selected
                },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (selected) color else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

private val colorNames =
    mapOf(
        "blue" to R.string.rufox_container_color_blue,
        "turquoise" to R.string.rufox_container_color_turquoise,
        "green" to R.string.rufox_container_color_green,
        "yellow" to R.string.rufox_container_color_yellow,
        "orange" to R.string.rufox_container_color_orange,
        "red" to R.string.rufox_container_color_red,
        "pink" to R.string.rufox_container_color_pink,
        "purple" to R.string.rufox_container_color_purple,
    )

private val iconNames =
    mapOf(
        "fingerprint" to R.string.rufox_container_icon_fingerprint,
        "briefcase" to R.string.rufox_container_icon_briefcase,
        "dollar" to R.string.rufox_container_icon_dollar,
        "cart" to R.string.rufox_container_icon_cart,
        "gift" to R.string.rufox_container_icon_gift,
        "food" to R.string.rufox_container_icon_food,
        "tree" to R.string.rufox_container_icon_tree,
        "pet" to R.string.rufox_container_icon_pet,
        "circle" to R.string.rufox_container_icon_circle,
    )

@Composable
private fun NewTabDialog(
    container: RufoxContainers.Container,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { RufoxContainerBadge(container = container, size = 48.dp) },
        title = {
            Text(text = stringResource(R.string.rufox_containers_new_tab_title, container.displayName()))
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                placeholder = { Text(text = stringResource(R.string.rufox_containers_new_tab_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (input.isNotBlank()) onOpen(input) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onOpen(input) }, enabled = input.isNotBlank()) {
                Text(text = stringResource(R.string.rufox_containers_open))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.rufox_containers_cancel)) }
        },
    )
}
