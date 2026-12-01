/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import org.mozilla.fenix.R
import java.net.IDN
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date

/**
 * Which sites may be verified with the Ministry of Digital Development root. Gecko reads the same
 * list from [PREF] (see security/certverifier/RurefoxMinistryPolicy.h) and imposes it as name
 * constraints on the root; this class only edits it.
 *
 * @property zones Enabled built-in zones, by their punycode name.
 * @property domains Own domains, punycode, each covering its subdomains.
 */
internal data class RufoxMinistryTrust(
    val zones: Set<String>,
    val domains: List<String>,
) {
    /** True if the root is not trusted for any site. */
    val isDisabled: Boolean get() = zones.isEmpty() && domains.isEmpty()

    /** Value for [PREF]. */
    fun toPref(): String = (ZONES.map { it.name }.filter { it in zones } + domains).joinToString(",")

    /**
     * A built-in zone.
     *
     * @property name Punycode name used by Gecko.
     * @property label Name shown to the user.
     */
    data class Zone(val name: String, @param:StringRes val label: Int)

    companion object {
        const val PREF = "security.rurefox.ministry_ca.permitted"
        const val MAX_DOMAINS = 100

        val ZONES = listOf(
            Zone("ru", R.string.rufox_ministry_zone_ru),
            Zone("xn--p1ai", R.string.rufox_ministry_zone_rf),
            Zone("su", R.string.rufox_ministry_zone_su),
        )

        private val HOST = Regex("^(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*$")

        /** Parses the pref value; zones are recognised by name, the rest are own domains. */
        fun fromPref(value: String?): RufoxMinistryTrust {
            val names = value.orEmpty().split(',').mapNotNull { normalizeDomain(it) }.distinct()
            val zoneNames = ZONES.map { it.name }.toSet()
            return RufoxMinistryTrust(
                zones = names.filter { it in zoneNames }.toSet(),
                domains = names.filterNot { it in zoneNames }.take(MAX_DOMAINS),
            )
        }

        /**
         * Turns user input such as "https://Банк.рф/login" or "*.bank.com" into the punycode host
         * Gecko compares against, or returns null if it is not a domain name.
         */
        fun normalizeDomain(input: String): String? {
            var text = input.trim().lowercase()
            if (text.isEmpty()) return null
            if ("://" in text) text = text.toUri().host ?: return null
            text = text.substringBefore('/').substringBefore(':').removePrefix("*.").trim('.')
            val ascii = runCatching { IDN.toASCII(text, IDN.ALLOW_UNASSIGNED) }.getOrNull()?.lowercase() ?: return null
            return ascii.takeIf { HOST.matches(it) }
        }

        /** Readable form of a punycode domain, e.g. "xn--80aswg.xn--p1ai" → "сайт.рф". */
        fun displayDomain(domain: String): String = runCatching { IDN.toUnicode(domain) }.getOrDefault(domain)
    }
}

/**
 * A certificate bundled with Rufox, described from the certificate itself.
 *
 * @property role What the certificate is used for.
 * @property subject Subject common name.
 * @property issuer Issuer common name.
 * @property notAfter End of validity.
 * @property sha256 SHA-256 of the DER encoding, colon-separated.
 */
internal data class RufoxMinistryCertInfo(
    @param:StringRes val role: Int,
    val subject: String,
    val issuer: String,
    val notAfter: Date,
    val sha256: String,
) {
    companion object {
        private val CERTS = listOf(
            R.raw.rufox_russian_trusted_root_ca to R.string.rufox_ministry_role_root,
            R.raw.rufox_russian_trusted_sub_ca to R.string.rufox_ministry_role_sub,
            R.raw.rufox_russian_trusted_sub_ca_2024 to R.string.rufox_ministry_role_sub,
        )

        /** Reads the bundled root and issuing CAs. */
        fun load(context: Context): List<RufoxMinistryCertInfo> =
            CERTS.mapNotNull { (raw, role) -> runCatching { read(context, raw, role) }.getOrNull() }

        private fun read(context: Context, @RawRes raw: Int, @StringRes role: Int): RufoxMinistryCertInfo {
            val cert = context.resources.openRawResource(raw).use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return RufoxMinistryCertInfo(
                role = role,
                subject = commonName(cert.subjectX500Principal.name),
                issuer = commonName(cert.issuerX500Principal.name),
                notAfter = cert.notAfter,
                sha256 = digest.joinToString(":") { "%02X".format(it) },
            )
        }

        private fun commonName(dn: String): String =
            dn.split(',').map { it.trim() }.firstOrNull { it.startsWith("CN=") }?.removePrefix("CN=") ?: dn
    }
}
