package com.mikerspp.mtglibrary.desktop

import com.mikerspp.mtglibrary.data.SyncFriendLib
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File

data class FriendLib(val friendId: String, val name: String, val receivedAt: Long, val device: String, val json: String)

class FriendStore(dir: File) {
    private val file = File(dir, "friends.json")
    val libs = MutableStateFlow(load())

    private fun load(): Map<String, FriendLib> = runCatching {
        if (!file.exists()) return@runCatching emptyMap()
        val o = JSONObject(file.readText(Charsets.UTF_8))
        o.keySet().associateWith { id ->
            val f = o.getJSONObject(id)
            FriendLib(id, f.optString("name"), f.optLong("receivedAt"), f.optString("device"), f.optString("json"))
        }
    }.getOrDefault(emptyMap())

    private fun save(map: Map<String, FriendLib>) {
        val o = JSONObject()
        map.values.forEach { f ->
            o.put(f.friendId, JSONObject().put("name", f.name).put("receivedAt", f.receivedAt).put("device", f.device).put("json", f.json))
        }
        writeAtomically(file, o.toString())
    }

    @Synchronized
    fun merge(device: String, incoming: List<SyncFriendLib>, ids: List<String>?) {
        val before = libs.value
        val next = before.toMutableMap()
        incoming.forEach { f ->
            val old = next[f.friendId]
            if (old == null || f.receivedAt >= old.receivedAt) {
                next[f.friendId] = FriendLib(f.friendId, f.name, f.receivedAt, device, f.json)
            }
        }
        if (ids != null) {
            val keep = ids.toSet()
            next.values.removeAll { it.device == device && it.friendId !in keep }
        }
        if (next != before) {
            libs.value = next
            save(next)
        }
    }
}
