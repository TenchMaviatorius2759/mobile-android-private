package org.mozilla.fenix.containers

import android.content.Context
import android.content.SharedPreferences
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ImageSpan
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.selector.getNormalOrPrivateTabs
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.concept.engine.HitResult
import mozilla.components.feature.contextmenu.ContextMenuCandidate
import mozilla.components.feature.tabdata.coordinator.data.TabsSnapshot
import mozilla.components.feature.tabs.TabsUseCases
import mozilla.components.ui.icons.R as iconsR
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.fenix.R
import org.mozilla.fenix.tabgroups.PrivateTabGroups
import java.util.UUID

internal val String?.rufoxContainerContextId: String?
    get() = this?.takeIf { RUFOX_CONTEXT_ID.matches(it) }

internal fun BrowserState.rufoxCountableTabs(private: Boolean): List<TabSessionState> =
    if (private) {
        getNormalOrPrivateTabs(private = true)
    } else {
        getNormalOrPrivateTabs(private = false).filter { it.contextId.rufoxContainerContextId == null }
    }

internal fun BrowserState.rufoxTabsInSameScope(tab: TabSessionState): List<TabSessionState> {
    val containerId = tab.contextId.rufoxContainerContextId
    return getNormalOrPrivateTabs(private = tab.content.private).filter {
        it.contextId.rufoxContainerContextId == containerId
    }
}

internal fun List<TabSessionState>.rufoxOrderedByGroups(
    private: Boolean,
    containerContextId: String?,
    snapshot: TabsSnapshot? = null,
    privateGroups: List<PrivateTabGroups.Group> = emptyList(),
): List<TabSessionState> {
    if (size <= 1 || containerContextId != null) {
        return this
    }
    val groupMembersByGroupId: Map<String, List<String>>
    val tabToGroupId: Map<String, String>
    if (private) {
        if (privateGroups.isEmpty()) return this
        groupMembersByGroupId = privateGroups.associate { it.id to it.tabIds }
        tabToGroupId = buildMap {
            for (group in privateGroups) {
                for (id in group.tabIds) {
                    put(id, group.id)
                }
            }
        }
    } else {
        val openGroups = snapshot?.openTabGroups.orEmpty()
        if (openGroups.isEmpty()) return this
        groupMembersByGroupId = openGroups.associate { it.id to it.tabIds }
        tabToGroupId = buildMap {
            for (group in openGroups) {
                for (id in group.tabIds) {
                    put(id, group.id)
                }
            }
        }
    }
    if (tabToGroupId.isEmpty()) return this
    val byId = associateBy { it.id }
    val emittedGroups = HashSet<String>()
    val emittedTabs = HashSet<String>()
    val ordered = ArrayList<TabSessionState>(size)
    for (candidate in this) {
        if (candidate.id in emittedTabs) continue
        val groupId = tabToGroupId[candidate.id]
        if (groupId == null) {
            ordered.add(candidate)
            emittedTabs.add(candidate.id)
        } else if (emittedGroups.add(groupId)) {
            for (memberId in groupMembersByGroupId[groupId].orEmpty()) {
                val member = byId[memberId] ?: continue
                if (emittedTabs.add(member.id)) {
                    ordered.add(member)
                }
            }
        }
    }
    return ordered
}

internal fun BrowserState.rufoxOrderedTabsInSameScope(
    tab: TabSessionState,
    snapshot: TabsSnapshot? = null,
    privateGroups: List<PrivateTabGroups.Group> = emptyList(),
): List<TabSessionState> =
    rufoxTabsInSameScope(tab).rufoxOrderedByGroups(
        private = tab.content.private,
        containerContextId = tab.contextId.rufoxContainerContextId,
        snapshot = snapshot,
        privateGroups = privateGroups,
    )

private val RUFOX_CONTEXT_ID = Regex("^rufox-[a-z0-9-]{1,40}$")

internal object RufoxContainers {

    data class Container(
        val contextId: String,
        val customName: String? = null,
        @param:StringRes val defaultNameRes: Int? = null,
        val colorKey: String,
        val iconKey: String,
    ) {
        val color: Color
            get() = colors[colorKey] ?: colors.getValue(DEFAULT_COLOR)

        @get:DrawableRes
        val icon: Int
            get() = icons[iconKey] ?: icons.getValue(DEFAULT_ICON)

        fun name(context: Context): String =
            customName ?: context.getString(defaultNameRes ?: R.string.rufox_container_untitled)
    }

    val colors: Map<String, Color> =
        linkedMapOf(
            "blue" to Color(0xFF37ADFF),
            "turquoise" to Color(0xFF00C79A),
            "green" to Color(0xFF51CD00),
            "yellow" to Color(0xFFFFCB00),
            "orange" to Color(0xFFFF9F00),
            "red" to Color(0xFFFF613D),
            "pink" to Color(0xFFFF4BDA),
            "purple" to Color(0xFFAF51F5),
        )

    val icons: Map<String, Int> =
        linkedMapOf(
            "fingerprint" to iconsR.drawable.mozac_ic_fingerprinter_24,
            "briefcase" to R.drawable.rufox_ic_container_briefcase_24,
            "dollar" to R.drawable.rufox_ic_container_dollar_24,
            "cart" to R.drawable.rufox_ic_container_cart_24,
            "gift" to R.drawable.rufox_ic_container_gift_24,
            "food" to R.drawable.rufox_ic_container_food_24,
            "tree" to R.drawable.rufox_ic_container_tree_24,
            "pet" to R.drawable.rufox_ic_container_pet_24,
            "circle" to R.drawable.rufox_ic_container_circle_24,
        )

    const val MAX_NAME_LENGTH = 40

    private const val PREF_KEY = "rufox_containers"
    private const val DEFAULT_COLOR = "blue"
    private const val DEFAULT_ICON = "circle"
    private const val MAX_CONTAINERS = 30

    private val defaults =
        listOf(
            Container("rufox-personal", defaultNameRes = R.string.rufox_container_personal, colorKey = "blue", iconKey = "fingerprint"),
            Container("rufox-work", defaultNameRes = R.string.rufox_container_work, colorKey = "orange", iconKey = "briefcase"),
            Container("rufox-banking", defaultNameRes = R.string.rufox_container_banking, colorKey = "green", iconKey = "dollar"),
            Container("rufox-shopping", defaultNameRes = R.string.rufox_container_shopping, colorKey = "pink", iconKey = "cart"),
        )

    private var preferences: SharedPreferences? = null
    private val _containers = MutableStateFlow(defaults)

    val containers: StateFlow<List<Container>> = _containers.asStateFlow()

    val all: List<Container>
        get() = _containers.value

    fun init(preferences: SharedPreferences) {
        this.preferences = preferences
        _containers.value = preferences.getString(PREF_KEY, null)?.let(::parse) ?: defaults
    }

    fun find(contextId: String?): Container? = contextId?.let { id -> all.firstOrNull { it.contextId == id } }

    fun add(name: String, colorKey: String, iconKey: String): Container? {
        if (all.size >= MAX_CONTAINERS) return null
        val container =
            Container(
                contextId = "rufox-" + UUID.randomUUID().toString().take(8),
                customName = cleanName(name),
                colorKey = colorKey.takeIf { it in colors } ?: DEFAULT_COLOR,
                iconKey = iconKey.takeIf { it in icons } ?: DEFAULT_ICON,
            )
        save(all + container)
        return container
    }

    fun update(contextId: String, name: String, colorKey: String, iconKey: String) {
        save(
            all.map { container ->
                if (container.contextId != contextId) return@map container
                container.copy(
                    customName = cleanName(name) ?: container.customName.takeIf { container.defaultNameRes == null },
                    colorKey = colorKey.takeIf { it in colors } ?: container.colorKey,
                    iconKey = iconKey.takeIf { it in icons } ?: container.iconKey,
                )
            },
        )
    }

    fun remove(contextId: String) = save(all.filterNot { it.contextId == contextId })

    fun restoreDefaults() {
        val own = all.filter { it.defaultNameRes == null && defaults.none { d -> d.contextId == it.contextId } }
        save(defaults + own)
    }

    private fun cleanName(name: String): String? =
        name.filterNot { it.isISOControl() }.trim().take(MAX_NAME_LENGTH).ifEmpty { null }

    private fun save(list: List<Container>) {
        _containers.value = list
        preferences?.edit { putString(PREF_KEY, serialize(list)) }
    }

    private fun serialize(list: List<Container>): String =
        JSONArray(
            list.map { container ->
                JSONObject()
                    .put("id", container.contextId)
                    .put("color", container.colorKey)
                    .put("icon", container.iconKey)
                    .apply { container.customName?.let { put("name", it) } }
            },
        ).toString()

    private fun parse(json: String): List<Container>? =
        runCatching {
            val array = JSONArray(json)
            (0 until minOf(array.length(), MAX_CONTAINERS)).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { RUFOX_CONTEXT_ID.matches(it) } ?: return@mapNotNull null
                val builtIn = defaults.firstOrNull { it.contextId == id }
                val name = item.optString("name").takeIf { item.has("name") }?.let(::cleanName)
                if (builtIn == null && name == null) return@mapNotNull null
                Container(
                    contextId = id,
                    customName = name,
                    defaultNameRes = builtIn?.defaultNameRes,
                    colorKey = item.optString("color").takeIf { it in colors } ?: DEFAULT_COLOR,
                    iconKey = item.optString("icon").takeIf { it in icons } ?: DEFAULT_ICON,
                )
            }.distinctBy { it.contextId }
        }.getOrNull()

    fun showPicker(context: Context, currentContextId: String?, onPicked: (Container) -> Unit) {
        val choices = all.filter { it.contextId != currentContextId }
        if (choices.isEmpty()) return
        val iconSize = (context.resources.displayMetrics.density * ICON_DP).toInt()
        val labels: List<CharSequence> = choices.map { container ->
            SpannableString("   ${container.name(context)}").apply {
                AppCompatResources.getDrawable(context, container.icon)?.mutate()?.let { drawable ->
                    drawable.setTint(container.color.toArgb())
                    drawable.setBounds(0, 0, iconSize, iconSize)
                    setSpan(ImageSpan(drawable, ImageSpan.ALIGN_BOTTOM), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.rufox_container_picker_title)
            .setItems(labels.toTypedArray()) { dialog, which ->
                dialog.dismiss()
                onPicked(choices[which])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private const val ICON_DP = 22

    fun createOpenInContainerCandidate(
        context: Context,
        tabsUseCases: TabsUseCases,
    ) = ContextMenuCandidate(
        id = "rufox.contextmenu.open_in_container",
        label = context.getString(R.string.rufox_container_open_link),
        showFor = { tab, hitResult -> !tab.content.private && hitResult.httpLink() != null && all.isNotEmpty() },
        action = { parent, hitResult ->
            val link = hitResult.httpLink()
            if (link != null) {
                showPicker(context, parent.contextId) { container ->
                    tabsUseCases.addTab(
                        url = link,
                        selectTab = true,
                        startLoading = true,
                        parentId = parent.id,
                        contextId = container.contextId,
                    )
                }
            }
        },
    )

    private fun HitResult.httpLink(): String? {
        val link = when (this) {
            is HitResult.UNKNOWN -> src
            is HitResult.IMAGE_SRC -> uri
            else -> null
        }
        return link?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    }
}

@Composable
internal fun RufoxContainers.Container.displayName(): String =
    customName ?: stringResource(defaultNameRes ?: R.string.rufox_container_untitled)
