/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** What an imported file turned out to be. */
internal sealed interface RufoxCookieFile {
    /** Cookies that can be imported right away. */
    data class Plain(val cookies: List<RufoxCookie>) : RufoxCookieFile

    /** A Rufox file locked with a password. */
    data class Encrypted(val envelope: JSONObject) : RufoxCookieFile
}

/** The password does not open the file, or the file was changed after it was written. */
internal class RufoxWrongPasswordException : Exception()

/**
 * Moving cookies between browsers. Plain files are a JSON list in the shape the Cookie-Editor
 * extension uses, which Chrome and Firefox extensions read. Rufox files wrap that list in AES-GCM
 * with a key derived from a password by PBKDF2, because a cookie file is a way into every account
 * in it. Imports also accept the Netscape cookies.txt format.
 */
internal object RufoxCookieTransfer {
    private const val FORMAT = "rufox-cookies"
    private const val VERSION = 1
    private const val ITERATIONS = 310_000
    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 2_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128

    /** Files larger than this are not read. */
    const val MAX_FILE_BYTES = 5 * 1024 * 1024

    /** At most this many cookies are taken from one file. */
    const val MAX_COOKIES = 10_000

    private val random = SecureRandom()
    private val associatedData = "$FORMAT:$VERSION".toByteArray(Charsets.UTF_8)

    /** The cookies as a plain JSON list. */
    fun toPlainJson(cookies: List<RufoxCookie>): String =
        JSONArray(
            cookies.map { c ->
                JSONObject()
                    .put("domain", c.domain)
                    .put("hostOnly", !c.domain.startsWith("."))
                    .put("name", c.name)
                    .put("value", c.value)
                    .put("path", c.path)
                    .put("secure", c.secure)
                    .put("httpOnly", c.httpOnly)
                    .put("sameSite", c.sameSite.ifEmpty { "unspecified" })
                    .put("session", c.session || c.expirationDate <= 0.0)
                    .apply {
                        if (!c.session && c.expirationDate > 0.0) put("expirationDate", c.expirationDate)
                        if (c.firstPartyDomain.isNotEmpty()) put("firstPartyDomain", c.firstPartyDomain)
                        if (c.partitionTopLevelSite.isNotEmpty()) {
                            put("partitionKey", JSONObject().put("topLevelSite", c.partitionTopLevelSite))
                        }
                    }
            },
        ).toString(2)

    /** The cookies locked with [password]. */
    fun encrypt(cookies: List<RufoxCookie>, password: CharArray): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(associatedData)
        val data = cipher.doFinal(toPlainJson(cookies).toByteArray(Charsets.UTF_8))
        val base64 = Base64.getEncoder()
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("kdf", "PBKDF2-HMAC-SHA256")
            .put("iterations", ITERATIONS)
            .put("salt", base64.encodeToString(salt))
            .put("iv", base64.encodeToString(iv))
            .put("data", base64.encodeToString(data))
            .toString(2)
    }

    /** Opens a Rufox file. Throws [RufoxWrongPasswordException] if [password] does not fit. */
    fun decrypt(envelope: JSONObject, password: CharArray): List<RufoxCookie> {
        val iterations = envelope.optInt("iterations")
        require(envelope.optInt("version") == VERSION) { "unsupported version" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "bad iteration count" }
        val base64 = Base64.getDecoder()
        val salt = base64.decode(envelope.getString("salt"))
        val iv = base64.decode(envelope.getString("iv"))
        val data = base64.decode(envelope.getString("data"))
        require(salt.size == SALT_BYTES && iv.size == IV_BYTES) { "bad header" }
        val plain =
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(associatedData)
                cipher.doFinal(data)
            } catch (e: GeneralSecurityException) {
                throw RufoxWrongPasswordException()
            }
        return parseJsonList(JSONArray(String(plain, Charsets.UTF_8)))
    }

    /** Works out what [text] is. Throws [IllegalArgumentException] for files it can't read. */
    fun read(text: String): RufoxCookieFile {
        val trimmed = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        return try {
            when {
                trimmed.startsWith("{") -> {
                    val json = JSONObject(trimmed)
                    require(json.optString("format") == FORMAT) { "not a Rufox cookie file" }
                    RufoxCookieFile.Encrypted(json)
                }
                trimmed.startsWith("[") -> RufoxCookieFile.Plain(parseJsonList(JSONArray(trimmed)))
                else -> RufoxCookieFile.Plain(parseNetscape(trimmed))
            }
        } catch (e: JSONException) {
            throw IllegalArgumentException("broken JSON", e)
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun parseJsonList(array: JSONArray): List<RufoxCookie> =
        (0 until minOf(array.length(), MAX_COOKIES)).mapNotNull { index ->
            val json = array.optJSONObject(index) ?: return@mapNotNull null
            val rawDomain = json.optString("domain").trim().lowercase()
            if (rawDomain.isEmpty()) return@mapNotNull null
            val hostOnly = if (json.has("hostOnly")) json.optBoolean("hostOnly") else !rawDomain.startsWith(".")
            val expires = json.optDouble("expirationDate", 0.0).takeIf { it.isFinite() } ?: 0.0
            val partition =
                json.optJSONObject("partitionKey")?.optString("topLevelSite")
                    ?: json.optString("partitionTopLevelSite")
            RufoxCookie(
                name = json.optString("name"),
                value = json.optString("value"),
                domain = normalizeDomain(rawDomain, hostOnly),
                path = json.optString("path").ifEmpty { "/" },
                secure = json.optBoolean("secure"),
                httpOnly = json.optBoolean("httpOnly"),
                sameSite = normalizeSameSite(json.optString("sameSite")),
                session = json.optBoolean("session", expires <= 0.0) || expires <= 0.0,
                expirationDate = expires,
                storeId = "",
                firstPartyDomain = json.optString("firstPartyDomain"),
                partitionTopLevelSite = partition.orEmpty(),
            )
        }

    private fun parseNetscape(text: String): List<RufoxCookie> {
        val cookies =
            text.lineSequence()
                .mapNotNull { raw ->
                    var line = raw.trimEnd('\r')
                    var httpOnly = false
                    if (line.startsWith("#HttpOnly_")) {
                        httpOnly = true
                        line = line.removePrefix("#HttpOnly_")
                    }
                    if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
                    val fields = line.split('\t')
                    if (fields.size < NETSCAPE_FIELDS) return@mapNotNull null
                    val subdomains = fields[1].equals("TRUE", ignoreCase = true)
                    val expires = fields[4].toDoubleOrNull() ?: 0.0
                    RufoxCookie(
                        name = fields[5],
                        value = fields.subList(6, fields.size).joinToString("\t"),
                        domain = normalizeDomain(fields[0].trim().lowercase(), hostOnly = !subdomains),
                        path = fields[2].ifEmpty { "/" },
                        secure = fields[3].equals("TRUE", ignoreCase = true),
                        httpOnly = httpOnly,
                        sameSite = "unspecified",
                        session = expires <= 0.0,
                        expirationDate = expires,
                        storeId = "",
                        firstPartyDomain = "",
                        partitionTopLevelSite = "",
                    )
                }
                .take(MAX_COOKIES)
                .toList()
        require(cookies.isNotEmpty()) { "no cookies found" }
        return cookies
    }

    private fun normalizeDomain(domain: String, hostOnly: Boolean): String {
        val host = domain.removePrefix(".")
        return if (hostOnly) host else ".$host"
    }

    private fun normalizeSameSite(value: String): String =
        when (value.lowercase()) {
            "no_restriction", "none" -> "no_restriction"
            "lax" -> "lax"
            "strict" -> "strict"
            else -> "unspecified"
        }

    private const val NETSCAPE_FIELDS = 7
}
