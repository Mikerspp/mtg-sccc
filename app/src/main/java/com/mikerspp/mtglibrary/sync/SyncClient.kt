package com.mikerspp.mtglibrary.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mikerspp.mtglibrary.data.Repository
import com.mikerspp.mtglibrary.data.SYNC_PORT
import com.mikerspp.mtglibrary.data.SYNC_SERVICE
import com.mikerspp.mtglibrary.data.SyncCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import kotlin.coroutines.resume

data class FoundPc(val name: String, val host: String, val port: Int, val id: String?)

data class PairedPc(val id: String, val name: String, val host: String, val port: Int, val token: String)

private data class Reply(val status: Int, val body: String, val seq: Long?, val features: String? = null)

class SyncClient(private val context: Context, private val repo: Repository) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val kick = Channel<Unit>(Channel.CONFLATED)
    private var liveJob: Job? = null
    private var lastPush = prefs.getLong("lastPush", -1L)
    private var serverSeq = prefs.getLong("serverSeq", 0L)

    var paired by mutableStateOf(loadPaired())
        private set
    var lastSync by mutableStateOf(prefs.getLong("lastSync", 0L))
        private set
    var syncing by mutableStateOf(false)
        private set
    var live by mutableStateOf(false)
        private set
    var lastMessage by mutableStateOf<String?>(null)
        private set

    val lastSyncText: String
        get() = if (lastSync == 0L) "Never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync))

    private fun loadPaired(): PairedPc? {
        val token = prefs.getString("token", null) ?: return null
        return PairedPc(
            id = prefs.getString("pcId", "") ?: "",
            name = prefs.getString("pcName", "PC") ?: "PC",
            host = prefs.getString("host", "") ?: "",
            port = prefs.getInt("port", SYNC_PORT),
            token = token,
        )
    }

    private fun savePaired(pc: PairedPc?, reset: Boolean = false) {
        prefs.edit().apply {
            if (pc == null) {
                listOf("token", "pcId", "pcName", "host", "port", "lastSync", "lastPush", "serverSeq", "pcTrade", "pcFeatures").forEach { remove(it) }
            } else {
                putString("token", pc.token)
                putString("pcId", pc.id)
                putString("pcName", pc.name)
                putString("host", pc.host)
                putInt("port", pc.port)
                if (reset) {
                    remove("pcTrade")
                    remove("pcFeatures")
                    putLong("lastPush", -1L)
                    putLong("serverSeq", 0L)
                }
            }
        }.apply()
        if (pc == null || reset) {
            lastPush = -1L
            serverSeq = 0L
        }
        paired = pc
        if (pc == null) lastSync = 0L
    }

    fun unpair() {
        stopLive()
        savePaired(null)
    }

    suspend fun pair(host: String, port: Int, code: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("code", code.trim()).put("device", Build.MODEL).toString()
            val r = http("http://$host:$port/pair", body, null, 8_000)
            when (r.status) {
                200 -> {
                    val o = JSONObject(r.body)
                    savePaired(PairedPc(o.getString("id"), o.optString("name", "PC"), host, port, o.getString("token")), reset = true)
                    null
                }
                403 -> "Wrong code. Check the code on the PC."
                else -> "PC answered ${r.status}."
            }
        } catch (e: IOException) {
            "Can't reach $host:$port. Same Wi-Fi? Firewall allowed?"
        }
    }

    fun startLive(scope: CoroutineScope) {
        if (liveJob?.isActive == true || paired == null) return
        liveJob = scope.launch {
            launch { repo.changes.collect { kick.trySend(Unit) } }
            launch {
                for (signal in kick) {
                    delay(1_500)
                    kick.tryReceive()
                    if (paired != null) sync(manual = false)
                }
            }
            kick.trySend(Unit)
            var failures = 0
            while (isActive) {
                val pc = paired ?: break
                val seq = poll(pc)
                if (seq == null) {
                    live = false
                    failures++
                    if (failures % 3 == 0) runCatching { reach(pc) }
                    delay(minOf(2_000L * failures, 30_000L))
                    continue
                }
                val reconnected = failures > 0 || !live
                failures = 0
                live = true
                if (seq < serverSeq) {
                    serverSeq = 0L
                    lastPush = -1L
                }
                if (reconnected || seq > serverSeq) sync(manual = false)
            }
            live = false
        }
    }

    fun stopLive() {
        liveJob?.cancel()
        liveJob = null
        live = false
    }

    private suspend fun poll(pc: PairedPc): Long? = withContext(Dispatchers.IO) {
        try {
            val r = http("http://${pc.host}:${pc.port}/events?since=$serverSeq", null, pc.token, 35_000)
            when (r.status) {
                200 -> JSONObject(r.body).optLong("seq")
                401 -> {
                    savePaired(null)
                    null
                }
                else -> null
            }
        } catch (e: IOException) {
            null
        }
    }

    suspend fun sync(manual: Boolean): String = lock.withLock { runSync(manual) }

    private suspend fun runSync(manual: Boolean): String {
        val pc = paired ?: return "Not paired."
        syncing = true
        return try {
            val target = if (manual || !live) reach(pc) else pc
            if (target == null) return finish("PC not found. Is the PC app open on the same Wi-Fi?")
            val pushStart = System.currentTimeMillis()
            val payload = SyncCodec.encode(repo.snapshotSince(lastPush))
            val r = withContext(Dispatchers.IO) {
                http("http://${target.host}:${target.port}/sync?since=$serverSeq", payload, target.token, 60_000)
            }
            when (r.status) {
                200 -> {
                    val changed = repo.applyDelta(SyncCodec.decode(r.body))
                    val features = r.features?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()
                    val known = prefs.getStringSet("pcFeatures", null)
                        ?: if (prefs.getBoolean("pcTrade", false)) setOf("trade") else emptySet()
                    val fresh = !known.containsAll(features)
                    lastPush = if (fresh) -1L else pushStart
                    if (fresh) {
                        prefs.edit().putStringSet("pcFeatures", known + features).apply()
                        kick.trySend(Unit)
                    }
                    serverSeq = r.seq ?: serverSeq
                    lastSync = System.currentTimeMillis()
                    prefs.edit()
                        .putLong("lastSync", lastSync)
                        .putLong("lastPush", lastPush)
                        .putLong("serverSeq", serverSeq)
                        .apply()
                    finish(if (changed > 0) "Synced with ${target.name}. $changed updates from PC." else "Synced with ${target.name}.")
                }
                401 -> {
                    savePaired(null)
                    finish("PC forgot this phone. Pair again.")
                }
                else -> finish("Sync failed (PC answered ${r.status}).")
            }
        } catch (e: Exception) {
            finish("Sync failed: ${e.message ?: "network error"}")
        } finally {
            syncing = false
        }
    }

    private fun finish(message: String): String {
        lastMessage = message
        return message
    }

    private suspend fun reach(pc: PairedPc): PairedPc? {
        if (pc.host.isNotEmpty() && ping(pc.host, pc.port) == pc.id) return pc
        val found = withTimeoutOrNull(6_000) {
            discover().first { list -> list.any { it.id == pc.id } }.first { it.id == pc.id }
        } ?: return null
        val moved = pc.copy(host = found.host, port = found.port, name = found.name.removePrefix("MTG Library on "))
        savePaired(moved)
        return moved
    }

    suspend fun ping(host: String, port: Int): String? = withContext(Dispatchers.IO) {
        try {
            val r = http("http://$host:$port/ping", null, null, 2_500)
            if (r.status == 200) JSONObject(r.body).optString("id") else null
        } catch (e: IOException) {
            null
        }
    }

    private fun http(url: String, body: String?, token: String?, timeout: Int): Reply {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = minOf(timeout, 5_000)
            conn.readTimeout = timeout
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Reply(status, text, conn.getHeaderField("X-Seq")?.toLongOrNull(), conn.getHeaderField("X-Features"))
        } finally {
            conn.disconnect()
        }
    }

    fun discover(): Flow<List<FoundPc>> = callbackFlow {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val multicast = wifi.createMulticastLock("mtg-sync").apply { setReferenceCounted(false) }
        runCatching { multicast.acquire() }
        val found = LinkedHashMap<String, FoundPc>()
        val queue = Channel<NsdServiceInfo>(Channel.UNLIMITED)

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                queue.trySend(info)
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                found.remove(info.serviceName)
                trySend(found.values.toList())
            }
        }

        launch {
            for (info in queue) {
                val resolved = resolve(nsd, info) ?: continue
                @Suppress("DEPRECATION")
                val host = resolved.host?.hostAddress ?: continue
                val id = resolved.attributes["id"]?.let { String(it, Charsets.UTF_8) }
                found[resolved.serviceName] = FoundPc(resolved.serviceName, host, resolved.port, id)
                trySend(found.values.toList())
            }
        }

        trySend(emptyList())
        runCatching { nsd.discoverServices(SYNC_SERVICE, NsdManager.PROTOCOL_DNS_SD, listener) }
        awaitClose {
            runCatching { nsd.stopServiceDiscovery(listener) }
            runCatching { multicast.release() }
            queue.close()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): NsdServiceInfo? =
        withTimeoutOrNull(5_000) {
            suspendCancellableCoroutine { cont ->
                try {
                    nsd.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            if (cont.isActive) cont.resume(serviceInfo)
                        }
                    })
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
}
