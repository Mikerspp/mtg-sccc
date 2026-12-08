package com.mikerspp.mtglibrary.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mikerspp.mtglibrary.data.SYNC_PORT
import com.mikerspp.mtglibrary.data.SYNC_SERVICE
import com.mikerspp.mtglibrary.data.SyncCodec
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.SecureRandom
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo
import kotlin.concurrent.thread

class SyncServer(private val repo: DesktopRepository, private val settings: Settings) {
    private val random = SecureRandom()
    private var server: HttpServer? = null
    private val dns = mutableListOf<JmDNS>()
    private var failedAttempts = 0

    var code by mutableStateOf(makeCode())
        private set
    var running by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var addresses by mutableStateOf<List<String>>(emptyList())
        private set
    val events = mutableStateListOf<String>()
    val lastSeen = mutableStateMapOf<String, Long>()

    private fun makeCode() = (100_000 + random.nextInt(900_000)).toString()

    fun newCode() {
        code = makeCode()
        failedAttempts = 0
    }

    private fun log(message: String) {
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        events.add(0, "$time  $message")
        while (events.size > 30) events.removeAt(events.lastIndex)
    }

    fun start() {
        try {
            val http = HttpServer.create(InetSocketAddress(SYNC_PORT), 0)
            http.createContext("/ping") { ex -> respond(ex) { 200 to info().toString() } }
            http.createContext("/pair") { ex -> respond(ex) { pair(ex) } }
            http.createContext("/sync") { ex -> respond(ex) { sync(ex) } }
            http.createContext("/events") { ex -> respond(ex) { events(ex) } }
            http.executor = Executors.newFixedThreadPool(12)
            http.start()
            server = http
            running = true
        } catch (e: Exception) {
            error = "Can't open port $SYNC_PORT. Is another copy of MTG Library running? (${e.message})"
            return
        }
        val lan = lanAddresses()
        addresses = lan.map { it.hostAddress }
        thread(isDaemon = true, name = "mdns") { advertise(lan) }
    }

    fun stop() {
        runCatching { server?.stop(0) }
        dns.forEach { d ->
            runCatching {
                d.unregisterAllServices()
                d.close()
            }
        }
        dns.clear()
        running = false
    }

    private fun info() = JSONObject().put("id", settings.pcId).put("name", settings.pcName)

    private fun respond(ex: HttpExchange, block: () -> Pair<Int, String>) {
        try {
            val (status, body) = try {
                block()
            } catch (e: Exception) {
                500 to JSONObject().put("error", e.message ?: "error").toString()
            }
            val bytes = body.toByteArray(Charsets.UTF_8)
            if (!ex.responseHeaders.containsKey("X-Seq")) ex.responseHeaders.add("X-Seq", repo.currentSeq.toString())
            ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        } finally {
            ex.close()
        }
    }

    private fun body(ex: HttpExchange) = ex.requestBody.use { it.readBytes().toString(Charsets.UTF_8) }

    private fun pair(ex: HttpExchange): Pair<Int, String> {
        if (ex.requestMethod != "POST") return 405 to "{}"
        val o = JSONObject(body(ex))
        val given = o.optString("code").trim()
        val device = o.optString("device", "Phone").ifBlank { "Phone" }
        if (given != code) {
            failedAttempts++
            if (failedAttempts >= 10) newCode()
            log("Wrong pairing code from $device")
            return 403 to "{}"
        }
        val token = ByteArray(24).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        settings.addDevice(token, device)
        newCode()
        log("Paired with $device")
        return 200 to info().put("token", token).toString()
    }

    private fun device(ex: HttpExchange): PairedDevice? {
        val token = ex.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")?.trim()
        return token?.let { settings.devices[it] }
    }

    private fun query(ex: HttpExchange): Map<String, String> =
        ex.requestURI.rawQuery.orEmpty().split("&").filter { "=" in it }.associate {
            it.substringBefore("=") to it.substringAfter("=")
        }

    private fun sync(ex: HttpExchange): Pair<Int, String> {
        if (ex.requestMethod != "POST") return 405 to "{}"
        val device = device(ex) ?: return 401 to "{}"
        val since = query(ex)["since"]?.toLongOrNull()
        val remote = SyncCodec.decode(body(ex))
        repo.friends.merge(device.token, remote.friendLibs, remote.friendIds)
        val (reply, seq) = repo.mergeIncoming(remote, since)
        ex.responseHeaders.set("X-Seq", seq.toString())
        ex.responseHeaders.set("X-Features", "trade,staged,decks,friends")
        lastSeen[device.token] = System.currentTimeMillis()
        settings.touch(device.token)
        val sent = changes(remote)
        val got = changes(reply)
        if (since == null || sent > 0) log("${device.name}: sent $sent changes, received $got")
        return 200 to SyncCodec.encode(reply)
    }

    private fun changes(s: com.mikerspp.mtglibrary.data.SyncState) =
        s.entries.size + s.decks.size + s.deckCards.size + s.tombstones.size + s.binder.size + s.wants.size + s.trades.size +
            s.staged.size

    private fun events(ex: HttpExchange): Pair<Int, String> {
        val device = device(ex) ?: return 401 to "{}"
        val since = query(ex)["since"]?.toLongOrNull() ?: 0L
        lastSeen[device.token] = System.currentTimeMillis()
        val seq = runBlocking { repo.awaitChange(since, 25_000) }
        lastSeen[device.token] = System.currentTimeMillis()
        return 200 to JSONObject().put("seq", seq).toString()
    }

    private fun lanAddresses(): List<InetAddress> {
        val skip = listOf("virtual", "vethernet", "vmware", "vbox", "hyper-v", "docker", "wsl", "tailscale", "zerotier", "bluetooth", "loopback", "tap", "tun")
        val all = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        fun v4(list: List<NetworkInterface>) = list.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
        val real = all.filterNot { n ->
            val label = (n.displayName + " " + n.name).lowercase()
            n.isVirtual || skip.any { label.contains(it) }
        }
        return v4(real).ifEmpty { v4(all) }
    }

    private fun advertise(addresses: List<InetAddress>) {
        val name = "MTG Library on ${settings.pcName}"
        addresses.forEach { addr ->
            runCatching {
                val d = JmDNS.create(addr, settings.pcName)
                d.registerService(
                    ServiceInfo.create("$SYNC_SERVICE.local.", name, SYNC_PORT, 0, 0, mapOf("id" to settings.pcId))
                )
                synchronized(dns) { dns.add(d) }
            }
        }
    }
}
