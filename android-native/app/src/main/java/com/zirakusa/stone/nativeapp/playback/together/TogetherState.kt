package com.zirakusa.stone.nativeapp.playback.together

import org.json.JSONArray
import org.json.JSONObject

/** Dónde está la persona. */
enum class TogetherPhase { OUT, HOST, SEARCHING, JOINING, INSIDE }

/** Lo que no salió bien, para que la pantalla lo diga. */
enum class TogetherProblem { NO_PERMISSION, NO_RADIO, NOT_ADMITTED, HOST_LEFT, SONG_REFUSED, SONG_TOO_BIG, NO_ENGINE }

data class TogetherPhone(val id: Int, val name: String)

/** [here]: la copia ya está en este teléfono. [mute]: este teléfono no sabe abrirla. */
data class TogetherSong(val key: String, val title: String, val artist: String, val durationMs: Long, val by: Int,
    val here: Boolean = false, val mute: Boolean = false)

/** El grupo como lo cuenta el motor. [me] es -1 hasta que el anfitrión da sitio. */
data class TogetherGroup(val host: Boolean = false, val me: Int = -1, val lost: Boolean = false, val open: Boolean = true,
    val playing: Boolean = false, val key: String = "", val positionMs: Long = 0, val marginMs: Double = -1.0,
    val copying: String? = null, val phones: List<TogetherPhone> = emptyList(), val songs: List<TogetherSong> = emptyList()) {
    val now: TogetherSong? get() = songs.firstOrNull { it.key == key }
    val next: List<TogetherSong> get() = songs.drop(songs.indexOfFirst { it.key == key } + 1)
    fun phone(id: Int): String? = phones.firstOrNull { it.id == id }?.name

    companion object {
        fun parse(json: String?): TogetherGroup? = runCatching {
            val o = JSONObject(json ?: return null)
            TogetherGroup(o.getBoolean("host"), if (o.getBoolean("inside")) o.getInt("me") else -1, o.getBoolean("lost"),
                o.getBoolean("open"), o.getBoolean("playing"), o.getString("key"), o.getLong("positionMs"), o.getDouble("marginMs"),
                if (o.isNull("copying")) null else o.getString("copying"),
                o.getJSONArray("phones").items { TogetherPhone(it.getInt("id"), it.getString("name")) },
                o.getJSONArray("songs").items { TogetherSong(it.getString("key"), it.getString("title"), it.getString("artist"),
                    it.getLong("durationMs"), it.getInt("by"), it.getBoolean("here"), it.getBoolean("mute")) })
        }.getOrNull()
    }
}

internal fun <T> JSONArray.items(read: (JSONObject) -> T): List<T> = List(length()) { read(getJSONObject(it)) }

/** Un teléfono que ofrece escuchar juntos. */
data class TogetherFound(val id: String, val name: String)
/** Alguien se conecta: [code] tiene que ser el mismo en las dos pantallas. */
data class TogetherRequest(val id: String, val name: String, val code: String)

/** Lo que pinta la pantalla. [paused]: en este teléfono, porque otra app suena o la persona lo pidió. */
data class TogetherScreen(val phase: TogetherPhase = TogetherPhase.OUT, val group: TogetherGroup = TogetherGroup(),
    val found: List<TogetherFound> = emptyList(), val requests: List<TogetherRequest> = emptyList(), val hostName: String = "",
    val problem: TogetherProblem? = null, val adjustMs: Int = 0, val side: Int = 0, val paused: Boolean = false,
    val offering: Boolean = false) {
    val active get() = phase == TogetherPhase.HOST || phase == TogetherPhase.INSIDE
}

/** Permisos que pide Nearby Connections en cada Android; se piden al entrar en «Escuchar juntos», nunca antes. */
fun togetherPermissions(sdk: Int): List<String> {
    val bluetooth = listOf("SCAN", "ADVERTISE", "CONNECT").map { "android.permission.BLUETOOTH_$it" }
    val location = "android.permission.ACCESS_FINE_LOCATION"
    return when {
        sdk >= 33 -> bluetooth + "android.permission.NEARBY_WIFI_DEVICES"
        sdk >= 31 -> bluetooth + location + "android.permission.ACCESS_COARSE_LOCATION"
        else -> listOf(location)
    }
}
