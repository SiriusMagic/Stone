package com.zirakusa.stone.nativeapp.data.library.user

import android.content.Context
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import org.json.JSONObject

/**
 * Cuando la biblioteca deja de enseñar un original porque ya está su conversión (`ConvertedTwins`), la conversión
 * hereda una sola vez lo que la persona hizo con el original ([UserDataMerge.inherit]); así, quitar luego la favorita
 * o sacarla de una lista vale para siempre.
 */
class TwinInheritance(context: Context) {
    private val database = StoneDatabase.get(context)

    /** [twins]: id del original → id de su conversión. True si cambió algo de la persona. */
    fun apply(twins: Map<String, String>): Boolean = synchronized(lock) {
        if (twins.isEmpty()) return false
        val done = done()
        val fresh = twins.filter { (original, twin) -> done.optString(original) != twin }
        if (fresh.isEmpty()) return false
        val now = HashMap(userData(database))
        val changes = HashMap<String, String>()
        fresh.forEach { (original, twin) ->
            UserDataMerge.inherit(now, original, twin).also { now += it; changes += it }
            done.put(original, twin)
        }
        database.replace(emptyList(), changes + (KEY to done.toString()))
        changes.isNotEmpty()
    }

    /** Llegaron datos nuevos de [originals] (traídos de otra app): se vuelven a heredar. */
    fun forget(originals: Set<String>) = synchronized(lock) {
        val done = done()
        val known = originals.filter(done::has)
        if (known.isNotEmpty()) { known.forEach(done::remove); database.putString(KEY, done.toString()) }
    }

    private fun done() = runCatching { JSONObject(database.getString(KEY) ?: "{}") }.getOrDefault(JSONObject())

    private companion object {
        const val KEY = "twins.inherited"
        val lock = Any()
        fun userData(database: StoneDatabase): Map<String, String> = buildMap {
            database.forEachValueStartingWith("library.") { key, value -> put(key, value) }
            listOf("favorites", "lyrics", "lyrics-offsets").forEach { key -> database.getString(key)?.let { put(key, it) } }
        }
    }
}
