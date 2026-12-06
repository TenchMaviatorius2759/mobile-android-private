/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import androidx.annotation.StringRes
import mozilla.components.concept.engine.preferences.BrowserPreference
import org.mozilla.fenix.R

/**
 * A Gecko preference shown on the Rufox about:config screen.
 *
 * @property name The Gecko preference name.
 * @property title Short name shown to the user.
 * @property description What the preference does and what it costs.
 * @property kind How the value is edited.
 */
internal data class RufoxGeckoPref(
    val name: String,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val kind: Kind,
) {
    /** How a preference is edited. */
    sealed interface Kind {
        /** A boolean preference shown as a switch. */
        data object Toggle : Kind

        /**
         * An integer preference with a fixed set of values.
         *
         * @property options Pairs of value and its label.
         */
        data class Choice(val options: List<Pair<Int, Int>>) : Kind
    }
}

/**
 * A titled group of preferences.
 *
 * @property title The section heading.
 * @property prefs The preferences in this section.
 */
internal data class RufoxGeckoPrefSection(
    @param:StringRes val title: Int,
    val prefs: List<RufoxGeckoPref>,
)

/**
 * The preferences Rufox shows with descriptions. Only preferences that Fenix itself does not set
 * through GeckoRuntimeSettings are listed: runtime settings write the default branch, so a user
 * value here would silently override a switch elsewhere in settings.
 */
internal object RufoxGeckoPrefsCatalog {
    const val ABOUT_CONFIG = "general.aboutConfig.enable"

    val sections: List<RufoxGeckoPrefSection> = listOf(
        RufoxGeckoPrefSection(
            title = R.string.rufox_gp_section_full,
            prefs = listOf(
                RufoxGeckoPref(
                    name = ABOUT_CONFIG,
                    title = R.string.rufox_gp_aboutconfig_title,
                    description = R.string.rufox_gp_aboutconfig_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
            ),
        ),
        RufoxGeckoPrefSection(
            title = R.string.rufox_gp_section_privacy,
            prefs = listOf(
                RufoxGeckoPref(
                    name = "privacy.resistFingerprinting",
                    title = R.string.rufox_gp_rfp_title,
                    description = R.string.rufox_gp_rfp_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = RufoxGeckoPrefsMigration.REFERER_POLICY,
                    title = R.string.rufox_gp_refpolicy_title,
                    description = R.string.rufox_gp_refpolicy_desc,
                    // "Same host only" (2) is not offered: it broke videos and images that sites keep
                    // on their own subdomains. See RufoxGeckoPrefsMigration.
                    kind = RufoxGeckoPref.Kind.Choice(
                        listOf(0 to R.string.rufox_gp_refpolicy_opt0, 1 to R.string.rufox_gp_refpolicy_opt1),
                    ),
                ),
                RufoxGeckoPref(
                    name = "network.http.referer.XOriginTrimmingPolicy",
                    title = R.string.rufox_gp_reftrim_title,
                    description = R.string.rufox_gp_reftrim_desc,
                    kind = RufoxGeckoPref.Kind.Choice(
                        listOf(0 to R.string.rufox_gp_reftrim_opt0, 1 to R.string.rufox_gp_reftrim_opt1, 2 to R.string.rufox_gp_reftrim_opt2),
                    ),
                ),
                RufoxGeckoPref(
                    name = "media.peerconnection.ice.default_address_only",
                    title = R.string.rufox_gp_webrtcip_title,
                    description = R.string.rufox_gp_webrtcip_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "media.peerconnection.enabled",
                    title = R.string.rufox_gp_webrtc_title,
                    description = R.string.rufox_gp_webrtc_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "beacon.enabled",
                    title = R.string.rufox_gp_beacon_title,
                    description = R.string.rufox_gp_beacon_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "dom.event.clipboardevents.enabled",
                    title = R.string.rufox_gp_clipboard_title,
                    description = R.string.rufox_gp_clipboard_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "geo.enabled",
                    title = R.string.rufox_gp_geo_title,
                    description = R.string.rufox_gp_geo_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
            ),
        ),
        RufoxGeckoPrefSection(
            title = R.string.rufox_gp_section_security,
            prefs = listOf(
                RufoxGeckoPref(
                    name = "network.IDN_show_punycode",
                    title = R.string.rufox_gp_punycode_title,
                    description = R.string.rufox_gp_punycode_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "security.tls.version.min",
                    title = R.string.rufox_gp_tlsmin_title,
                    description = R.string.rufox_gp_tlsmin_desc,
                    kind = RufoxGeckoPref.Kind.Choice(
                        listOf(3 to R.string.rufox_gp_tlsmin_opt3, 4 to R.string.rufox_gp_tlsmin_opt4),
                    ),
                ),
                RufoxGeckoPref(
                    name = "dom.security.https_first",
                    title = R.string.rufox_gp_httpsfirst_title,
                    description = R.string.rufox_gp_httpsfirst_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "webgl.disabled",
                    title = R.string.rufox_gp_webgl_title,
                    description = R.string.rufox_gp_webgl_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "javascript.options.wasm",
                    title = R.string.rufox_gp_wasm_title,
                    description = R.string.rufox_gp_wasm_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
            ),
        ),
        RufoxGeckoPrefSection(
            title = R.string.rufox_gp_section_network,
            prefs = listOf(
                RufoxGeckoPref(
                    name = "network.prefetch-next",
                    title = R.string.rufox_gp_prefetch_title,
                    description = R.string.rufox_gp_prefetch_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "network.dns.disablePrefetch",
                    title = R.string.rufox_gp_dnsprefetch_title,
                    description = R.string.rufox_gp_dnsprefetch_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "network.http.http3.enable",
                    title = R.string.rufox_gp_http3_title,
                    description = R.string.rufox_gp_http3_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "browser.cache.disk.enable",
                    title = R.string.rufox_gp_diskcache_title,
                    description = R.string.rufox_gp_diskcache_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
            ),
        ),
        RufoxGeckoPrefSection(
            title = R.string.rufox_gp_section_pages,
            prefs = listOf(
                RufoxGeckoPref(
                    name = "dom.webnotifications.enabled",
                    title = R.string.rufox_gp_notifications_title,
                    description = R.string.rufox_gp_notifications_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "general.smoothScroll",
                    title = R.string.rufox_gp_smoothscroll_title,
                    description = R.string.rufox_gp_smoothscroll_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
                RufoxGeckoPref(
                    name = "pdfjs.disabled",
                    title = R.string.rufox_gp_pdfjs_title,
                    description = R.string.rufox_gp_pdfjs_desc,
                    kind = RufoxGeckoPref.Kind.Toggle,
                ),
            ),
        ),
    )

    val allNames: List<String> = sections.flatMap { section -> section.prefs.map { it.name } }
}

/**
 * A Gecko preference that, left at Mozilla's value, would report data or probe the network on its
 * own. Rufox ships the safe value in geckoview-prefs.js; the screen shows whether it still holds.
 *
 * @property name The Gecko preference name.
 * @property safeValue The value that keeps it quiet: a [Boolean] or a [String].
 */
internal data class RufoxTrackingCheck(
    val name: String,
    val safeValue: Any,
) {
    /** A preference missing from this Gecko build can't report anything, so it counts as safe. */
    fun isSafe(pref: BrowserPreference<*>?): Boolean = pref?.value == null || pref.value == safeValue
}

/** The tracking checks, kept in step with the Rufox block in geckoview-prefs.js. */
internal object RufoxTrackingChecks {
    val items: List<RufoxTrackingCheck> = listOf(
        RufoxTrackingCheck("toolkit.telemetry.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.unified", false),
        RufoxTrackingCheck("toolkit.telemetry.archive.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.server", "data:,"),
        RufoxTrackingCheck("toolkit.telemetry.newProfilePing.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.updatePing.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.shutdownPingSender.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.firstShutdownPing.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.bhrPing.enabled", false),
        RufoxTrackingCheck("toolkit.telemetry.user_characteristics_ping.opt-out", true),
        RufoxTrackingCheck("toolkit.telemetry.dap.leader.url", ""),
        RufoxTrackingCheck("toolkit.telemetry.dap.helper.url", ""),
        RufoxTrackingCheck("datareporting.policy.dataSubmissionEnabled", false),
        RufoxTrackingCheck("datareporting.healthreport.uploadEnabled", false),
        RufoxTrackingCheck("datareporting.usage.uploadEnabled", false),
        RufoxTrackingCheck("network.connectivity-service.enabled", false),
        RufoxTrackingCheck("network.captive-portal-service.enabled", false),
        RufoxTrackingCheck("browser.region.update.enabled", false),
        RufoxTrackingCheck("browser.region.network.url", ""),
        RufoxTrackingCheck("extensions.getAddons.cache.enabled", false),
        RufoxTrackingCheck("extensions.systemAddon.update.enabled", false),
        RufoxTrackingCheck("browser.safebrowsing.downloads.remote.enabled", false),
        RufoxTrackingCheck("browser.safebrowsing.provider.google4.dataSharing.enabled", false),
        RufoxTrackingCheck("browser.send_pings", false),
        RufoxTrackingCheck("browser.ipProtection.enabled", false),
        RufoxTrackingCheck("browser.safebrowsing.downloads.remote.url", ""),
        RufoxTrackingCheck("browser.safebrowsing.provider.google4.dataSharingURL", ""),
        RufoxTrackingCheck("breakpad.reportURL", ""),
        RufoxTrackingCheck("dom.reporting.enabled", false),
        RufoxTrackingCheck("dom.reporting.header.enabled", false),
        RufoxTrackingCheck("security.csp.reporting.enabled", false),
        RufoxTrackingCheck("network.http.akamai_waf_telemetry.enabled", false),
        RufoxTrackingCheck("network.http.http3.ecn_report", false),
        RufoxTrackingCheck("dom.security.unexpected_system_load_telemetry_enabled", false),
    )

    val names: List<String> = items.map { it.name }
}
