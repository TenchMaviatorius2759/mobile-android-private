/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings.rufox

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.webextension.MessageHandler
import mozilla.components.concept.engine.webextension.Port
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.StorageController
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * One cookie as the bundled extension reports it.
 *
 * @property expirationDate Seconds since the epoch, 0 for session cookies.
 * @property partitionTopLevelSite The site whose jar holds the cookie under Total Cookie
 *   Protection, empty for unpartitioned cookies.
 */
data class RufoxCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val sameSite: String,
    val session: Boolean,
    val expirationDate: Double,
    val storeId: String,
    val firstPartyDomain: String,
    val partitionTopLevelSite: String,
) {
    val host: String get() = domain.removePrefix(".")

    fun toJson(): JSONObject =
        JSONObject()
            .put("name", name)
            .put("domain", domain)
            .put("path", path)
            .put("secure", secure)
            .put("storeId", storeId)
            .put("firstPartyDomain", firstPartyDomain)
            .put("partitionTopLevelSite", partitionTopLevelSite)

    /** Everything the extension needs to write this cookie back. */
    fun toSetJson(): JSONObject =
        JSONObject()
            .put("name", name)
            .put("value", value)
            .put("domain", domain)
            .put("hostOnly", !domain.startsWith("."))
            .put("path", path)
            .put("secure", secure)
            .put("httpOnly", httpOnly)
            .put("sameSite", sameSite)
            .put("session", session)
            .put("expirationDate", expirationDate)
            .put("firstPartyDomain", firstPartyDomain)
            .put("partitionTopLevelSite", partitionTopLevelSite)

    companion object {
        fun fromJson(json: JSONObject) =
            RufoxCookie(
                name = json.optString("name"),
                value = json.optString("value"),
                domain = json.optString("domain"),
                path = json.optString("path", "/"),
                secure = json.optBoolean("secure"),
                httpOnly = json.optBoolean("httpOnly"),
                sameSite = json.optString("sameSite"),
                session = json.optBoolean("session"),
                expirationDate = json.optDouble("expirationDate", 0.0),
                storeId = json.optString("storeId"),
                firstPartyDomain = json.optString("firstPartyDomain"),
                partitionTopLevelSite = json.optString("partitionTopLevelSite"),
            )
    }
}

/**
 * GeckoView has no API to list cookies, so a small built-in extension with the cookies
 * permission does it and answers over native messaging. It is installed only while the cookie
 * manager is open. Whole sites and "delete all" go through GeckoView directly.
 */
class RufoxCookieManager(private val engine: Engine, private val runtime: GeckoRuntime) {
    private var started = false

    /**
     * Makes sure the extension is installed and connected. It is installed once per app run and
     * then stays: it has no content scripts and no network access and answers only the app, and
     * starting it anew each time made the cookie screen slow to open.
     */
    suspend fun start() {
        installMutex.withLock {
            if (!installed) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine { cont ->
                        engine.installBuiltInWebExtension(
                            id = EXTENSION_ID,
                            url = EXTENSION_URL,
                            onSuccess = { extension ->
                                extension.registerBackgroundMessageHandler(NATIVE_APP, handler)
                                installed = true
                                cont.resume(Unit)
                            },
                            onError = { cont.resumeWithException(it) },
                        )
                    }
                }
            }
        }
        if (!started) {
            started = true
            users.incrementAndGet()
        }
    }

    /** Tells the app this user is done; the extension stays installed. */
    fun stop() {
        if (started) {
            started = false
            users.decrementAndGet()
        }
    }

    suspend fun list(): List<RufoxCookie> = readCookies(JSONObject().put("cmd", "list"))

    /** Unpartitioned cookies for this site in the regular, non-container cookie store. */
    suspend fun listUnpartitionedSite(baseDomain: String): List<RufoxCookie> =
        readCookies(JSONObject().put("cmd", "listUnpartitionedSite").put("domain", baseDomain))

    private suspend fun readCookies(message: JSONObject): List<RufoxCookie> {
        val reply = request(message)
        val array = reply.optJSONArray("cookies") ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(RufoxCookie::fromJson) }
    }

    suspend fun remove(cookies: List<RufoxCookie>): Int {
        val message = JSONObject().put("cmd", "remove").put("cookies", JSONArray(cookies.map { it.toJson() }))
        val reply = request(message)
        return reply.optInt("removed")
    }

    /** Writes imported cookies into the normal cookie jar and returns how many were accepted. */
    suspend fun set(cookies: List<RufoxCookie>): Int =
        cookies.chunked(SET_CHUNK).sumOf { chunk ->
            val message = JSONObject().put("cmd", "set").put("cookies", JSONArray(chunk.map { it.toSetJson() }))
            request(message).optInt("written")
        }

    /**
     * Removes the cookies of [baseDomain] and its subdomains, partitioned ones included, and with
     * [everything] also its storage, caches and logins.
     */
    suspend fun clearSite(baseDomain: String, everything: Boolean = false) =
        clearBaseDomain(runtime, baseDomain, if (everything) SITE_STORAGE else StorageController.ClearFlags.COOKIES)

    suspend fun clearAll() {
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                engine.clearData(
                    data = Engine.BrowsingData.select(Engine.BrowsingData.COOKIES),
                    onSuccess = { cont.resume(Unit) },
                    onError = { cont.resumeWithException(it) },
                )
            }
        }
    }

    private suspend fun request(message: JSONObject): JSONObject =
        withTimeout(TIMEOUT_MS) {
            val port = portReady.await()
            val id = nextId.getAndIncrement()
            val answer = CompletableDeferred<JSONObject>()
            pending[id] = answer
            try {
                withContext(Dispatchers.Main) { port.postMessage(message.put("id", id)) }
                val reply = answer.await()
                check(reply.optBoolean("ok")) { reply.optString("error") }
                reply
            } finally {
                pending.remove(id)
            }
        }

    companion object {
        private val users = AtomicInteger(0)
        private val nextId = AtomicInteger(1)
        private val pending = ConcurrentHashMap<Int, CompletableDeferred<JSONObject>>()
        private val installMutex = Mutex()

        @Volatile private var installed = false

        @Volatile private var portReady = CompletableDeferred<Port>()

        private val handler =
            object : MessageHandler {
                override fun onPortConnected(port: Port) {
                    if (!portReady.complete(port)) portReady = CompletableDeferred(port)
                }

                override fun onPortDisconnected(port: Port) {
                    portReady = CompletableDeferred()
                    installed = false
                }

                override fun onPortMessage(message: Any, port: Port) {
                    val json = message as? JSONObject ?: return
                    pending.remove(json.optInt("id", -1))?.complete(json)
                }
            }

        /** Whether the cookie manager screen or a cleanup is using the extension right now. */
        val isInUse: Boolean
            get() = users.get() > 0

        /**
         * Cookies, local storage, IndexedDB, caches and HTTP logins of a site. Permissions and site
         * settings stay.
         */
        const val SITE_STORAGE =
            StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or
                StorageController.ClearFlags.ALL_CACHES or StorageController.ClearFlags.AUTH_SESSIONS

        /** Clears [flags] for [baseDomain] through GeckoView, without the extension. */
        suspend fun clearBaseDomain(runtime: GeckoRuntime, baseDomain: String, flags: Long) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    runtime.storageController
                        .clearDataFromBaseDomain(baseDomain, flags)
                        .accept({ cont.resume(Unit) }, { cont.resumeWithException(it ?: IllegalStateException()) })
                }
            }
        }

        private const val EXTENSION_ID = "cookies@rufox"
        private const val EXTENSION_URL = "resource://android/assets/extensions/cookies/"
        private const val NATIVE_APP = "rufox"
        private const val TIMEOUT_MS = 15_000L
        private const val SET_CHUNK = 200
    }
}
