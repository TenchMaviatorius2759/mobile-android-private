/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.translations

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.SessionState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.compose.base.text.Text
import mozilla.components.compose.menu.data.MenuItem
import mozilla.components.compose.menu.data.MenuItemActionButton
import mozilla.components.compose.menu.data.MenuItemBadge
import mozilla.components.compose.menu.data.MenuItemTitle
import mozilla.components.compose.menu.data.StandardMenuItem
import mozilla.components.compose.menu.store.MenuEvent
import mozilla.components.compose.menu.ui.MenuItemIconRes
import mozilla.components.compose.menu.ui.MenuItemState
import mozilla.components.concept.engine.translate.findLanguage
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.components.menu.MenuFragmentDirections
import org.mozilla.fenix.components.menu.MenuHost
import org.mozilla.fenix.components.menu.MenuItemProvider
import org.mozilla.fenix.components.menu.MenuTarget
import org.mozilla.fenix.components.menu.store.MenuAction
import org.mozilla.fenix.nimbus.FxNimbus

/**
 * [MenuItemProvider] for the menu item allowing to translate the current page.
 *
 * Shown only where translating is actually available, and showing the language the page is already translated to.
 *
 * @param browserStore [BrowserStore] used to know whether the current page can be or already is translated, and to get
 *   the current page to translate.
 * @param target [MenuTarget] for which this menu item would be shown for.
 * @param translationsSettings [TranslationsEnabledSettings] whether the user turned translations off.
 * @param scope [CoroutineScope] used to keep the item up to date for as long as it can be shown.
 * @param isFeatureEnabled whether the translations feature is enabled.
 * @param showOptionsAsPrimaryAction Whether the browser menu already offers translation in the site header.
 */
class TranslationsMenuItemProvider(
    private val browserStore: BrowserStore,
    private val target: MenuTarget,
    translationsSettings: TranslationsEnabledSettings,
    scope: CoroutineScope,
    private val isFeatureEnabled: Boolean = FxNimbus.features.translations.value().mainFlowBrowserMenuEnabled,
    private val externalTranslation: RufoxExternalTranslation? = null,
    private val rufoxOptions: RufoxTranslateOptions? = null,
    private val showOptionsAsPrimaryAction: Boolean = false,
) : MenuItemProvider {
    override val itemsFlow: StateFlow<List<MenuItem>> =
        if (target == MenuTarget.CustomizeMenu) {
            MutableStateFlow(listOf(if (showOptionsAsPrimaryAction) OPTIONS_MENU_ITEM else DEFAULT_MENU_ITEM))
        } else if (externalTranslation != null) {
            val url = target.browserSessionFrom(browserStore.state)?.content?.url
            MutableStateFlow(
                listOfNotNull(
                    DEFAULT_MENU_ITEM.copy(onClickEvent = RufoxExternalTranslateRequested)
                        .withOptions(usesSiteTile = true)
                        .takeIf { externalTranslation.canTranslate(url) }
                )
            )
        } else {
            combine(browserStore.stateFlow, translationsSettings.isEnabled) { state, isEnabled ->
                    listOfNotNull(state.translationsItem(isEnabled = isEnabled))
                }
                .stateIn(
                    scope = scope,
                    started = SharingStarted.Eagerly,
                    // Whether the user turned translations off is only known after reading it from disk, until then
                    // they are assumed to still be on - as in the menu this replaces. Nothing is shown anyway for as
                    // long as the engine has not reported that it supports this device.
                    initialValue = listOfNotNull(browserStore.state.translationsItem(isEnabled = true)),
                )
        }

    /** Translating is only offered for a page that can be translated, and to a user that has the feature enabled. */
    private fun BrowserState.translationsItem(isEnabled: Boolean): MenuItem? {
        if (!isEnabled || !isFeatureEnabled || translationEngine.isEngineSupported != true) return null

        val tab = target.browserSessionFrom(this) ?: return null
        val isWebPage = tab.content.url.startsWith("https://") || tab.content.url.startsWith("http://")
        val canTranslate = !tab.isReaderViewActive() && !tab.content.isPdf

        return when (tab.translationsState.isTranslated) {
            true -> translatedItem(language = translatedLanguage(tab)).withOptions(usesSiteTile = isWebPage)
            // Reader view shows a stripped down version of the page and a PDF is not a page at all.
            else -> translatableItem(canTranslate).withOptions(usesSiteTile = isWebPage && canTranslate)
        }
    }

    /** The language the current page was translated to, named the way the user would name it. */
    private fun BrowserState.translatedLanguage(tab: SessionState): String? {
        val translatedTo =
            tab.translationsState.translationEngineState?.requestedTranslationPair?.toLanguage ?: return null

        return translationEngine.supportedLanguages?.findLanguage(translatedTo)?.localizedDisplayName
    }

    override fun handles(event: MenuEvent) =
        event == MenuAction.Navigate.Translate ||
            event == RufoxExternalTranslateRequested ||
            event == RufoxTranslateOptionsRequested

    private fun StandardMenuItem.withOptions(usesSiteTile: Boolean): StandardMenuItem =
        when {
            rufoxOptions == null -> this
            showOptionsAsPrimaryAction && usesSiteTile -> OPTIONS_MENU_ITEM
            else ->
                copy(
                    actionButton =
                        MenuItemActionButton(
                            icon = iconsR.drawable.mozac_ic_settings_24,
                            contentDescription = Text.Resource(R.string.rufox_translate_options),
                            onClickEvent = RufoxTranslateOptionsRequested,
                            showDivider = true,
                        )
                )
        }

    override fun onEvent(event: MenuEvent, menu: MenuHost) {
        if (event == RufoxTranslateOptionsRequested) {
            val url = target.browserSessionFrom(browserStore.state)?.content?.url
            menu.dismiss()
            rufoxOptions?.show(url)
            return
        }
        if (event == RufoxExternalTranslateRequested) {
            val session = target.browserSessionFrom(browserStore.state) ?: return
            menu.dismiss()
            externalTranslation?.open(session)
            return
        }

        val tabId = target.browserSessionFrom(browserStore.state)?.id ?: return

        menu.navigate(MenuFragmentDirections.actionMenuFragmentToTranslationsDialogFragment(sessionId = tabId))
    }

    private fun translatedItem(language: String?) =
        DEFAULT_MENU_ITEM.copy(
            title = MenuItemTitle(Text.Resource(R.string.browser_menu_translated)),
            icon = MenuItemIconRes(iconsR.drawable.mozac_ic_translate_active_24),
            onClickEvent = MenuAction.Navigate.Translate,
            badge = language?.let { MenuItemBadge(text = Text.String(it), state = MenuItemState.ACTIVE) },
            state = MenuItemState.ACTIVE,
        )

    private fun translatableItem(canTranslate: Boolean) =
        DEFAULT_MENU_ITEM.copy(
            onClickEvent = MenuAction.Navigate.Translate,
            state =
                when (canTranslate) {
                    true -> MenuItemState.DEFAULT
                    else -> MenuItemState.DISABLED
                },
        )

    companion object {
        private val DEFAULT_MENU_ITEM =
            StandardMenuItem(
                title = MenuItemTitle(Text.Resource(R.string.browser_menu_translate_page_2)),
                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_translate_24),
            )

        private val OPTIONS_MENU_ITEM =
            StandardMenuItem(
                title = MenuItemTitle(Text.Resource(R.string.rufox_translate_options)),
                icon = MenuItemIconRes(iconsR.drawable.mozac_ic_settings_24),
                onClickEvent = RufoxTranslateOptionsRequested,
            )
    }
}

/** Menu event for translating the page with the external provider chosen in settings. */
internal data object RufoxExternalTranslateRequested : MenuEvent

/** Menu event for the translator options behind the gear next to "Translate". */
internal data object RufoxTranslateOptionsRequested : MenuEvent

/**
 * Opens the translator options for a page.
 *
 * @param show Called with the address of the page the menu was opened on.
 */
class RufoxTranslateOptions(val show: (String?) -> Unit)

private fun SessionState.isReaderViewActive() = (this as? TabSessionState)?.readerState?.active == true
