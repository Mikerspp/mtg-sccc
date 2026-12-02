package com.mikerspp.mtglibrary.data

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

fun wishlistNotice(names: List<String>): String =
    if (names.size == 1) "${names[0]} left your wishlist" else "${names.size} cards left your wishlist"

suspend fun collectBatches(flow: Flow<String>, windowMs: Long = 700, onBatch: suspend (List<String>) -> Unit) = coroutineScope {
    val queue = Channel<String>(Channel.UNLIMITED)
    launch { flow.collect { queue.send(it) } }
    while (true) {
        val batch = mutableListOf(queue.receive())
        delay(windowMs)
        while (true) batch += queue.tryReceive().getOrNull() ?: break
        onBatch(batch)
    }
}
