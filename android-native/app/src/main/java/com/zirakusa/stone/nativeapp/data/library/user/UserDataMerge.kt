package com.zirakusa.stone.nativeapp.data.library.user

import org.json.JSONArray
import org.json.JSONObject

/**
 * Suma datos de la persona (listas, favoritas, contadores, ocultas, letras) a los que ya hay en Stone, sin quitar nada
 * ni pisar lo escrito aquí. Trabaja sobre las claves de `StoneDatabase` y devuelve solo las que cambian, para
 * guardarlas de una vez. Puro, sin base de datos.
 */
object UserDataMerge {
    private const val PLAYLISTS = "library.playlists"
    private const val FAVORITES = "favorites"
    private const val RECENT = "library.recent"
    private const val COUNT = "library.count:"
    private const val HIDDEN = "disposition.hidden"
    private const val SHOWN = "disposition.shown"
    private const val MAX_ITEMS = 100_000
    private const val MAX_COUNT = 1_000_000
    private val TEXTS = listOf("lyrics", "lyrics-offsets")

    /** Lo que traería una copia, contando solo lo que Stone aún no tiene. */
    data class Report(val playlists: Int, val favorites: Int, val counters: Int, val hidden: Int, val lyrics: Int) {
        val total get() = playlists + favorites + counters + hidden + lyrics
    }

    class Result(val put: Map<String, String>, val report: Report, val songIds: Set<String>)

    /** Une [incoming] (las claves de una copia ya leída) a [current]. Lo que esté mal formado se descarta entero. */
    fun merge(current: Map<String, String>, incoming: Map<String, String>): Result {
        val put = HashMap<String, String>()
        val songs = HashSet<String>()

        val lists = saved(current[PLAYLISTS]).toMutableList()
        var listCount = 0
        playlists(incoming[PLAYLISTS]).forEach { new ->
            songs += new.songIds
            val at = lists.indexOfFirst { it.id == new.id || it.name.equals(new.name, ignoreCase = true) }
            if (at < 0) { lists += new; listCount++ } else {
                val union = (lists[at].songIds + new.songIds).distinct()
                if (union != lists[at].songIds) { lists[at] = lists[at].copy(songIds = union); listCount++ }
            }
        }
        if (listCount > 0) put[PLAYLISTS] = json(lists)

        val favorites = strings(current[FAVORITES])
        val newFavorites = ids(incoming[FAVORITES]).also(songs::addAll) - favorites.toSet()
        if (newFavorites.isNotEmpty()) put[FAVORITES] = JSONArray(favorites + newFavorites).toString()

        // El mayor de los dos: repetir la importación no suma dos veces las mismas escuchas.
        var counters = 0
        incoming.forEach { (key, value) ->
            if (!key.startsWith(COUNT) || !validId(key.removePrefix(COUNT))) return@forEach
            val count = value.toIntOrNull()?.takeIf { it in 1..MAX_COUNT } ?: return@forEach
            songs += key.removePrefix(COUNT)
            if (count > (current[key]?.toIntOrNull() ?: 0)) { put[key] = count.toString(); counters++ }
        }
        val recent = strings(current[RECENT])
        val newRecent = ids(incoming[RECENT]) - recent.toSet()
        if (newRecent.isNotEmpty() && recent.size < 100) put[RECENT] = JSONArray((recent + newRecent).take(100)).toString()

        // «id» con la fecha delante. Lo que la persona ya decidió en Stone (ver u ocultar) manda.
        val hidden = strings(current[HIDDEN]); val shown = strings(current[SHOWN])
        val decided = (hidden + shown).mapTo(HashSet()) { it.substringAfter('|') }
        fun fresh(key: String) = marked(incoming[key]).filter { it.substringAfter('|') !in decided }.distinctBy { it.substringAfter('|') }
        val newHidden = fresh(HIDDEN)
        val newShown = fresh(SHOWN).filter { s -> newHidden.none { it.substringAfter('|') == s.substringAfter('|') } }
        if (newHidden.isNotEmpty()) put[HIDDEN] = JSONArray(hidden + newHidden).toString()
        if (newShown.isNotEmpty()) put[SHOWN] = JSONArray(shown + newShown).toString()
        newHidden.mapTo(songs) { it.substringAfter('|') }

        var lyrics = 0
        TEXTS.forEach { key ->
            val mine = objectOf(current[key]); val theirs = objectOf(incoming[key])
            var changed = 0
            theirs.keys().forEach { id ->
                if (!validId(id) || mine.optString(id).isNotBlank()) return@forEach
                when (val value = theirs.opt(id)) { is String, is Number -> { mine.put(id, value); songs += id; changed++ } }
            }
            if (changed > 0) put[key] = mine.toString()
            if (key == "lyrics") lyrics = changed
        }
        return Result(put, Report(listCount, newFavorites.size, counters, newHidden.size, lyrics), songs)
    }

    /**
     * La canción [original] ya no se ve porque existe su conversión [twin]: esta hereda favorita, listas (justo detrás),
     * contador y letra. Los datos del original se quedan guardados, por si la conversión desaparece.
     */
    fun inherit(current: Map<String, String>, original: String, twin: String): Map<String, String> {
        val put = HashMap<String, String>()
        val favorites = strings(current[FAVORITES])
        if (original in favorites && twin !in favorites) put[FAVORITES] = JSONArray(favorites + twin).toString()
        val lists = saved(current[PLAYLISTS])
        val updated = lists.map { list ->
            val at = list.songIds.indexOf(original)
            if (at < 0 || twin in list.songIds) list
            else list.copy(songIds = list.songIds.toMutableList().apply { add(at + 1, twin) })
        }
        if (updated != lists) put[PLAYLISTS] = json(updated)
        val plays = current[COUNT + original]?.toIntOrNull() ?: 0
        if (plays > (current[COUNT + twin]?.toIntOrNull() ?: 0)) put[COUNT + twin] = plays.toString()
        TEXTS.forEach { key ->
            val values = objectOf(current[key])
            if (values.has(original) && !values.has(twin)) put[key] = values.put(twin, values.get(original)).toString()
        }
        return put
    }

    /** Los ids son la dirección del archivo en este teléfono («local:content://…»); lo demás no se guarda. */
    private fun validId(id: String) = id.length in 7..4_000 && id.none { it.isISOControl() } &&
        (id.startsWith("local:content://") || id.startsWith("local:file://"))

    private fun strings(value: String?): List<String> = runCatching {
        JSONArray(value ?: "[]").let { a -> List(a.length()) { a.opt(it) as? String } }.filterNotNull()
    }.getOrDefault(emptyList())

    // Lo de la copia se valida pieza a pieza; lo que Stone ya tiene guardado se respeta tal cual.
    private fun ids(value: String?) = strings(value).take(MAX_ITEMS).filter(::validId).distinct()
    private fun marked(value: String?) = strings(value).take(MAX_ITEMS).filter { entry ->
        validId(entry.substringAfter('|')) && entry.substringBefore('|').toLongOrNull() != null }

    private fun objectOf(value: String?) = runCatching { JSONObject(value ?: "{}") }.getOrDefault(JSONObject())

    private fun saved(value: String?): List<StonePlaylist> = runCatching {
        val array = JSONArray(value ?: "[]")
        List(array.length()) { array.getJSONObject(it) }.map { item ->
            StonePlaylist(item.getString("id"), item.getString("name"), strings(item.optJSONArray("songIds")?.toString()))
        }
    }.getOrDefault(emptyList())

    private fun playlists(value: String?): List<StonePlaylist> = runCatching {
        val array = JSONArray(value ?: "[]")
        List(array.length().coerceAtMost(MAX_ITEMS)) { array.optJSONObject(it) }.mapNotNull { item ->
            val id = (item?.opt("id") as? String)?.takeIf { it.isNotBlank() && it.length <= 200 } ?: return@mapNotNull null
            val name = (item.opt("name") as? String).orEmpty().filterNot { it.isISOControl() }.trim().take(200)
            if (name.isEmpty()) null else StonePlaylist(id, name, ids(item.optJSONArray("songIds")?.toString()))
        }
    }.getOrDefault(emptyList())

    private fun json(lists: List<StonePlaylist>) = JSONArray().apply {
        lists.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("songIds", JSONArray(it.songIds))) }
    }.toString()
}
