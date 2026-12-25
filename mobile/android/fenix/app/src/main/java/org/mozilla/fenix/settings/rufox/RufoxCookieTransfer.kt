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

internal sealed interface RufoxCookieFile {
    data class Plain(val cookies: List<RufoxCookie>) : RufoxCookieFile

    data class Encrypted(val envelope: JSONObject) : RufoxCookieFile
}

internal class RufoxWrongPasswordException : Exception()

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

    const val MAX_FILE_BYTES = 5 * 1024 * 1024
    const val MAX_COOKIES = 10_000

    private val containerStoreRegex = Regex("^geckoview-context-rufox-[a-z0-9-]{1,40}$")
    private val random = SecureRandom()

    fun isValidContainerStoreId(storeId: String): Boolean = containerStoreRegex.matches(storeId)

    fun toJsonArray(cookies: List<RufoxCookie>): JSONArray =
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
                        if (isValidContainerStoreId(c.storeId)) put("storeId", c.storeId)
                        if (c.firstPartyDomain.isNotEmpty()) put("firstPartyDomain", c.firstPartyDomain)
                        if (c.partitionTopLevelSite.isNotEmpty()) {
                            put("partitionKey", JSONObject().put("topLevelSite", c.partitionTopLevelSite))
                        }
                    }
            },
        )

    fun toPlainJson(cookies: List<RufoxCookie>): String = toJsonArray(cookies).toString(2)

    fun encrypt(cookies: List<RufoxCookie>, password: CharArray): String =
        encryptPayload(
            plainText = toPlainJson(cookies),
            password = password,
            format = FORMAT,
            version = VERSION,
        )

    fun decrypt(envelope: JSONObject, password: CharArray): List<RufoxCookie> {
        val plain = decryptPayload(envelope, password, FORMAT, VERSION)
        return parseJsonList(JSONArray(plain))
    }

    internal fun encryptPayload(
        plainText: String,
        password: CharArray,
        format: String,
        version: Int,
    ): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, ITERATIONS), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD("$format:$version".toByteArray(Charsets.UTF_8))
        val data = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val base64 = Base64.getEncoder()
        return JSONObject()
            .put("format", format)
            .put("version", version)
            .put("kdf", "PBKDF2-HMAC-SHA256")
            .put("iterations", ITERATIONS)
            .put("salt", base64.encodeToString(salt))
            .put("iv", base64.encodeToString(iv))
            .put("data", base64.encodeToString(data))
            .toString(2)
    }

    internal fun decryptPayload(
        envelope: JSONObject,
        password: CharArray,
        expectedFormat: String,
        expectedVersion: Int,
    ): String {
        val iterations = envelope.optInt("iterations")
        require(envelope.optString("format") == expectedFormat) { "unexpected format" }
        require(envelope.optInt("version") == expectedVersion) { "unsupported version" }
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
                cipher.updateAAD("$expectedFormat:$expectedVersion".toByteArray(Charsets.UTF_8))
                cipher.doFinal(data)
            } catch (_: GeneralSecurityException) {
                throw RufoxWrongPasswordException()
            }
        return String(plain, Charsets.UTF_8)
    }

    fun read(text: String): RufoxCookieFile {
        val trimmed = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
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

    internal fun parseJsonList(array: JSONArray): List<RufoxCookie> =
        (0 until minOf(array.length(), MAX_COOKIES)).mapNotNull { index ->
            val json = array.optJSONObject(index) ?: return@mapNotNull null
            val rawDomain = json.optString("domain").trim().lowercase()
            if (rawDomain.isEmpty()) return@mapNotNull null
            val hostOnly = if (json.has("hostOnly")) json.optBoolean("hostOnly") else !rawDomain.startsWith(".")
            val expires = json.optDouble("expirationDate", 0.0).takeIf { it.isFinite() } ?: 0.0
            val partition =
                json.optJSONObject("partitionKey")?.optString("topLevelSite")
                    ?: json.optString("partitionTopLevelSite")
            val storeId = json.optString("storeId").takeIf(::isValidContainerStoreId).orEmpty()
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
                storeId = storeId,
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
