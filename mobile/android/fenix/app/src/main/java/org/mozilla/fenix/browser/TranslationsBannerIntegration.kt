package org.mozilla.fenix.browser

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.isVisible
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import mozilla.components.browser.state.action.TranslationsAction
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.lib.state.ext.flowScoped
import mozilla.components.lib.state.ext.observeAsComposableState
import mozilla.components.lib.state.helpers.AbstractBinding
import mozilla.components.support.utils.KeyboardState
import mozilla.components.support.utils.keyboardAsState
import org.mozilla.fenix.R
import org.mozilla.fenix.browser.store.BrowserScreenState
import org.mozilla.fenix.browser.store.BrowserScreenStore
import org.mozilla.fenix.databinding.FragmentBrowserBinding
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.translations.RufoxTranslationProvider
import org.mozilla.fenix.translations.TranslationToolbar
import org.mozilla.fenix.utils.Settings

class TranslationsBannerIntegration(
    private val settings: Settings,
    private val browserStore: BrowserStore,
    private val browserScreenStore: BrowserScreenStore,
    private val binding: FragmentBrowserBinding,
    private val onExpand: () -> Unit = {},
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) : AbstractBinding<BrowserScreenState>(browserScreenStore, mainDispatcher) {

    private var browserFlowScope: CoroutineScope? = null
    private var dismissedSessionKey: String? = null

    private val translationsBanner: ComposeView?
        get() = (binding.root.findViewById<View>(R.id.translationsBanner) as? ComposeView)

    override fun stop() {
        super.stop()
        closeBrowserFlowScope()
    }

    override suspend fun onState(flow: Flow<BrowserScreenState>) {
        combine(
            flow.map { it.pageTranslationStatus },
            browserStore.stateFlow.map { state ->
                val tab = state.selectedTab
                val ts = tab?.translationsState
                BannerTabSnapshot(
                    tabId = tab?.id,
                    url = tab?.content?.url,
                    isTranslated = ts?.isTranslated == true,
                    isProcessing = ts?.isTranslateProcessing == true,
                    hasDisplayError = ts?.translationError?.displayError == true,
                )
            },
        ) { status, tab ->
            val isVisibleState =
                status.isTranslated ||
                    status.isTranslateProcessing ||
                    tab.isTranslated ||
                    tab.isProcessing ||
                    tab.hasDisplayError
            Pair(tab, isVisibleState)
        }
            .distinctUntilChanged()
            .collect { (tab, isVisibleState) ->
                val sessionKey = "${tab.tabId}:${tab.url}"
                if (tab.isProcessing) {
                    dismissedSessionKey = null
                }
                val isLocalProvider =
                    RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider) ==
                        RufoxTranslationProvider.FIREFOX
                if (isVisibleState && isLocalProvider && dismissedSessionKey != sessionKey) {
                    observeFullScreenMediaState()
                    getViewOrInflate().let { banner ->
                        banner.isVisible = true
                        banner.behavior =
                            TranslationsBannerBehavior(
                                context = banner.context,
                                isAddressBarAtBottom = settings.shouldUseBottomToolbar,
                                isNavBarShown = settings.shouldUseExpandedToolbar,
                            )
                    }
                } else {
                    if (!isVisibleState) {
                        dismissedSessionKey = null
                    }
                    closeBrowserFlowScope()
                    dismissBanner()
                }
            }
    }

    private fun observeFullScreenMediaState() {
        if (browserFlowScope != null) return
        browserFlowScope =
            browserStore.flowScoped(dispatcher = mainDispatcher) { flow ->
                flow
                    .map { state -> state.selectedTab?.mediaSessionState }
                    .distinctUntilChangedBy { it?.fullscreen }
                    .collect { mediaSessionState ->
                        val isInFullScreen = mediaSessionState?.fullscreen == true
                        translationsBanner?.apply {
                            isVisible = !isInFullScreen
                            if (!isInFullScreen) {
                                (behavior as? TranslationsBannerBehavior)?.forceExpand(this)
                            }
                        }
                    }
            }
    }

    private fun closeBrowserFlowScope() {
        browserFlowScope?.cancel()
        browserFlowScope = null
    }

    private fun dismissBanner() {
        translationsBanner?.apply {
            isVisible = false
            behavior = null
            disposeComposition()
        }
    }

    @Composable
    private fun TranslationsBannerHost() {
        val status = browserScreenStore.observeAsComposableState { it.pageTranslationStatus }.value
        val tab = browserStore.observeAsComposableState { it.selectedTab }.value
        val tabTranslations = tab?.translationsState
        val isProcessing = status.isTranslateProcessing || tabTranslations?.isTranslateProcessing == true
        val isTranslated = status.isTranslated || tabTranslations?.isTranslated == true
        val hasError = !isProcessing && !isTranslated && tabTranslations?.translationError?.displayError == true
        val sourceLanguage = status.fromSelectedLanguage?.localizedDisplayName.orEmpty()
        val targetLanguage = status.toSelectedLanguage?.localizedDisplayName.orEmpty()

        val keyboardState by keyboardAsState()
        val isKeyboardVisible = keyboardState == KeyboardState.Opened

        if (!isKeyboardVisible && (isProcessing || isTranslated || hasError)) {
            val label =
                when {
                    isProcessing -> stringResource(R.string.rufox_translate_in_progress)
                    hasError -> stringResource(R.string.rufox_translate_failed)
                    sourceLanguage.isNotEmpty() && targetLanguage.isNotEmpty() ->
                        stringResource(
                            R.string.translation_toolbar_translated_from_and_to,
                            sourceLanguage,
                            targetLanguage,
                        )
                    else -> stringResource(R.string.rufox_translate_done)
                }
            val actionLabel =
                when {
                    isTranslated -> stringResource(R.string.rufox_translate_show_original)
                    hasError -> stringResource(R.string.rufox_translate_again)
                    else -> null
                }
            val onAction: (() -> Unit)? =
                when {
                    isTranslated -> {
                        {
                            tab?.id?.let { id ->
                                browserStore.dispatch(TranslationsAction.TranslateRestoreAction(tabId = id))
                            }
                        }
                    }
                    hasError -> {
                        {
                            binding.root.context.components.core.rufoxPageTranslator.toggleLocal(
                                browserStore = browserStore,
                                tabId = tab?.id,
                            )
                        }
                    }
                    else -> null
                }
            FirefoxTheme {
                TranslationToolbar(
                    label = label,
                    isProcessing = isProcessing,
                    isError = hasError,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    onExpand = onExpand,
                    onClose = {
                        if (isProcessing) {
                            tab?.id?.let { id ->
                                browserStore.dispatch(TranslationsAction.TranslateRestoreAction(tabId = id))
                            }
                        } else {
                            dismissedSessionKey = "${tab?.id}:${tab?.content?.url}"
                        }
                        closeBrowserFlowScope()
                        dismissBanner()
                    },
                )
            }
        }
    }

    private fun getViewOrInflate() =
        binding.root.findViewById(R.id.translationsBanner)
            ?: binding.translationsBannerStub.inflate().also {
                (it as? ComposeView)?.apply {
                    setContent { TranslationsBannerHost() }
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                }
            }

    private var View.behavior: CoordinatorLayout.Behavior<View>?
        get() = (layoutParams as? CoordinatorLayout.LayoutParams)?.behavior
        set(value) {
            (layoutParams as? CoordinatorLayout.LayoutParams)?.behavior = value
        }

    private data class BannerTabSnapshot(
        val tabId: String?,
        val url: String?,
        val isTranslated: Boolean,
        val isProcessing: Boolean,
        val hasDisplayError: Boolean,
    )
}
