package org.mozilla.fenix.browser

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import org.mozilla.fenix.translations.RufoxExternalTranslationPhase
import org.mozilla.fenix.translations.RufoxTranslationProvider
import org.mozilla.fenix.translations.TranslationToolbar
import org.mozilla.fenix.translations.rufoxLanguageDisplayName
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

    private val translator
        get() = binding.root.context.components.core.rufoxPageTranslator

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
            translator.externalStatus,
        ) { status, tab, external ->
            val matchedExternal = external?.takeIf { !tab.url.isNullOrEmpty() && it.url == tab.url }
            val isLocalProvider =
                RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider) ==
                    RufoxTranslationProvider.FIREFOX
            val localVisible =
                status.isTranslated ||
                    status.isTranslateProcessing ||
                    tab.isTranslated ||
                    tab.isProcessing ||
                    (isLocalProvider && tab.hasDisplayError)
            val isProcessing =
                matchedExternal?.phase == RufoxExternalTranslationPhase.TRANSLATING ||
                    status.isTranslateProcessing ||
                    tab.isProcessing
            val isVisibleState = matchedExternal != null || localVisible
            BannerVisibilityState(
                tabId = tab.tabId,
                url = tab.url,
                isVisible = isVisibleState,
                isProcessing = isProcessing,
            )
        }
            .distinctUntilChanged()
            .collect { state ->
                val sessionKey = "${state.tabId}:${state.url}"
                if (state.isProcessing) {
                    dismissedSessionKey = null
                }
                if (state.isVisible && dismissedSessionKey != sessionKey) {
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
                    if (!state.isVisible) {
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
        val externalStatus by translator.externalStatus.collectAsState()

        val tabId = tab?.id
        val tabUrl = tab?.content?.url
        val matchedExternal = externalStatus?.takeIf { !tabUrl.isNullOrEmpty() && it.url == tabUrl }

        val tabTranslations = tab?.translationsState
        val isLocalProvider =
            RufoxTranslationProvider.fromId(settings.rufoxTranslationProvider) ==
                RufoxTranslationProvider.FIREFOX

        val isProcessing: Boolean
        val isTranslated: Boolean
        val hasError: Boolean
        val activeProvider: RufoxTranslationProvider
        val targetLangName: String
        val sourceLangName: String

        if (matchedExternal != null) {
            isProcessing = matchedExternal.phase == RufoxExternalTranslationPhase.TRANSLATING
            isTranslated = matchedExternal.phase == RufoxExternalTranslationPhase.TRANSLATED
            hasError = matchedExternal.phase == RufoxExternalTranslationPhase.ERROR
            activeProvider = matchedExternal.provider
            targetLangName = rufoxLanguageDisplayName(matchedExternal.targetLanguage)
            sourceLangName = ""
        } else {
            isProcessing = status.isTranslateProcessing || tabTranslations?.isTranslateProcessing == true
            isTranslated = status.isTranslated || tabTranslations?.isTranslated == true
            hasError =
                !isProcessing &&
                    !isTranslated &&
                    isLocalProvider &&
                    tabTranslations?.translationError?.displayError == true
            activeProvider = RufoxTranslationProvider.FIREFOX
            sourceLangName = status.fromSelectedLanguage?.localizedDisplayName.orEmpty()
            targetLangName =
                status.toSelectedLanguage?.localizedDisplayName?.takeIf { it.isNotEmpty() }
                    ?: rufoxLanguageDisplayName(translator.effectiveTargetLanguage())
        }

        val keyboardState by keyboardAsState()
        val isKeyboardVisible = keyboardState == KeyboardState.Opened

        if (!isKeyboardVisible && (isProcessing || isTranslated || hasError)) {
            val label =
                when {
                    isProcessing -> stringResource(R.string.rufox_translate_in_progress)
                    hasError -> stringResource(R.string.rufox_translate_failed)
                    sourceLangName.isNotEmpty() && targetLangName.isNotEmpty() ->
                        stringResource(
                            R.string.rufox_translate_from_to_short,
                            sourceLangName,
                            targetLangName,
                        )
                    else -> stringResource(R.string.rufox_translate_done)
                }
            val providerShort = stringResource(activeProvider.shortTitle)
            val subtitle =
                stringResource(
                    R.string.rufox_translate_banner_subtitle,
                    providerShort,
                    targetLangName,
                )
            val actionLabel =
                when {
                    isTranslated -> stringResource(R.string.rufox_translate_original_short)
                    hasError -> stringResource(R.string.rufox_translate_retry)
                    else -> null
                }
            val onAction: (() -> Unit)? =
                when {
                    isTranslated -> {
                        {
                            translator.restoreCurrent(browserStore, tabId)
                        }
                    }
                    hasError -> {
                        {
                            if (activeProvider == RufoxTranslationProvider.FIREFOX) {
                                translator.translateLocal(browserStore, tabId)
                            } else {
                                translator.translateExternal(tabUrl)
                            }
                        }
                    }
                    else -> null
                }
            FirefoxTheme {
                TranslationToolbar(
                    label = label,
                    subtitle = subtitle,
                    isProcessing = isProcessing,
                    isError = hasError,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    onExpand = onExpand,
                    onClose = {
                        when {
                            isProcessing -> translator.restoreCurrent(browserStore, tabId)
                            hasError && matchedExternal != null -> translator.clearExternalStatus()
                            else -> dismissedSessionKey = "$tabId:$tabUrl"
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

    private data class BannerVisibilityState(
        val tabId: String?,
        val url: String?,
        val isVisible: Boolean,
        val isProcessing: Boolean,
    )
}
