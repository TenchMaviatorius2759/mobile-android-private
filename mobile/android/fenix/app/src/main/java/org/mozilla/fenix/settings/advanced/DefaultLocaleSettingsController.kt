package org.mozilla.fenix.settings.advanced

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.annotation.VisibleForTesting
import java.util.Locale
import mozilla.components.browser.state.action.SearchAction
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.support.locale.LocaleManager
import mozilla.components.support.locale.LocaleUseCases
import org.mozilla.fenix.FenixApplication
import org.mozilla.fenix.gecko.GeckoProvider
import org.mozilla.fenix.nimbus.FxNimbus

interface LocaleSettingsController {
    fun handleLocaleSelected(locale: Locale)

    fun handleSearchQueryTyped(query: String)

    fun handleDefaultLocaleSelected()
}

class DefaultLocaleSettingsController(
    private val activity: Activity,
    private val localeSettingsStore: LocaleSettingsStore,
    private val browserStore: BrowserStore,
    private val localeUseCase: LocaleUseCases,
) : LocaleSettingsController {

    override fun handleLocaleSelected(locale: Locale) {
        if (localeSettingsStore.state.selectedLocale == locale && !LocaleManager.isDefaultLocaleSelected(activity)) {
            return
        }
        localeSettingsStore.dispatch(LocaleSettingsAction.Select(locale))
        browserStore.dispatch(SearchAction.RefreshSearchEnginesAction)
        updateLocale(locale)
        updateBaseConfiguration(activity, locale)
        syncGeckoLocales()

        FxNimbus.features.nimbusValidation.withCachedValue(null)
        recreateActivity()
    }

    override fun handleDefaultLocaleSelected() {
        if (LocaleManager.isDefaultLocaleSelected(activity)) {
            return
        }
        localeSettingsStore.dispatch(LocaleSettingsAction.Select(localeSettingsStore.state.localeList[0]))
        browserStore.dispatch(SearchAction.RefreshSearchEnginesAction)
        resetToSystemDefault()
        updateBaseConfiguration(activity, localeSettingsStore.state.localeList[0])
        syncGeckoLocales()

        FxNimbus.features.nimbusValidation.withCachedValue(null)
        recreateActivity()
    }

    override fun handleSearchQueryTyped(query: String) {
        localeSettingsStore.dispatch(LocaleSettingsAction.Search(query))
    }

    private fun syncGeckoLocales() {
        val app = activity.applicationContext as? FenixApplication ?: return
        app.components.core.geckoRuntime.settings.locales = GeckoProvider.resolveRequestedLocales(activity)
    }

    @VisibleForTesting
    internal fun recreateActivity() {
        activity.recreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            activity.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION") activity.overridePendingTransition(0, 0)
        }
    }

    @VisibleForTesting
    internal fun updateLocale(locale: Locale) {
        LocaleManager.setNewLocale(activity, localeUseCase, locale)
    }

    @VisibleForTesting
    internal fun resetToSystemDefault() {
        LocaleManager.resetToSystemDefault(activity, localeUseCase)
    }

    @Suppress("Deprecation")
    fun updateBaseConfiguration(context: Context, locale: Locale) {
        val resources = context.applicationContext.resources
        val config = resources.configuration
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        resources.updateConfiguration(config, resources.displayMetrics)
    }
}
