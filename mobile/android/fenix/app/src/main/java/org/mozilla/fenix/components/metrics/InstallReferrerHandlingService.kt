/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components.metrics

import android.content.Context
import androidx.annotation.VisibleForTesting
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mozilla.components.support.base.log.logger.Logger
import org.mozilla.fenix.distributions.DistributionIdManager
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.nimbus.FxNimbus

private const val GCLID_PREFIX = "gclid="
private const val ADJUST_REFTAG_PREFIX = "adjust_reftag="

/**
 * A service that fetches the install referrer and stores it for use after the user accepts the Terms of Service.
 *
 * **WARNING:** This service IS started before the user accepts the Terms of Service. Do NOT use the stored
 * [InstallReferrerHandlingService.response] in any code path that fires telemetry or makes network calls until after
 * ToS is accepted.
 *
 * @param context The application context.
 * @param scope Coroutine scope used to launch background work.
 */
class InstallReferrerHandlingService(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO),
) {
    private val logger = Logger("InstallReferrerHandlingService")

    /**
     * Rufox ships without the Google Play Install Referrer library, so there is no referrer to
     * read: install attribution and the marketing onboarding it would unlock are simply off.
     */
    fun start() {
        context.components.settings.shouldShowMarketingOnboarding = false
    }

    /**
     * Companion object responsible for determine if a install referrer response should result in showing the marketing
     * onboarding flow.
     */
    companion object {
        private val marketingPrefixes = listOf(GCLID_PREFIX, ADJUST_REFTAG_PREFIX)

        /**
         * The raw install referrer string. Only read this after the user has accepted ToS — do not use it to trigger
         * telemetry or network calls before consent is given.
         */
        var response: String? = null

        @VisibleForTesting
        internal fun isMetaAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) {
                return false
            }

            val utmParams = UTMParams.parseUTMParameters(installReferrerResponse)
            return MetaParams.extractMetaAttribution(utmParams.content) != null
        }

        private const val ADJUST_EXTERNAL_CLICK_ID = "adjust_external_click_id"
        private val TIKTOK_EXTERNAL_CLICK_ID_PREFIXES = listOf("E.C.P.C", "E_C_P_C")
        private const val REDDIT_EXTERNAL_CLICK_ID_PREFIX = "reddit_"
        private const val REDDIT_UTM_SOURCE = "reddit"
        private const val X_TWITTER_UTM_SOURCE = "x"
        private const val MOLOCO_EXTERNAL_CLICK_ID_PREFIX = "moloco_"
        private const val RAKUTEN_UTM_SOURCE = "rakuten"
        private const val SKYFLAG_UTM_SOURCE = "skyflag"
        private const val QUORA_UTM_SOURCE = "quora"

        private fun decodeInstallReferrer(installReferrerResponse: String): String =
            try {
                URLDecoder.decode(installReferrerResponse, "UTF-8")
            } catch (e: IllegalArgumentException) {
                Logger.error("decodeInstallReferrer() - bad installReferrerResponse", e)

                installReferrerResponse
            }

        @VisibleForTesting
        internal fun isTikTokAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            val clickId = UTMParams.parseInstallReferrer(decoded)[ADJUST_EXTERNAL_CLICK_ID] ?: return false

            return TIKTOK_EXTERNAL_CLICK_ID_PREFIXES.any { clickId.startsWith(it, ignoreCase = true) }
        }

        @VisibleForTesting
        internal fun isRedditAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            if (UTMParams.parseUTMParameters(decoded).source.equals(REDDIT_UTM_SOURCE, ignoreCase = true)) {
                return true
            }

            val clickId = UTMParams.parseInstallReferrer(decoded)[ADJUST_EXTERNAL_CLICK_ID] ?: return false

            return clickId.startsWith(REDDIT_EXTERNAL_CLICK_ID_PREFIX, ignoreCase = true)
        }

        @VisibleForTesting
        internal fun isXTwitterAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            return UTMParams.parseUTMParameters(decoded).source.equals(X_TWITTER_UTM_SOURCE, ignoreCase = true)
        }

        @VisibleForTesting
        internal fun isMolocoAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            val clickId = UTMParams.parseInstallReferrer(decoded)[ADJUST_EXTERNAL_CLICK_ID] ?: return false

            return clickId.startsWith(MOLOCO_EXTERNAL_CLICK_ID_PREFIX, ignoreCase = true)
        }

        @VisibleForTesting
        internal fun isRakutenAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            return UTMParams.parseUTMParameters(decoded).source.equals(RAKUTEN_UTM_SOURCE, ignoreCase = true)
        }

        @VisibleForTesting
        internal fun isSkyflagAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            return UTMParams.parseUTMParameters(decoded).source.equals(SKYFLAG_UTM_SOURCE, ignoreCase = true)
        }

        @VisibleForTesting
        internal fun isQuoraAttribution(installReferrerResponse: String?): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            val decoded = decodeInstallReferrer(installReferrerResponse)

            return UTMParams.parseUTMParameters(decoded).source.equals(QUORA_UTM_SOURCE, ignoreCase = true)
        }

        /**
         * Whether [installReferrerResponse] contains a `utm_content` value that matches the given [campaignUtmContent]
         * value, ignoring case.
         *
         * Unlike the partner checks, this identifies installs from a pairing link so we can show the sign-in prompt
         * earlier in onboarding.
         */
        @VisibleForTesting
        internal fun isPairingCampaignAttribution(
            installReferrerResponse: String?,
            campaignUtmContent: String,
        ): Boolean {
            if (installReferrerResponse.isNullOrBlank()) return false
            if (campaignUtmContent.isBlank()) return false

            val decoded = decodeInstallReferrer(installReferrerResponse)

            return UTMParams.parseUTMParameters(decoded).content.equals(campaignUtmContent, ignoreCase = true)
        }

        @Suppress("ReturnCount")
        @VisibleForTesting
        internal suspend fun shouldShowMarketingOnboarding(
            installReferrerResponse: String?,
            distributionIdManager: DistributionIdManager,
        ): Boolean {
            if (distributionIdManager.isPartnershipDistribution()) {
                return !distributionIdManager.shouldSkipMarketingConsentScreen()
            }

            if (installReferrerResponse.isNullOrBlank()) {
                return false
            }

            if (!FxNimbus.features.marketingOnboardingCard.value().enabled) {
                return false
            }

            if (isMetaAttribution(installReferrerResponse)) {
                return true
            }

            if (isTikTokAttribution(installReferrerResponse)) {
                return true
            }

            if (isRedditAttribution(installReferrerResponse)) {
                return true
            }

            if (isXTwitterAttribution(installReferrerResponse)) {
                return true
            }

            if (isMolocoAttribution(installReferrerResponse)) {
                return true
            }

            if (isRakutenAttribution(installReferrerResponse)) {
                return true
            }

            if (isSkyflagAttribution(installReferrerResponse)) {
                return true
            }

            if (isQuoraAttribution(installReferrerResponse)) {
                return true
            }

            return marketingPrefixes.any { installReferrerResponse.startsWith(it, ignoreCase = true) }
        }
    }
}
