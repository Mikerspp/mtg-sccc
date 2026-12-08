package com.mikerspp.mtglibrary.data

import kotlin.random.Random

enum class Zone(val label: String) {
    LIBRARY("Library"),
    HAND("Hand"),
    BATTLEFIELD("Battlefield"),
    GRAVEYARD("Graveyard"),
    EXILE("Exile"),
    COMMAND("Command zone"),
}

enum class Stage { MULLIGAN, BOTTOM, PLAY }

data class PlayCard(
    val uid: Int,
    val card: CardEntity,
    val tapped: Boolean = false,
    val counters: Int = 0,
    val token: Boolean = false,
    val commander: Boolean = false,
)

data class Game(
    val zones: Map<Zone, List<PlayCard>>,
    val stage: Stage = Stage.MULLIGAN,
    val mulligans: Int = 0,
    val freeMulligan: Boolean = false,
    val bottomLeft: Int = 0,
    val turn: Int = 0,
    val life: Int = 20,
    val nextUid: Int = 0,
    val note: String? = null,
) {
    fun cards(z: Zone): List<PlayCard> = zones[z].orEmpty()

    fun zoneOf(uid: Int): Zone? = zones.entries.firstOrNull { (_, l) -> l.any { it.uid == uid } }?.key

    fun find(uid: Int): PlayCard? = zones.values.firstNotNullOfOrNull { l -> l.firstOrNull { it.uid == uid } }

    val owed: Int get() = maxOf(0, mulligans - if (freeMulligan) 1 else 0)
}

fun deckForPlaytest(report: DeckReport): Pair<List<CardEntity>, List<CardEntity>> {
    val commanders = report.commanders.map { it.card }
    val ids = commanders.map { it.oracleId }.toSet()
    val library = report.lines.filter { it.board == BOARD_MAIN }.flatMap { l ->
        val n = if (l.card.oracleId in ids) l.quantity - 1 else l.quantity
        List(maxOf(n, 0)) { l.card }
    }
    return library to commanders
}

fun newGame(library: List<CardEntity>, commanders: List<CardEntity>, commanderFormat: Boolean, rng: Random): Game {
    var uid = 0
    val lib = library.map { PlayCard(uid++, it) }.shuffled(rng)
    val cmd = commanders.map { PlayCard(uid++, it, commander = true) }
    val game = Game(
        zones = mapOf(Zone.LIBRARY to lib, Zone.COMMAND to cmd),
        freeMulligan = commanderFormat,
        life = if (commanderFormat) 40 else 20,
        nextUid = uid,
    )
    return game.draw(7).copy(note = null)
}

private fun Game.setZone(z: Zone, list: List<PlayCard>) = copy(zones = zones + (z to list))

fun Game.draw(n: Int = 1): Game {
    val lib = cards(Zone.LIBRARY)
    val take = lib.take(n)
    val note = if (take.size < n) "Library is empty." else null
    return setZone(Zone.LIBRARY, lib.drop(take.size)).setZone(Zone.HAND, cards(Zone.HAND) + take).copy(note = note)
}

fun Game.mulligan(rng: Random): Game {
    if (stage != Stage.MULLIGAN) return this
    val lib = (cards(Zone.LIBRARY) + cards(Zone.HAND)).shuffled(rng)
    return setZone(Zone.HAND, emptyList()).setZone(Zone.LIBRARY, lib).copy(mulligans = mulligans + 1).draw(7)
}

fun Game.keep(): Game {
    if (stage != Stage.MULLIGAN) return this
    val owe = minOf(owed, cards(Zone.HAND).size)
    return if (owe > 0) copy(stage = Stage.BOTTOM, bottomLeft = owe, note = null) else startPlay()
}

private fun Game.startPlay() = copy(stage = Stage.PLAY, bottomLeft = 0, turn = 1, note = null)

fun Game.putOnBottom(uid: Int): Game {
    if (stage != Stage.BOTTOM || zoneOf(uid) != Zone.HAND) return this
    val next = move(uid, Zone.LIBRARY, bottom = true).copy(bottomLeft = bottomLeft - 1)
    return if (next.bottomLeft <= 0) next.startPlay() else next
}

fun Game.move(uid: Int, to: Zone, bottom: Boolean = false): Game {
    val from = zoneOf(uid) ?: return this
    val pc = find(uid) ?: return this
    val left = setZone(from, cards(from).filter { it.uid != uid })
    if (pc.token && to != Zone.BATTLEFIELD) return left.copy(note = null)
    val moved = if (to == Zone.BATTLEFIELD) pc else pc.copy(tapped = false, counters = 0)
    val target = left.cards(to)
    val list = if (to == Zone.LIBRARY && !bottom) listOf(moved) + target else target + moved
    return left.setZone(to, list).copy(note = null)
}

private fun Game.mapCard(uid: Int, change: (PlayCard) -> PlayCard): Game {
    val z = zoneOf(uid) ?: return this
    return setZone(z, cards(z).map { if (it.uid == uid) change(it) else it })
}

fun Game.toggleTap(uid: Int): Game = if (zoneOf(uid) == Zone.BATTLEFIELD) mapCard(uid) { it.copy(tapped = !it.tapped) } else this

fun Game.untapAll(): Game = setZone(Zone.BATTLEFIELD, cards(Zone.BATTLEFIELD).map { it.copy(tapped = false) })

fun Game.addCounter(uid: Int, delta: Int): Game = mapCard(uid) { it.copy(counters = maxOf(0, it.counters + delta)) }

fun Game.copyAsToken(uid: Int): Game {
    val pc = find(uid) ?: return this
    val token = PlayCard(nextUid, pc.card, token = true)
    return setZone(Zone.BATTLEFIELD, cards(Zone.BATTLEFIELD) + token).copy(nextUid = nextUid + 1)
}

fun Game.nextTurn(): Game {
    if (stage != Stage.PLAY) return this
    return untapAll().copy(turn = turn + 1).draw(1)
}

fun Game.shuffleLibrary(rng: Random): Game = setZone(Zone.LIBRARY, cards(Zone.LIBRARY).shuffled(rng)).copy(note = "Library shuffled.")

fun Game.mill(n: Int = 1): Game {
    val lib = cards(Zone.LIBRARY)
    val take = lib.take(n)
    return setZone(Zone.LIBRARY, lib.drop(take.size)).setZone(Zone.GRAVEYARD, cards(Zone.GRAVEYARD) + take).copy(note = null)
}

fun Game.lifeBy(delta: Int): Game = copy(life = life + delta)
