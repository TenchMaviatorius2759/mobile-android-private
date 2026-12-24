package mozilla.components.compose.browser.toolbar

import android.graphics.drawable.Drawable
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import mozilla.components.compose.base.theme.AcornTheme
import mozilla.components.compose.browser.toolbar.concept.Action
import mozilla.components.compose.browser.toolbar.concept.Action.ActionButton
import mozilla.components.compose.browser.toolbar.concept.Action.ActionButton.State
import mozilla.components.compose.browser.toolbar.concept.Action.ActionButtonRes
import mozilla.components.compose.browser.toolbar.concept.Action.AnimatedPillActionRes
import mozilla.components.compose.browser.toolbar.concept.Action.ButtonGroupAction
import mozilla.components.compose.browser.toolbar.concept.Action.ContainerBadgeAction
import mozilla.components.compose.browser.toolbar.concept.Action.SearchSelectorAction
import mozilla.components.compose.browser.toolbar.concept.Action.SearchSelectorAction.ContentDescription.StringContentDescription
import mozilla.components.compose.browser.toolbar.concept.Action.SearchSelectorAction.ContentDescription.StringResContentDescription
import mozilla.components.compose.browser.toolbar.concept.Action.SearchSelectorAction.Icon.DrawableIcon
import mozilla.components.compose.browser.toolbar.concept.Action.SearchSelectorAction.Icon.DrawableResIcon
import mozilla.components.compose.browser.toolbar.concept.Action.TabCounterAction
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.browser.toolbar.ui.ActionButton as ActionButtonComposable
import mozilla.components.compose.browser.toolbar.ui.AnimatedPillButton
import mozilla.components.compose.browser.toolbar.ui.LocalToolbarBaseColorScheme
import mozilla.components.compose.browser.toolbar.ui.SearchSelector
import mozilla.components.compose.browser.toolbar.ui.TabCounter
import mozilla.components.ui.icons.R as iconsR

@Composable
fun ActionContainer(
    actions: List<Action>,
    onInteraction: (BrowserToolbarEvent) -> Unit,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (action in actions) {
            when (action) {
                is ActionButtonRes -> ActionButtonResItem(action, onInteraction)
                is ActionButton -> ActionButtonItem(action, onInteraction)
                is SearchSelectorAction -> SearchSelectorItem(action, onInteraction)
                is TabCounterAction -> TabCounterItem(action, onInteraction)
                is AnimatedPillActionRes -> AnimatedPillItem(action, onInteraction)
                is ButtonGroupAction -> ButtonGroupItem(action, onInteraction)
                is ContainerBadgeAction -> ContainerBadgeItem(action, onInteraction)
            }
        }
    }
}

@Composable
private fun ContainerBadgeItem(
    action: ContainerBadgeAction,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    val baseColor = Color(action.colorArgb)
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val fgColor =
        if (isLightSurface && baseColor.luminance() > 0.4f) {
            lerp(baseColor, Color.Black, 0.3f)
        } else {
            baseColor
        }
    val pillShape = RoundedCornerShape(CONTAINER_PILL_RADIUS)

    Row(
        modifier =
            Modifier.padding(horizontal = 4.dp)
                .height(CONTAINER_PILL_HEIGHT)
                .clip(pillShape)
                .background(baseColor.copy(alpha = if (isLightSurface) 0.14f else 0.2f))
                .border(1.dp, baseColor.copy(alpha = 0.42f), pillShape)
                .clickable(role = Role.Button) { onInteraction(action.onClick) }
                .semantics(mergeDescendants = true) {
                    contentDescription = action.contentDescription
                    if (action.testTag != null) {
                        testTag = action.testTag
                    }
                }
                .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(action.drawableResId),
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(14.dp),
        )
        if (action.label.isNotBlank()) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = action.label,
                color = fgColor,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = CONTAINER_PILL_MAX_LABEL_WIDTH),
            )
        }
    }
}

private val CONTAINER_PILL_HEIGHT = 28.dp
private val CONTAINER_PILL_RADIUS = 12.dp
private val CONTAINER_PILL_MAX_LABEL_WIDTH = 84.dp

@Composable
private fun ButtonGroupItem(
    action: ButtonGroupAction,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(GROUP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        action.actions.forEachIndexed { index, child ->
            val first = index == 0
            val last = index == action.actions.lastIndex
            val emphasized = last && action.emphasizeLast
            val shape =
                RoundedCornerShape(
                    topStart = if (first) GROUP_OUTER else GROUP_INNER,
                    bottomStart = if (first) GROUP_OUTER else GROUP_INNER,
                    topEnd = if (last) GROUP_OUTER else GROUP_INNER,
                    bottomEnd = if (last) GROUP_OUTER else GROUP_INNER,
                )
            Box(
                modifier =
                    Modifier.size(width = GROUP_ITEM_WIDTH, height = GROUP_ITEM_HEIGHT)
                        .clip(shape)
                        .background(if (emphasized) colors.primary else colors.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalToolbarBaseColorScheme provides (LocalToolbarBaseColorScheme.current ?: colors)) {
                    MaterialTheme(colorScheme = if (emphasized) colors.copy(onSurface = colors.onPrimary) else colors) {
                        ActionContainer(actions = listOf(child), onInteraction = onInteraction)
                    }
                }
            }
        }
    }
}

private val GROUP_GAP = 3.dp
private val GROUP_OUTER = 24.dp
private val GROUP_INNER = 8.dp
private val GROUP_ITEM_WIDTH = 46.dp
private val GROUP_ITEM_HEIGHT = 48.dp
private val EMPHASIZED_SIZE = 36.dp

@Composable
private fun ActionButtonResItem(
    action: ActionButtonRes,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    if (action.emphasized) {
        val colors = MaterialTheme.colorScheme
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier =
                    Modifier.size(EMPHASIZED_SIZE)
                        .background(
                            color = if (action.state == State.ACTIVE) colors.primary else colors.primaryContainer,
                            shape = CircleShape,
                        )
            )
            val content = if (action.state == State.ACTIVE) colors.onPrimary else colors.onPrimaryContainer
            CompositionLocalProvider(LocalToolbarBaseColorScheme provides (LocalToolbarBaseColorScheme.current ?: colors)) {
                MaterialTheme(colorScheme = colors.copy(onSurface = content, tertiary = content)) {
                    ActionButtonResContent(action, onInteraction)
                }
            }
        }
    } else {
        ActionButtonResContent(action, onInteraction)
    }
}

@Composable
private fun ActionButtonResContent(
    action: ActionButtonRes,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    action.iconDrawable()?.let {
        ActionButtonComposable(
            icon = it,
            contentDescription = stringResource(action.contentDescription),
            state = action.state,
            onClick = action.onClick,
            highlighted = action.highlighted,
            onLongClick = action.onLongClick,
            onInteraction = { event -> onInteraction(event) },
            testTag = action.testTag,
        )
    }
}

@Composable
private fun ActionButtonItem(
    action: ActionButton,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    action.iconDrawable()?.let {
        ActionButtonComposable(
            icon = it,
            contentDescription = action.contentDescription,
            state = action.state,
            onClick = action.onClick,
            highlighted = action.highlighted,
            onLongClick = action.onLongClick,
            onInteraction = { event -> onInteraction(event) },
            testTag = action.testTag,
        )
    }
}

@Composable
private fun SearchSelectorItem(
    action: SearchSelectorAction,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    SearchSelector(
        icon = action.iconDrawable(),
        shouldTint = (action.icon as? DrawableIcon)?.shouldTint ?: true,
        contentDescription = action.contentDescription(),
        menu = action.menu,
        onInteraction = { event -> onInteraction(event) },
        onClick = action.onClick,
    )
}

@Composable
private fun TabCounterItem(
    action: TabCounterAction,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    TabCounter(
        count = action.count,
        showPrivacyMask = action.showPrivacyMask,
        onClick = action.onClick,
        onLongClick = action.onLongClick,
        onInteraction = { event -> onInteraction(event) },
    )
}

@Composable
private fun AnimatedPillItem(
    action: AnimatedPillActionRes,
    onInteraction: (BrowserToolbarEvent) -> Unit,
) {
    key(action.textResId) {
        action.iconDrawable()?.let {
            AnimatedPillButton(
                icon = it,
                overlayIcon = action.overlayDrawable(),
                text = stringResource(action.textResId),
                contentDescription = stringResource(action.contentDescriptionResId),
                highlighted = action.highlighted,
                animated = action.animated,
                onClick = action.onClick,
                onInteraction = onInteraction,
                testTag = action.testTag,
                onAnimationFinished = action.onAnimationFinished,
            )
        }
    }
}

@Composable
private fun ActionButtonRes.iconDrawable(): Drawable? {
    val context = LocalContext.current
    val tint = MaterialTheme.colorScheme.onSurface

    return remember(this, context, tint) {
        AppCompatResources.getDrawable(context, drawableResId)?.apply { mutate().setTint(tint.toArgb()) }
    }
}

@Composable
private fun AnimatedPillActionRes.iconDrawable(): Drawable? {
    val context = LocalContext.current
    return remember(iconResId, context) {
        AppCompatResources.getDrawable(context, iconResId)
    }
}

@Composable
private fun AnimatedPillActionRes.overlayDrawable(): Drawable? {
    val context = LocalContext.current
    return remember(overlayResId, context) {
        AppCompatResources.getDrawable(context, overlayResId)
    }
}

@Composable
private fun ActionButton.iconDrawable(): Drawable? {
    val tint = MaterialTheme.colorScheme.onSurface
    return remember(this, tint) {
        when (shouldTint) {
            true -> drawable?.mutate()?.apply { setTint(tint.toArgb()) }
            false -> drawable
        }
    }
}

@Composable
@ReadOnlyComposable
private fun SearchSelectorAction.contentDescription() =
    when (contentDescription) {
        is StringContentDescription -> contentDescription.text
        is StringResContentDescription -> stringResource(contentDescription.resourceId)
    }

@Composable
private fun SearchSelectorAction.iconDrawable(): Drawable? {
    val context = LocalContext.current
    val tint = MaterialTheme.colorScheme.onSurface

    val drawable =
        remember(this, context, tint) {
            when (icon) {
                is DrawableIcon -> icon.drawable
                is DrawableResIcon ->
                    AppCompatResources.getDrawable(context, icon.resourceId)?.apply { setTint(tint.toArgb()) }
            }
        }
    return drawable
}

@PreviewLightDark
@Composable
private fun ActionContainerPreview() {
    AcornTheme {
        ActionContainer(
            actions =
                listOf(
                    SearchSelectorAction(
                        icon = DrawableResIcon(iconsR.drawable.mozac_ic_search_24),
                        contentDescription = StringContentDescription("Change search engine for this search"),
                        menu = { emptyList() },
                        onClick = null,
                    ),
                    ActionButtonRes(
                        drawableResId = iconsR.drawable.mozac_ic_microphone_24,
                        contentDescription = R.string.mozac_clear_button_description,
                        onClick = object : BrowserToolbarEvent {},
                    ),
                    ActionButton(
                        drawable =
                            AppCompatResources.getDrawable(LocalContext.current, iconsR.drawable.mozac_ic_tool_24),
                        contentDescription = stringResource(R.string.mozac_clear_button_description),
                        onClick = object : BrowserToolbarEvent {},
                    ),
                    TabCounterAction(
                        count = 1,
                        contentDescription = "",
                        showPrivacyMask = false,
                        onClick = object : BrowserToolbarEvent {},
                    ),
                    AnimatedPillActionRes(
                        iconResId = iconsR.drawable.mozac_ic_shield_checkmark_24,
                        overlayResId = iconsR.drawable.mozac_ic_globe_24,
                        textResId = R.string.mozac_clear_button_description,
                        contentDescriptionResId = R.string.mozac_clear_button_description,
                        highlighted = true,
                        onClick = object : BrowserToolbarEvent {},
                    ),
                ),
            onInteraction = {},
            modifier = Modifier.background(color = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
    }
}
