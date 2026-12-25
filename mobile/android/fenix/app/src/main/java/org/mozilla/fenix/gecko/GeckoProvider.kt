package org.mozilla.fenix.gecko

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.core.os.LocaleListCompat
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import mozilla.components.browser.engine.gecko.autofill.GeckoAutocompleteStorageDelegate
import mozilla.components.browser.engine.gecko.crash.GeckoCrashPullDelegate
import mozilla.components.browser.engine.gecko.ext.toContentBlockingSetting
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.engine.EngineSession.TrackingProtectionPolicy
import mozilla.components.concept.storage.CreditCardsAddressesStorage
import mozilla.components.concept.storage.LoginsStorage
import mozilla.components.experiment.NimbusExperimentDelegate
import mozilla.components.lib.crash.handler.CrashHandlerService
import mozilla.components.lib.crash.store.CrashAction
import mozilla.components.service.sync.autofill.GeckoCreditCardsAddressesStorageDelegate
import mozilla.components.service.sync.logins.GeckoLoginStorageDelegate
import mozilla.components.support.locale.LocaleManager
import org.mozilla.fenix.Config
import org.mozilla.fenix.components.appstate.AppAction
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.nimbus.FxNimbus
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

object GeckoProvider {
    private var runtime: GeckoRuntime? = null

    fun resolveRequestedLocales(context: Context): Array<String> {
        val tags = LinkedHashSet<String>()
        runCatching { LocaleManager.getCurrentLocale(context) }
            .getOrNull()
            ?.toLanguageTag()
            ?.takeIf { it.isNotBlank() }
            ?.let(tags::add)
        val systemLocales = LocaleListCompat.getAdjustedDefault()
        for (i in 0 until systemLocales.size()) {
            systemLocales.get(i)?.toLanguageTag()?.takeIf { it.isNotBlank() }?.let(tags::add)
        }
        if (tags.isEmpty()) {
            tags.add(Locale.getDefault().toLanguageTag())
        }
        return tags.toTypedArray()
    }

    @Synchronized
    fun getOrCreateRuntime(
        context: Context,
        autofillStorage: Lazy<CreditCardsAddressesStorage>,
        loginStorage: Lazy<LoginsStorage>,
        trackingProtectionPolicy: TrackingProtectionPolicy,
        applicationScope: CoroutineScope,
    ): GeckoRuntime {
        if (runtime == null) {
            runtime = createRuntime(context, autofillStorage, loginStorage, trackingProtectionPolicy, applicationScope)
        }

        return runtime!!
    }

    private fun createRuntime(
        context: Context,
        autofillStorage: Lazy<CreditCardsAddressesStorage>,
        loginStorage: Lazy<LoginsStorage>,
        policy: TrackingProtectionPolicy,
        applicationScope: CoroutineScope,
    ): GeckoRuntime {
        val runtimeSettings = createRuntimeSettings(context, policy)

        val settings = context.components.settings
        if (!settings.shouldUseAutoSize) {
            runtimeSettings.automaticFontSizeAdjustment = false
            val fontSize = settings.fontSizeFactor
            runtimeSettings.fontSizeFactor = fontSize
        }

        val geckoRuntime = GeckoRuntime.create(context, runtimeSettings)

        geckoRuntime.autocompleteStorageDelegate =
            GeckoAutocompleteStorageDelegate(
                GeckoCreditCardsAddressesStorageDelegate(
                    storage = autofillStorage,
                    isCreditCardAutofillEnabled = { context.components.settings.shouldAutofillCreditCardDetails },
                    isAddressAutofillEnabled = { context.components.settings.shouldAutofillAddressDetails },
                ),
                GeckoLoginStorageDelegate(
                    loginStorage = loginStorage,
                    isLoginAutofillEnabled = { context.components.settings.shouldAutofillLogins },
                ),
                applicationScope = applicationScope,
            )

        geckoRuntime.crashPullDelegate =
            GeckoCrashPullDelegate(
                dispatcher = { crashIDs ->
                    context.components.appStore.dispatch(
                        AppAction.CrashActionWrapper(CrashAction.CheckDeferred(crashIDs.toList()))
                    )
                }
            )

        return geckoRuntime
    }

    @VisibleForTesting
    internal fun createRuntimeSettings(
        context: Context,
        policy: TrackingProtectionPolicy,
    ): GeckoRuntimeSettings {
        val builder =
            GeckoRuntimeSettings.Builder()
                .locales(resolveRequestedLocales(context))
                .crashHandler(CrashHandlerService::class.java)
                .experimentDelegate(NimbusExperimentDelegate())
                .contentBlocking(
                    policy.toContentBlockingSetting(
                        queryParameterStripping = true,
                        queryParameterStrippingPrivateBrowsing = true,
                        queryParameterStrippingAllowList = "",
                        queryParameterStrippingStripList = RUFOX_STRIP_LIST,
                        bounceTrackingProtectionMode = EngineSession.BounceTrackingProtectionMode.ENABLED,
                        allowListBaselineTrackingProtection =
                            context.components.settings.strictAllowListBaselineTrackingProtection,
                        allowListConvenienceTrackingProtection =
                            context.components.settings.strictAllowListConvenienceTrackingProtection,
                        safeBrowsingGlobalCacheEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeSimulationEnabled = Config.channel.isNightlyOrDebug,
                        safeBrowsingRealTimeSimulationHitProbability = 5,
                        safeBrowsingRealTimeSimulationCacheTTLSec = 300,
                        safeBrowsingRealTimeSimulationNegativeCacheEnabled = false,
                        safeBrowsingRealTimeSimulationNegativeCacheTTLSec = 300,
                    ).apply {
                        setSafeBrowsingProviders(
                            ContentBlocking.GOOGLE_LEGACY_SAFE_BROWSING_PROVIDER,
                            ContentBlocking.SafeBrowsingProvider.from(ContentBlocking.GOOGLE_SAFE_BROWSING_PROVIDER)
                                .dataSharingUrl("")
                                .dataSharingEnabled(false)
                                .build(),
                            ContentBlocking.GOOGLE_SAFE_BROWSING_V5_PROVIDER,
                        )
                    }
                )
                .consoleOutput(context.components.settings.enableGeckoLogs)
                .debugLogging(Config.channel.isDebug || context.components.settings.enableGeckoLogs)
                .aboutConfigEnabled(
                    Config.channel.isBeta || Config.channel.isNightlyOrDebug ||
                        context.components.settings.rufoxAboutConfigEnabled,
                )
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .translationsOfferPopup(context.components.settings.offerTranslation)
                .crashPullNeverShowAgain(context.components.settings.crashPullNeverShowAgain)
                .setSameDocumentNavigationOverridesLoadType(
                    FxNimbus.features.sameDocumentNavigationOverridesLoadType.value().enabled
                )
                .setSameDocumentNavigationOverridesLoadTypeForceDisable(
                    FxNimbus.features.sameDocumentNavigationOverridesLoadType.value().forceDisableUri
                )
                .isolatedProcessEnabled(context.components.settings.isIsolatedProcessEnabled)
                .appZygoteProcessEnabled(context.components.settings.isAppZygoteEnabled)

        if (FxNimbus.features.fission.value().shouldUseNimbus) {
            builder.fissionEnabled(FxNimbus.features.fission.value().enabled)
        }

        return builder.build()
    }
}

private const val RUFOX_STRIP_LIST =
    "fbclid,gclid,gclsrc,dclid,gbraid,wbraid,msclkid,yclid,ysclid,_openstat,twclid,ttclid,igshid,li_fat_id," +
        "mc_cid,mc_eid,_hsenc,_hsmi,__hssc,__hstc,__hsfp,hsCtaTracking,mkt_tok,oly_anon_id,oly_enc_id,vero_id," +
        "vero_conv,s_cid,epik,rb_clickid,utm_source,utm_medium,utm_campaign,utm_term,utm_content,utm_id"
