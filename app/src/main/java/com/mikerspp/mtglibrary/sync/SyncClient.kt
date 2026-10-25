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
import kotlinx.coroutines.Dispatchers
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

class SyncClient(private val context: Context, private val repo: Repository) {
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val lock = Mutex()

    var paired by mutableStateOf(loadPaired())
        private set
    var lastSync by mutableStateOf(prefs.getLong("lastSync", 0L))
        private set
    var syncing by mutableStateOf(false)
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

    private fun savePaired(pc: PairedPc?) {
        prefs.edit().apply {
            if (pc == null) {
                listOf("token", "pcId", "pcName", "host", "port", "lastSync").forEach { remove(it) }
            } else {
                putString("token", pc.token)
                putString("pcId", pc.id)
                putString("pcName", pc.name)
                putString("host", pc.host)
                putInt("port", pc.port)
            }
        }.apply()
        paired = pc
        if (pc == null) lastSync = 0L
    }

    fun unpair() = savePaired(null)

    suspend fun pair(host: String, port: Int, code: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("code", code.trim()).put("device", Build.MODEL).toString()
            val (status, text) = http("http://$host:$port/pair", body, null, 8_000)
            when (status) {
                200 -> {
                    val o = JSONObject(text)
                    savePaired(PairedPc(o.getString("id"), o.optString("name", "PC"), host, port, o.getString("token")))
                    null
                }
                403 -> "Wrong code. Check the code on the PC."
                else -> "PC answered $status."
            }
        } catch (e: IOException) {
            "Can't reach $host:$port. Same Wi-Fi? Firewall allowed?"
        }
    }

    suspend fun sync(manual: Boolean): String {
        if (lock.isLocked) return "Sync already running."
        return lock.withLock { runSync(manual) }
    }

    private suspend fun runSync(manual: Boolean): String {
        val pc = paired ?: return "Not paired."
        if (!manual && System.currentTimeMillis() - lastSync < 30_000) return "Synced recently."
        syncing = true
        return try {
            val target = reach(pc) ?: return finish("PC not found. Is the PC app open on the same Wi-Fi?")
            val payload = SyncCodec.encode(repo.snapshot())
            val (status, text) = withContext(Dispatchers.IO) {
                http("http://${target.host}:${target.port}/sync", payload, target.token, 60_000)
            }
            when (status) {
                200 -> {
                    repo.applySync(SyncCodec.decode(text))
                    lastSync = System.currentTimeMillis()
                    prefs.edit().putLong("lastSync", lastSync).apply()
                    finish("Synced with ${target.name}.")
                }
                401 -> {
                    savePaired(null)
                    finish("PC forgot this phone. Pair again.")
                }
                else -> finish("Sync failed (PC answered $status).")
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
            val (status, text) = http("http://$host:$port/ping", null, null, 2_500)
            if (status == 200) JSONObject(text).optString("id") else null
        } catch (e: IOException) {
            null
        }
    }

    private fun http(url: String, body: String?, token: String?, timeout: Int): Pair<Int, String> {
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
            return status to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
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
