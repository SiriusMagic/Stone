package com.zirakusa.stone.core

/** Manual order of a playlist (drag in the list, or `playlist_reorder`). Pure. */
object PlaylistMoves {
    /** [ids] with the item at [from] moved to [to]; out-of-range indexes leave the list as it is. */
    fun move(ids: List<String>, from: Int, to: Int): List<String> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        return ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * The order [wanted] gives (ids not in the list are ignored), followed by any song of [ids] it left out, in their
     * old order: a partial order never drops songs.
     */
    fun reorder(ids: List<String>, wanted: List<String>): List<String> {
        val known = ids.toSet()
        val first = wanted.distinct().filter { it in known }
        return first + ids.filterNot { it in first.toSet() }
    }
}
