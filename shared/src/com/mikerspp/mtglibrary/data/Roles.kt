package com.mikerspp.mtglibrary.data

enum class TagRole(val tag: String, val label: String) {
    RAMP("ramp", "Ramp"),
    DRAW("draw", "Card draw"),
    REMOVAL("removal", "Removal"),
    WIPE("board-wipe", "Board wipe"),
    TUTOR("tutor", "Tutor");

    val bit: Int get() = 1 shl ordinal
}

const val ROLE_RECHECK_MS = 45L * 24 * 60 * 60 * 1000

private const val IDS_PER_QUERY = 19

fun matchesRoles(mask: Int?, selected: Set<TagRole>): Boolean =
    selected.isEmpty() || (mask != null && selected.any { mask and it.bit != 0 })

fun roleCounts(cards: List<CardEntity>, roles: Map<String, Int>): Map<TagRole, Int> {
    val masks = cards.map { it.oracleId }.distinct().mapNotNull { roles[it] }
    return TagRole.entries.associateWith { r -> masks.count { it and r.bit != 0 } }
}

suspend fun fetchRoleTags(
    api: Scryfall,
    oracleIds: List<String>,
    onProgress: (Int, Int) -> Unit,
    onChunk: suspend (Map<String, Int>) -> Unit,
) {
    var done = 0
    oracleIds.distinct().chunked(IDS_PER_QUERY).forEach { chunk ->
        val masks = chunk.associateWith { 0 }.toMutableMap()
        TagRole.entries.forEach { r ->
            api.taggedAmong(r.tag, chunk).forEach { id -> masks[id]?.let { masks[id] = it or r.bit } }
        }
        onChunk(masks)
        done += chunk.size
        onProgress(done, oracleIds.size)
    }
}
