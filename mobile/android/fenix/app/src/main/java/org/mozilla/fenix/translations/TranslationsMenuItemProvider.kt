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

class TranslationsMenuItemProvider(
    private val browserStore: BrowserStore,
    private val target: MenuTarget,
    translationsSettings: TranslationsEnabledSettings,
    scope: CoroutineScope,
    private val isFeatureEnabled: Boolean = FxNimbus.features.translations.value().mainFlowBrowserMenuEnabled,
    private val externalTranslation: RufoxExternalTranslation? = null,
    private val rufoxOptions: RufoxTranslateOptions? = null,
    private val showOptionsAsPrimaryAction: Boolean = false,
    private val onLocalTranslate: ((String) -> Unit)? = null,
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
                    initialValue = listOfNotNull(browserStore.state.translationsItem(isEnabled = true)),
                )
        }

    private fun BrowserState.translationsItem(isEnabled: Boolean): MenuItem? {
        if (!isEnabled || !isFeatureEnabled || translationEngine.isEngineSupported != true) return null

        val tab = target.browserSessionFrom(this) ?: return null
        val isWebPage = tab.content.url.startsWith("https://") || tab.content.url.startsWith("http://")
        val canTranslate = !tab.isReaderViewActive() && !tab.content.isPdf

        return when (tab.translationsState.isTranslated) {
            true -> translatedItem(language = translatedLanguage(tab)).withOptions(usesSiteTile = isWebPage)
            else -> translatableItem(canTranslate).withOptions(usesSiteTile = isWebPage && canTranslate)
        }
    }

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
        val localTranslate = onLocalTranslate
        if (localTranslate != null) {
            menu.dismiss()
            localTranslate(tabId)
        } else {
            menu.navigate(MenuFragmentDirections.actionMenuFragmentToTranslationsDialogFragment(sessionId = tabId))
        }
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

internal data object RufoxExternalTranslateRequested : MenuEvent

internal data object RufoxTranslateOptionsRequested : MenuEvent

class RufoxTranslateOptions(val show: (String?) -> Unit)

private fun SessionState.isReaderViewActive() = (this as? TabSessionState)?.readerState?.active == true
