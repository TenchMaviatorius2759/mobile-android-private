package mozilla.components.compose.browser.toolbar.concept

import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarEvent
import mozilla.components.compose.browser.toolbar.store.BrowserToolbarInteraction.BrowserToolbarMenu

sealed class Action {
    data class ActionButtonRes(
        @param:DrawableRes val drawableResId: Int,
        @param:StringRes val contentDescription: Int,
        val state: ActionButton.State = ActionButton.State.DEFAULT,
        val highlighted: Boolean = false,
        val onClick: BrowserToolbarInteraction,
        val onLongClick: BrowserToolbarInteraction? = null,
        val testTag: String? = null,
        val emphasized: Boolean = false,
    ) : Action()

    data class ButtonGroupAction(
        val actions: List<Action>,
        val emphasizeLast: Boolean = true,
    ) : Action()

    data class ActionButton(
        val drawable: Drawable?,
        val shouldTint: Boolean = true,
        val contentDescription: String,
        val state: State = State.DEFAULT,
        val highlighted: Boolean = false,
        val onClick: BrowserToolbarInteraction,
        val onLongClick: BrowserToolbarInteraction? = null,
        val testTag: String? = null,
    ) : Action() {

        enum class State {
            DEFAULT,
            DISABLED,
            ACTIVE,
        }
    }

    data class SearchSelectorAction(
        val icon: Icon,
        val contentDescription: ContentDescription,
        val menu: BrowserToolbarMenu,
        val onClick: BrowserToolbarEvent?,
    ) : Action() {

        sealed interface Icon {
            data class DrawableIcon(
                val drawable: Drawable,
                val shouldTint: Boolean = true,
            ) : Icon

            @JvmInline value class DrawableResIcon(@param:DrawableRes val resourceId: Int) : Icon
        }

        sealed interface Text {
            @JvmInline value class StringText(val text: String) : Text

            @JvmInline value class StringResText(@param:StringRes val resourceId: Int) : Text
        }

        sealed interface ContentDescription {
            @JvmInline value class StringContentDescription(val text: String) : ContentDescription

            @JvmInline
            value class StringResContentDescription(@param:StringRes val resourceId: Int) : ContentDescription
        }
    }

    data class TabCounterAction(
        val count: Int,
        val contentDescription: String,
        val showPrivacyMask: Boolean,
        val onClick: BrowserToolbarEvent,
        val onLongClick: BrowserToolbarInteraction? = null,
    ) : Action()

    data class AnimatedPillActionRes(
        @param:DrawableRes val iconResId: Int,
        @param:DrawableRes val overlayResId: Int,
        @param:StringRes val textResId: Int,
        @param:StringRes val contentDescriptionResId: Int,
        val animated: Boolean = true,
        val highlighted: Boolean = false,
        val onClick: BrowserToolbarInteraction,
        val testTag: String? = null,
        val onAnimationFinished: BrowserToolbarEvent? = null,
    ) : Action()

    data class ContainerBadgeAction(
        @param:DrawableRes val drawableResId: Int,
        val label: String,
        val colorArgb: Int,
        val contentDescription: String,
        val onClick: BrowserToolbarEvent,
        val testTag: String? = null,
    ) : Action()
}
