@file:OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)

package com.mikerspp.mtglibrary.trade

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.mikerspp.mtglibrary.data.CardEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

enum class LinkState { OFF, READY, CONNECTING, CONNECTED }

data class Peer(val id: String, val name: String)

data class Invite(val id: String, val token: String, val name: String)

private const val SERVICE = "com.mikerspp.mtglibrary.trade"
private const val QR_PREFIX = "mtgtrade:"
private val STRATEGY = Strategy.P2P_POINT_TO_POINT

fun parseInvite(text: String): Invite? {
    if (!text.startsWith(QR_PREFIX)) return null
    val parts = text.removePrefix(QR_PREFIX).split(":", limit = 3)
    if (parts.size != 3 || parts[0].isBlank() || parts[1].isBlank()) return null
    return Invite(parts[0], parts[1], runCatching { URLDecoder.decode(parts[2], "UTF-8") }.getOrDefault("Friend"))
}

fun nearbyPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.NEARBY_WIFI_DEVICES,
    )
    Build.VERSION.SDK_INT >= 31 -> arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )
    else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
}

private data class EndpointName(val id: String, val name: String, val token: String?)

private fun parseName(text: String): EndpointName? {
    val parts = text.split("|")
    if (parts.size < 2 || parts[0].isBlank()) return null
    return EndpointName(parts[0], parts[1], parts.getOrNull(2)?.takeIf { it.isNotBlank() })
}

private fun newToken() = UUID.randomUUID().toString().replace("-", "").take(8)

class TradeLink(private val context: Context, private val store: TradeStore, private val scope: CoroutineScope) {
    private val client by lazy { Nearby.getConnectionsClient(context) }

    var state by mutableStateOf(LinkState.OFF)
        private set
    var peer by mutableStateOf<Peer?>(null)
        private set
    var target by mutableStateOf<Peer?>(null)
        private set
    var peerBinder by mutableStateOf<List<TradeCard>>(emptyList())
        private set
    var peerWants by mutableStateOf<Set<String>>(emptySet())
        private set
    var myCards by mutableStateOf<List<TradeCard>>(emptyList())
        private set
    var myWants by mutableStateOf<Set<String>>(emptySet())
        private set
    var offer by mutableStateOf<Offer?>(null)
        private set
    var accepting by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var token by mutableStateOf(newToken())
        private set

    val givePicks = mutableStateMapOf<String, Int>()
    val getPicks = mutableStateMapOf<String, Int>()
    val events = MutableSharedFlow<String>(extraBufferCapacity = 8)

    private var endpoint: String? = null
    private var requested: String? = null
    private var targetToken: String? = null
    private var pendingPeer: Peer? = null
    private var accepted: String? = null
    private val early = mutableListOf<Msg>()
    private var users = 0
    private var stopJob: Job? = null
    private var helloJob: Job? = null
    private var libraryJob: Job? = null
    private var connectJob: Job? = null
    private val joiner = Frames.Joiner()

    val inviteText: String
        get() = "$QR_PREFIX${store.myId}:$token:${URLEncoder.encode(store.myName, "UTF-8")}"

    val myId: String get() = store.myId

    fun retain() {
        users++
        stopJob?.cancel()
        if (state == LinkState.OFF) startAdvertising()
    }

    fun release() {
        users = maxOf(users - 1, 0)
        if (users > 0) return
        stopJob?.cancel()
        stopJob = scope.launch(Dispatchers.Main) {
            delay(1500)
            if (users == 0 && state != LinkState.CONNECTED) shutdown()
        }
    }

    private fun startAdvertising() {
        state = LinkState.READY
        error = null
        val options = AdvertisingOptions.Builder().setStrategy(STRATEGY).build()
        client.startAdvertising("${store.myId}|${store.myName}", SERVICE, lifecycle, options)
            .addOnFailureListener { e -> if (code(e) != ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING) error = describe(e) }
    }

    private fun shutdown() {
        connectJob?.cancel()
        helloJob?.cancel()
        libraryJob?.cancel()
        client.stopAllEndpoints()
        resetSession()
        target = null
        targetToken = null
        requested = null
        state = LinkState.OFF
    }

    fun connect(id: String, name: String, inviteToken: String? = null) {
        if (state == LinkState.OFF || state == LinkState.CONNECTED) return
        if (id == store.myId) {
            error = "That's your own code."
            return
        }
        target = Peer(id, name)
        targetToken = inviteToken
        state = LinkState.CONNECTING
        error = null
        val options = DiscoveryOptions.Builder().setStrategy(STRATEGY).build()
        client.startDiscovery(SERVICE, discovery, options).addOnFailureListener { e ->
            if (code(e) != ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING) {
                cancelConnect()
                error = describe(e)
            }
        }
        connectJob?.cancel()
        connectJob = scope.launch(Dispatchers.Main) {
            delay(45_000)
            if (state == LinkState.CONNECTING) {
                cancelConnect()
                error = "$name not found. Both phones need the Trade tab open, close together."
            }
        }
    }

    fun cancelConnect() {
        connectJob?.cancel()
        client.stopDiscovery()
        requested?.let { client.disconnectFromEndpoint(it) }
        requested = null
        target = null
        targetToken = null
        if (state == LinkState.CONNECTING) state = LinkState.READY
    }

    fun disconnect() {
        val id = endpoint ?: return
        client.disconnectFromEndpoint(id)
        onLost(announce = false)
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val t = target ?: return
            val found = parseName(info.endpointName) ?: return
            if (found.id != t.id) return
            val wait = if (targetToken == null && store.myId > found.id) 2000L else 0L
            scope.launch(Dispatchers.Main) {
                delay(wait)
                if (state != LinkState.CONNECTING || target?.id != found.id) return@launch
                requested = endpointId
                val name = listOfNotNull(store.myId, store.myName, targetToken).joinToString("|")
                client.requestConnection(name, endpointId, lifecycle).addOnFailureListener { e ->
                    if (code(e) != ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT && state == LinkState.CONNECTING) {
                        cancelConnect()
                        error = describe(e)
                    }
                }
            }
        }

        override fun onEndpointLost(endpointId: String) = Unit
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val p = parseName(info.endpointName)
            if (p == null || state == LinkState.CONNECTED || state == LinkState.OFF) {
                client.rejectConnection(endpointId)
                return
            }
            val incoming = info.isIncomingConnection
            scope.launch(Dispatchers.Main) {
                val ok = if (incoming) {
                    (p.token != null && p.token == token) || p.id == target?.id || store.isFriend(p.id)
                } else {
                    p.id == target?.id
                }
                if (ok && state != LinkState.CONNECTED) {
                    pendingPeer = Peer(p.id, p.name)
                    accepted = endpointId
                    early.clear()
                    client.acceptConnection(endpointId, payloads)
                } else {
                    client.rejectConnection(endpointId)
                }
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val p = pendingPeer
            if (result.status.isSuccess && p != null && state != LinkState.CONNECTED) {
                onConnected(endpointId, p)
            } else if (result.status.isSuccess) {
                client.disconnectFromEndpoint(endpointId)
            } else if (state == LinkState.CONNECTING && endpointId == requested) {
                cancelConnect()
                error = if (result.status.statusCode == ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED) {
                    "They didn't accept. Scan their code again."
                } else {
                    "Couldn't connect. Try again."
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (endpointId == endpoint) onLost(announce = true)
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (endpointId != endpoint && endpointId != accepted) return
            val bytes = payload.asBytes() ?: return
            val text = runCatching { joiner.add(bytes) }.getOrNull() ?: return
            val msg = runCatching { TradeCodec.decode(text) }.getOrNull() ?: return
            if (endpoint == null) {
                early.add(msg)
                return
            }
            scope.launch(Dispatchers.Main) { handle(msg) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private fun onConnected(endpointId: String, p: Peer) {
        connectJob?.cancel()
        endpoint = endpointId
        requested = null
        pendingPeer = null
        peer = p
        target = null
        targetToken = null
        state = LinkState.CONNECTED
        error = null
        token = newToken()
        client.stopDiscovery()
        client.stopAdvertising()
        scope.launch { store.saveFriend(p.id, p.name) }
        helloJob?.cancel()
        helloJob = scope.launch(Dispatchers.Main) {
            combine(store.available, store.wantIds) { cards, wants -> Msg.Hello(cards, wants) }
                .distinctUntilChanged()
                .collect { hello ->
                    myCards = hello.binder
                    myWants = hello.wants
                    clamp(givePicks, myCards)
                    send(hello)
                }
        }
        libraryJob?.cancel()
        libraryJob = scope.launch(Dispatchers.Main) {
            store.sharesWith(p.id).distinctUntilChanged().flatMapLatest { on ->
                if (on) store.libraryCards.debounce(1_500).map { Msg.Library(it) } else flowOf(Msg.Library(null))
            }.collect { send(it) }
        }
        events.tryEmit("Connected to ${p.name}")
        val queued = early.toList()
        early.clear()
        accepted = null
        scope.launch(Dispatchers.Main) { queued.forEach { handle(it) } }
    }

    private fun onLost(announce: Boolean) {
        val name = peer?.name
        helloJob?.cancel()
        libraryJob?.cancel()
        endpoint = null
        resetSession()
        if (users > 0) startAdvertising() else state = LinkState.OFF
        if (announce && name != null) events.tryEmit("$name disconnected")
    }

    private fun resetSession() {
        peer = null
        pendingPeer = null
        accepted = null
        early.clear()
        peerBinder = emptyList()
        peerWants = emptySet()
        myCards = emptyList()
        myWants = emptySet()
        offer = null
        accepting = false
        givePicks.clear()
        getPicks.clear()
        joiner.clear()
    }

    private fun send(m: Msg) {
        val id = endpoint ?: return
        Frames.split(TradeCodec.encode(m)).forEach { client.sendPayload(id, Payload.fromBytes(it)) }
    }

    private suspend fun handle(m: Msg) {
        val p = peer ?: return
        when (m) {
            is Msg.Hello -> {
                peerBinder = m.binder
                peerWants = m.wants
                clamp(getPicks, peerBinder)
            }
            is Msg.Propose -> {
                val o = m.offer
                if (o.from != p.id) return
                val cur = offer
                if (cur != null) {
                    val same = cur.tradeId == o.tradeId
                    if (same && o.rev < cur.rev) return
                    if (cur.from == store.myId && (!same || o.rev == cur.rev) && store.myId < o.from) return
                }
                offer = o
                accepting = false
                loadPicks(o)
                events.tryEmit("${p.name} sent an offer")
            }
            is Msg.Accept -> {
                val o = offer ?: return
                if (o.tradeId != m.tradeId || o.rev != m.rev || o.from != store.myId) return
                val short = shortOf(o.give)
                if (short != null) {
                    send(Msg.Decline(o.tradeId, "${store.myName} no longer has $short free."))
                    clearOffer()
                    events.tryEmit("Couldn't confirm. $short is no longer free.")
                    return
                }
                store.commit(o.tradeId, p.id, p.name, give = o.give, get = o.get)
                send(Msg.Confirm(o.tradeId, o.rev))
                clearOffer()
                events.tryEmit("Trade agreed. It's in Pending.")
            }
            is Msg.Confirm -> {
                val o = offer ?: return
                if (o.tradeId != m.tradeId || o.rev != m.rev || o.from != p.id || !accepting) return
                store.commit(o.tradeId, p.id, p.name, give = o.get, get = o.give)
                clearOffer()
                events.tryEmit("Trade agreed. It's in Pending.")
            }
            is Msg.Decline -> {
                val o = offer
                if (o != null && o.tradeId != m.tradeId) return
                clearOffer()
                events.tryEmit(m.reason.ifBlank { "${p.name} declined" })
            }
            is Msg.Library -> {
                val cards = m.cards
                if (cards == null) {
                    store.dropFriendLibrary(p.id)
                } else if (store.saveFriendLibrary(p.id, cards)) {
                    events.tryEmit("${p.name} shared their library. Open it from Friends.")
                }
            }
        }
    }

    private suspend fun shortOf(lines: List<TradeLine>): String? {
        val avail = store.availableNow()
        return lines.firstOrNull { (avail[lineKey(it.card.id, it.foil)] ?: 0) < it.quantity }?.card?.name
    }

    private fun clearOffer() {
        offer = null
        accepting = false
        givePicks.clear()
        getPicks.clear()
    }

    private fun loadPicks(o: Offer) {
        givePicks.clear()
        getPicks.clear()
        o.get.forEach { givePicks[lineKey(it.card.id, it.foil)] = it.quantity }
        o.give.forEach { getPicks[lineKey(it.card.id, it.foil)] = it.quantity }
    }

    private fun clamp(picks: MutableMap<String, Int>, cards: List<TradeCard>) {
        val byId = cards.associateBy { it.card.id }
        picks.keys.toList().forEach { key ->
            val c = byId[key.substringBefore("|")]
            val max = if (key.endsWith("|true")) c?.foil ?: 0 else c?.normal ?: 0
            val q = minOf(picks[key] ?: 0, max)
            if (q <= 0) picks.remove(key) else picks[key] = q
        }
    }

    fun pick(mine: Boolean, card: CardEntity, foil: Boolean, delta: Int) {
        val picks = if (mine) givePicks else getPicks
        val c = (if (mine) myCards else peerBinder).firstOrNull { it.card.id == card.id }
        val max = if (foil) c?.foil ?: 0 else c?.normal ?: 0
        val key = lineKey(card.id, foil)
        val q = ((picks[key] ?: 0) + delta).coerceIn(0, max)
        if (q == 0) picks.remove(key) else picks[key] = q
    }

    fun linesOf(mine: Boolean): List<TradeLine> {
        val picks = if (mine) givePicks else getPicks
        val byId = (if (mine) myCards else peerBinder).associateBy { it.card.id }
        return picks.mapNotNull { (key, q) ->
            byId[key.substringBefore("|")]?.let { TradeLine(it.card, key.endsWith("|true"), q) }
        }.sortedBy { it.card.name.lowercase() }
    }

    val picksMatchOffer: Boolean
        get() {
            val o = offer ?: return false
            val mine = if (o.from == store.myId) o.give else o.get
            val theirs = if (o.from == store.myId) o.get else o.give
            return mine.associate { lineKey(it.card.id, it.foil) to it.quantity } == givePicks.toMap() &&
                theirs.associate { lineKey(it.card.id, it.foil) to it.quantity } == getPicks.toMap()
        }

    fun propose() {
        if (peer == null) return
        val giveLines = linesOf(true)
        val getLines = linesOf(false)
        if (giveLines.isEmpty() && getLines.isEmpty()) return
        val cur = offer
        val o = Offer(cur?.tradeId ?: UUID.randomUUID().toString(), (cur?.rev ?: 0) + 1, store.myId, giveLines, getLines)
        offer = o
        accepting = false
        send(Msg.Propose(o))
    }

    fun accept() {
        val o = offer ?: return
        if (o.from == store.myId || accepting) return
        scope.launch(Dispatchers.Main) {
            val short = shortOf(o.get)
            if (short != null) {
                events.tryEmit("$short is no longer free.")
                return@launch
            }
            accepting = true
            send(Msg.Accept(o.tradeId, o.rev))
        }
    }

    fun decline() {
        val o = offer ?: return
        val text = if (o.from == store.myId) "${store.myName} withdrew the offer." else "${store.myName} declined."
        send(Msg.Decline(o.tradeId, text))
        clearOffer()
    }

    fun clearPicks() {
        val o = offer
        if (o != null && o.from != store.myId) loadPicks(o) else {
            givePicks.clear()
            getPicks.clear()
        }
    }
}

private fun code(e: Exception): Int? = (e as? ApiException)?.statusCode

private fun describe(e: Exception): String {
    val c = code(e)
    return if (c != null && c in 8030..8040) {
        "Nearby permissions missing. Allow them in app settings."
    } else {
        "Nearby failed${c?.let { " ($it)" } ?: ""}. Turn on Bluetooth, Wi-Fi and location, then try again."
    }
}
