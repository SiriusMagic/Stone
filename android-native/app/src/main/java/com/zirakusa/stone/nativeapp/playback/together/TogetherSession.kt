package com.zirakusa.stone.nativeapp.playback.together

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.motor.TogetherNative
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Un rato escuchando juntos, de principio a fin. Las reglas las pone el motor ([TogetherNative]); aquí se unen con la
 * conexión ([Air]), los archivos ([TogetherFiles]) y el reproductor. Todo en el hilo principal, salvo leer y copiar.
 */
internal class TogetherSession(private val name: String, private val scope: CoroutineScope,
    private val files: TogetherFiles, private val host: HostPlayer?, private val guest: GuestPlayer?,
    newAir: (AirEvents) -> Air, start: TogetherScreen, private val change: ((TogetherScreen) -> TogetherScreen) -> Unit) : AirEvents {
    private class Copy(val key: String, val size: Long)
    /** Lo que se sabe de una canción del anfitrión: null mientras no se pueda compartir. */
    private class Known(val print: TogetherFiles.Print?)

    private val air = newAir(this)
    private val group = TogetherNative.open(host != null, name)
    private var screen = start
    private var loop: Job? = null
    private var ended = false

    /** Quién tiene la puerta abierta: qué conexiones ya pasaron el código. */
    private val inside = HashSet<String>()
    /** Archivo de cada canción que se puede enviar. */
    private val sources = HashMap<String, String>()
    private val prints = HashMap<String, Known>()
    private var printing: Job? = null
    private val durations = HashMap<String, Long>()
    private val addedBy = HashMap<String, Int>()
    /** Anunciadas y llegadas, por (teléfono, envío): cualquiera de las dos puede llegar antes. */
    private val announced = HashMap<Pair<String, Long>, Copy>()
    private val arrived = HashMap<Pair<String, Long>, InputStream>()
    private val receiving = HashMap<String, Pair<Long, InputStream>>()
    private val offered = HashSet<String>()

    fun begin() {
        if (group == 0L) { finish(TogetherProblem.NO_ENGINE); return }
        if (host != null) {
            host.start(screen.adjustMs, screen.side)
            put { it.copy(phase = TogetherPhase.HOST, group = TogetherGroup(host = true, me = 0)) }
            door(true)
        } else {
            put { it.copy(phase = TogetherPhase.SEARCHING) }
            air.search()
        }
        loop = scope.launch { while (isActive) { beat(); delay(BEAT_MS) } }
    }

    // ── La persona ──

    /** (Anfitrión) si otros pueden encontrarlo. Anunciarse sin parar gasta y mete ruido en la radio. */
    fun door(open: Boolean) {
        if (host == null || ended) return
        air.stopAdvertising()
        if (open) air.advertise(name)
    }

    fun join(who: TogetherFound) {
        if (screen.phase != TogetherPhase.SEARCHING) return
        put { it.copy(phase = TogetherPhase.JOINING, hostName = who.name, requests = emptyList(), problem = null) }
        air.join(name, who.id)
    }

    /** (Anfitrión) el código coincide: que pase. */
    fun letIn(id: String) {
        if (screen.requests.none { it.id == id }) return
        inside += id
        put { s -> s.copy(requests = s.requests.filterNot { it.id == id }) }
        air.accept(id)
    }

    fun refuse(id: String) {
        put { s -> s.copy(requests = s.requests.filterNot { it.id == id }) }
        air.reject(id)
    }

    fun allow(on: Boolean) { TogetherNative.allow(group, on); beat() }

    fun adjust(ms: Int) { put { it.copy(adjustMs = ms) }; host?.adjust(ms); guest?.adjust(ms) }
    fun side(side: Int) { put { it.copy(side = side) }; host?.side(side); guest?.side(side) }
    fun pause(on: Boolean) { guest?.pause(on) }
    fun paused(on: Boolean) = put { it.copy(paused = on) }

    /** (Invitado) pone [song] de este teléfono en la cola de todos. */
    fun offer(song: Song) {
        if (guest == null || screen.offering || screen.phase != TogetherPhase.INSIDE) return
        if (song.size > TogetherFiles.MAX_BYTES) { put { it.copy(problem = TogetherProblem.SONG_TOO_BIG) }; return }
        put { it.copy(offering = true, problem = null) }
        scope.launch {
            val print = withContext(Dispatchers.IO) { files.adopt(song.uri) }
            if (ended) return@launch
            put { it.copy(offering = false) }
            if (print != null) { offered += print.key; sources[print.key] = files.file(print.key).toURI().toString() }
            val sent = print != null && TogetherNative.offer(group, json(print, song.title, song.artist, song.durationMs, 0).toString())
            if (!sent) put { it.copy(problem = TogetherProblem.SONG_REFUSED) }
            beat()
        }
    }

    /** Se acabó en este teléfono: se corta todo y se borran las copias. */
    fun finish(problem: TogetherProblem? = null) {
        if (ended) return
        ended = true
        loop?.cancel(); printing?.cancel()
        air.stop()
        (receiving.values.map { it.second } + arrived.values).forEach { runCatching { it.close() } }
        host?.stop(); guest?.stop()
        TogetherNative.close(group)
        scope.launch(Dispatchers.IO) { files.clear() }
        change { TogetherScreen(problem = problem, adjustMs = it.adjustMs, side = it.side) }
    }

    // ── El motor del grupo ──

    private fun put(f: (TogetherScreen) -> TogetherScreen) { if (!ended) change { f(it).also { s -> screen = s } } }
    private fun now() = System.nanoTime() / 1000

    fun beat() {
        if (ended) return
        host?.let(::tellQueue)
        host?.now(::tellNow)
        flush()
        TogetherNative.todo(group)?.let { todo -> JSONArray(todo).items(::act); flush() }
        val g = TogetherGroup.parse(TogetherNative.state(group, now())) ?: return
        if (g.lost) { finish(TogetherProblem.HOST_LEFT); return }
        put { it.copy(phase = if (!g.host && g.me >= 0) TogetherPhase.INSIDE else it.phase, group = g) }
        if (g.me >= 0) guest?.beat()
        if (guest != null) forget(g)
    }

    private fun flush() {
        val out = TogetherNative.beat(group, now()) ?: return
        for (i in 0 until out.size - 1 step 2) air.send(out[i] as String, out[i + 1] as ByteArray)
    }

    private fun act(o: JSONObject) {
        val key = o.optString("key")
        when (o.getString("do")) {
            "send" -> send(o.getString("to"), key)
            "receive" -> {
                val id = o.getString("from") to o.getLong("transfer")
                announced[id] = Copy(key, o.getLong("size"))
                match(id)
            }
            "cancel" -> receiving.remove(key)?.let { (transfer, input) -> air.cancel(transfer); scope.launch(Dispatchers.IO) { runCatching { input.close() } } }
            "add" -> add(o.getJSONObject("song"))
            "refused" -> { offered -= key; sources -= key; put { it.copy(problem = TogetherProblem.SONG_REFUSED) } }
        }
    }

    // ── Anfitrión: contar lo que suena ──

    private fun tellQueue(player: HostPlayer) {
        val shared = ArrayList<JSONObject>()
        for ((i, media) in player.upcoming(QUEUE).withIndex()) {
            // Hasta la primera que no se pueda compartir: lo de después ya se dirá cuando toque.
            if (HostPlayer.isVideo(media)) break
            val known = prints[media.uri]
            if (known == null) {
                print(media.uri)
                // Aún no se sabe cuál es la que suena: vale lo ya dicho, para que nadie borre sus copias.
                if (i == 0) return
                break
            }
            val print = known.print ?: break
            sources[print.key] = media.uri
            shared += json(print, media.title, media.artist, durations[media.uri] ?: 0, if (HostPlayer.isGuests(media)) addedBy[print.key] ?: 0 else 0)
        }
        TogetherNative.queue(group, JSONArray(shared).toString())
    }

    private fun print(uri: String) {
        if (printing?.isActive == true) return
        printing = scope.launch { prints[uri] = Known(withContext(Dispatchers.IO) { files.print(uri) }) }
    }

    private fun tellNow(heard: HostNow) {
        if (ended) return
        heard.media?.let { if (heard.durationMs > 0) durations[it.uri] = heard.durationMs }
        val key = heard.media?.let { prints[it.uri]?.print?.key }
        when {
            // Un video, o una que no se puede compartir: los demás callan.
            heard.media != null && (key == null || HostPlayer.isVideo(heard.media)) -> TogetherNative.playing(group, SILENCE, false, 0, 0, now())
            key == null -> Unit
            !heard.playing -> TogetherNative.playing(group, key, false, heard.positionUs, 0, now())
            heard.atUs != null -> TogetherNative.playing(group, key, true, heard.positionUs, heard.atUs, now())
        }
    }

    private fun add(song: JSONObject) {
        val key = song.getString("key")
        val uri = files.file(key).toURI().toString()
        prints[uri] = Known(TogetherFiles.Print(key, song.getLong("size")))
        durations[uri] = song.getLong("durationMs")
        addedBy[key] = song.getInt("by")
        host?.add(StoneMedia(HostPlayer.idOf(key), uri, song.getString("title"), song.getString("artist"), ""))
    }

    // ── Copias ──

    private fun send(to: String, key: String) {
        val uri = sources[key]
        scope.launch {
            val input = withContext(Dispatchers.IO) { uri?.let(files::openInput) }
            val size = if (uri == null) 0L else prints[uri]?.print?.size ?: files.file(key).length()
            if (ended) { input?.close(); return@launch }
            if (input == null || size <= 0) { TogetherNative.sending(group, to, key, 0, 0); flush(); return@launch }
            air.stream(to, input) { transfer -> TogetherNative.sending(group, to, key, transfer, size); flush() }
        }
    }

    private fun match(id: Pair<String, Long>) {
        val copy = announced[id] ?: return
        val input = arrived.remove(id) ?: return
        announced -= id
        receiving[copy.key] = id.second to input
        scope.launch {
            var told = 0L
            val done = withContext(Dispatchers.IO) {
                files.receive(copy.key, copy.size, input) {
                    val t = now()
                    if (t - told > 1_000_000) { told = t; TogetherNative.file(group, copy.key, TogetherNative.MOVING, t) }
                }
            }
            // Si se cortó o se pidió otra vez, este final ya no cuenta.
            if (ended || receiving[copy.key]?.first != id.second) return@launch
            receiving -= copy.key
            TogetherNative.file(group, copy.key, if (done) TogetherNative.READY else TogetherNative.FAILED, now())
            beat()
        }
    }

    /** (Invitado) las que ya sonaron no se quedan en el teléfono. */
    private var kept = emptySet<String>()
    private fun forget(g: TogetherGroup) {
        val now = g.songs.mapTo(HashSet()) { it.key }
        val old = kept - now - offered
        // Las que puso esta persona, cuando ya salieron de la cola.
        val mine = offered.filter { it in kept && it !in now }
        offered -= mine.toSet()
        kept = now
        for (key in old + mine) {
            sources -= key
            TogetherNative.file(group, key, TogetherNative.GONE, now())
            scope.launch(Dispatchers.IO) { files.file(key).delete() }
        }
    }

    private fun json(print: TogetherFiles.Print, title: String, artist: String, durationMs: Long, by: Int) = JSONObject()
        .put("key", print.key).put("size", print.size).put("title", title.ifBlank { "—" }).put("artist", artist)
        .put("durationMs", durationMs.coerceIn(0, Int.MAX_VALUE.toLong())).put("by", by)

    // ── Lo que llega de fuera ──

    override fun found(who: TogetherFound) = put { s ->
        if (s.phase != TogetherPhase.SEARCHING) s else s.copy(found = s.found.filterNot { it.id == who.id } + who)
    }
    override fun gone(id: String) = put { s -> s.copy(found = s.found.filterNot { it.id == id }) }

    override fun asks(request: TogetherRequest) {
        if (ended) return
        if (host == null) {
            // Quien entra enseña el código; quien decide si coincide es el anfitrión.
            if (screen.phase != TogetherPhase.JOINING) { air.reject(request.id); return }
            put { it.copy(requests = listOf(request)) }
            air.accept(request.id)
        } else if (screen.requests.size >= PHONES) air.reject(request.id)
        else put { s -> s.copy(requests = s.requests.filterNot { it.id == request.id } + request) }
    }

    override fun connected(id: String) {
        if (ended) return
        if (host != null && id !in inside) return
        TogetherNative.connection(group, id, true)
        if (guest != null) { put { it.copy(requests = emptyList()) }; guest.start(group, files.dir, screen.adjustMs, screen.side) }
        beat()
    }

    override fun closed(id: String) {
        if (ended) return
        inside -= id
        put { s -> s.copy(requests = s.requests.filterNot { it.id == id }) }
        TogetherNative.connection(group, id, false)
        arrived.keys.filter { it.first == id }.forEach { k -> arrived.remove(k)?.let { runCatching { it.close() } } }
        announced.keys.removeAll { it.first == id }
        if (guest != null && screen.phase == TogetherPhase.JOINING) finish(TogetherProblem.NOT_ADMITTED) else beat()
    }

    override fun bytes(id: String, data: ByteArray) {
        if (ended) return
        TogetherNative.arrived(group, id, data, now())
        flush()
    }

    override fun stream(id: String, transfer: Long, input: InputStream) {
        if (ended || arrived.size >= PHONES) { runCatching { input.close() }; air.cancel(transfer); return }
        arrived[id to transfer] = input
        beat()
        match(id to transfer)
    }

    /** Si ya hay gente dentro, que no se pueda anunciar más no corta nada. */
    override fun failed() { if (screen.group.phones.size < 2) finish(TogetherProblem.NO_RADIO) }

    companion object {
        const val BEAT_MS = 50L
        private const val QUEUE = 12
        private const val PHONES = 8
        private val SILENCE = "0".repeat(32)
    }
}
