package com.zirakusa.stone.nativeapp.data.persistence

import android.content.Context
import com.zirakusa.stone.core.BackupRules
import com.zirakusa.stone.core.BackupRules.Part
import com.zirakusa.stone.nativeapp.data.library.user.TwinInheritance
import com.zirakusa.stone.nativeapp.data.library.user.UserDataMerge
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local copy of the person's data (Ajustes › Copia de seguridad): settings, playlists, favourites, play counts, lyrics
 * typed in Stone, hidden files and the equalizer, as one JSON file the person saves where they want (SAF). Restoring
 * replaces only the parts the copy carries and only after the person said yes. What goes in: [BackupRules].
 *
 * Songs are named by their id, which is the phone's own `content://` address. Restored on the same phone they match
 * again; restored on another phone, the ids that phone does not have stay stored but are not shown, played or counted
 * (playlists, favourites and counts only resolve ids present in the library), so nothing fails.
 */
class StoneBackup(private val context: Context) {
    private val db = StoneDatabase.get(context)

    /** How many of each thing a copy holds, for the question before restoring. */
    data class Summary(val playlists: Int, val favorites: Int, val plays: Int, val settings: Int, val lyrics: Int,
        val hidden: Int) {
        fun json(): JSONObject = JSONObject().put("playlists", playlists).put("favorites", favorites).put("playCounts", plays)
            .put("settings", settings).put("lyrics", lyrics).put("hidden", hidden)
    }

    class Copy(val entries: Map<String, String>, val createdAt: Long) {
        val parts: Set<Part> get() = entries.keys.mapNotNullTo(mutableSetOf(), BackupRules::part)
        val summary: Summary get() = summarize(entries)
    }

    class InvalidBackup(message: String) : Exception(message)

    /** What a copy made now would hold. */
    fun current(): Copy = Copy(buildMap {
        db.forEachValueStartingWith("") { key, value -> if (BackupRules.include(key, value)) put(key, value) }
    }, System.currentTimeMillis())

    fun export(appVersion: String): String = exportOf(current(), appVersion)

    /**
     * The finished copy, built and checked in memory before anything is written to the chosen document: it must read
     * back as a Stone copy with every entry, or this throws and nothing is written.
     */
    fun exportChecked(appVersion: String): ByteArray {
        val copy = current()
        val bytes = exportOf(copy, appVersion).toByteArray()
        val back = JSONObject(bytes.decodeToString())
        check(back.optString("format") == BackupRules.FORMAT && back.optInt("version") == BackupRules.VERSION) { "bad copy" }
        val entries = back.optJSONObject("entries") ?: error("bad copy")
        check(entries.length() == copy.entries.size && copy.entries.all { (k, v) -> entries.optString(k, null) == v }) { "incomplete copy" }
        return bytes
    }

    private fun exportOf(copy: Copy, appVersion: String): String {
        return JSONObject().put("format", BackupRules.FORMAT).put("version", BackupRules.VERSION).put("app", appVersion)
            .put("createdAt", copy.createdAt)
            .put("entries", JSONObject().apply { copy.entries.toSortedMap().forEach { (k, v) -> put(k, v) } })
            .toString(1)
    }

    /** Reads a copy; any key outside [BackupRules] is ignored, so a crafted file cannot write elsewhere. */
    fun parse(text: String): Copy {
        if (text.length > MAX_CHARS) throw InvalidBackup("too large")
        val root = runCatching { JSONObject(text) }.getOrElse { throw InvalidBackup("not JSON") }
        if (root.optString("format") != BackupRules.FORMAT) throw InvalidBackup("not a Stone copy")
        if (root.optInt("version", 0) !in 1..BackupRules.VERSION) throw InvalidBackup("made by a newer Stone")
        val raw = root.optJSONObject("entries") ?: throw InvalidBackup("empty")
        val entries = buildMap {
            raw.keys().forEach { key ->
                val value = raw.opt(key) as? String ?: return@forEach
                if (BackupRules.include(key, value)) put(key, value)
            }
        }
        if (entries.isEmpty()) throw InvalidBackup("empty")
        return Copy(entries, root.optLong("createdAt", 0L))
    }

    /** Replaces the parts [copy] carries (and only those), in one transaction. */
    fun restore(copy: Copy) {
        val parts = copy.parts
        val remove = mutableListOf<String>()
        db.forEachValueStartingWith("") { key, value ->
            if (BackupRules.part(key) in parts && BackupRules.include(key, value)) remove += key
        }
        db.replace(remove, copy.entries)
    }

    /**
     * «Traer de Stone Lite»: lo que [copy] (una copia guardada en Stone Lite, que usa este mismo formato) sumaría a lo
     * que ya hay, sin quitar nada: listas, favoritas, contadores, ocultas y letras. Los ajustes y el ecualizador de
     * Stone no cambian. No guarda nada.
     */
    fun preview(copy: Copy): UserDataMerge.Result = UserDataMerge.merge(current().entries, copy.entries)

    /** Lo suma de una vez (o todo o nada) y devuelve lo sumado. */
    fun merge(copy: Copy): UserDataMerge.Report {
        val result = preview(copy)
        if (result.put.isNotEmpty()) db.replace(emptyList(), result.put)
        TwinInheritance(context).forget(result.songIds)
        return result.report
    }

    companion object {
        const val MAX_CHARS = 20_000_000

        fun summarize(entries: Map<String, String>): Summary {
            fun arrayLength(key: String) = entries[key]?.let { runCatching { JSONArray(it).length() }.getOrNull() } ?: 0
            return Summary(
                playlists = arrayLength("library.playlists"),
                favorites = arrayLength("favorites"),
                plays = entries.keys.count { it.startsWith("library.count:") },
                settings = entries.keys.count { BackupRules.part(it) == Part.SETTINGS },
                lyrics = entries["lyrics"]?.let { runCatching { JSONObject(it).length() }.getOrNull() } ?: 0,
                hidden = arrayLength("disposition.hidden"))
        }
    }
}
