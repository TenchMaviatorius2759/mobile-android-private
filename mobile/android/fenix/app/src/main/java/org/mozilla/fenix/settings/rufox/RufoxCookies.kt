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
            .apply {
                if (RufoxCookieTransfer.isValidContainerStoreId(storeId)) {
                    put("storeId", storeId)
                }
            }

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

class RufoxCookieManager(private val engine: Engine, private val runtime: GeckoRuntime) {
    private var started = false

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

    fun stop() {
        if (started) {
            started = false
            users.decrementAndGet()
        }
    }

    suspend fun list(): List<RufoxCookie> = readCookies(JSONObject().put("cmd", "list"))

    suspend fun listAll(containerContextIds: List<String>): List<RufoxCookie> =
        readCookies(
            JSONObject()
                .put("cmd", "listAll")
                .put("contextIds", JSONArray(containerContextIds)),
        )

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

    suspend fun set(cookies: List<RufoxCookie>): Int =
        cookies.chunked(SET_CHUNK).sumOf { chunk ->
            val message = JSONObject().put("cmd", "set").put("cookies", JSONArray(chunk.map { it.toSetJson() }))
            request(message).optInt("written")
        }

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

        val isInUse: Boolean
            get() = users.get() > 0

        const val SITE_STORAGE =
            StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES or
                StorageController.ClearFlags.ALL_CACHES or StorageController.ClearFlags.AUTH_SESSIONS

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
