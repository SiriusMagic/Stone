package com.zirakusa.stone.nativeapp

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.motor.TogetherNative
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.together.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.time.Duration

/**
 * «Escuchar juntos» entero en el PC: anfitrión e invitados de verdad (motor Rust incluido) unidos por un aire de mentira. Las
 * reglas y la sincronía se prueban a fondo en `motor/tests/juntos.rs`; aquí, archivos, cola, códigos y despedidas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TogetherSessionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val sky = Sky()

    /** Todos los teléfonos del cuarto. [spoil] estropea lo que se copia. */
    private class Sky { val airs = LinkedHashMap<String, FakeAir>(); var spoil = false; var transfer = 0L }

    private class FakeAir(private val sky: Sky, val id: String, val events: AirEvents) : Air {
        var name = ""; var visible = false; var searching = false
        private val accepted = HashSet<String>()
        val linked = HashSet<String>()
        init { sky.airs[id] = this }
        override fun advertise(name: String) { this.name = name; visible = true; sky.airs.values.filter { it.searching }.forEach { it.events.found(TogetherFound(id, name)) } }
        override fun stopAdvertising() { visible = false }
        override fun search() { searching = true; sky.airs.values.filter { it.visible }.forEach { events.found(TogetherFound(it.id, it.name)) } }
        override fun join(name: String, id: String) {
            this.name = name
            sky.airs.getValue(id).events.asks(TogetherRequest(this.id, name, "4821")); events.asks(TogetherRequest(id, sky.airs.getValue(id).name, "4821"))
        }
        override fun accept(id: String) {
            accepted += id
            val other = sky.airs.getValue(id)
            if (this.id in other.accepted) { linked += id; other.linked += this.id; events.connected(id); other.events.connected(this.id) }
        }
        override fun reject(id: String) { sky.airs.getValue(id).events.closed(this.id); events.closed(id) }
        override fun send(id: String, data: ByteArray) { if (id in linked) sky.airs.getValue(id).events.bytes(this.id, data) }
        override fun stream(id: String, input: InputStream, announce: (Long) -> Unit) {
            val t = ++sky.transfer
            announce(t)
            val bytes = input.use { it.readBytes() }
            if (sky.spoil) bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
            sky.airs.getValue(id).events.stream(this.id, t, ByteArrayInputStream(bytes))
        }
        override fun cancel(transfer: Long) = Unit
        override fun stop() { linked.toList().forEach { o -> linked -= o; sky.airs.getValue(o).let { it.linked -= id; it.events.closed(id) } }; sky.airs -= id }
    }

    private class FakeHost(var queue: List<StoneMedia>) : HostPlayer {
        var playing = true; var stopped = false
        override fun start(adjustMs: Int, side: Int) = Unit
        override fun upcoming(max: Int) = queue.take(max)
        override fun now(done: (HostNow) -> Unit) =
            done(HostNow(queue.firstOrNull(), playing, 1_000_000, System.nanoTime() / 1000, 60_000))
        override fun add(media: StoneMedia) { queue = queue + media }
        override fun adjust(ms: Int) = Unit
        override fun side(side: Int) = Unit
        override fun stop() { stopped = true }
    }

    private class FakeGuest : GuestPlayer {
        var dir: File? = null; var stopped = false
        override fun start(group: Long, dir: File, adjustMs: Int, side: Int) { this.dir = dir }
        override fun beat() = Unit
        override fun adjust(ms: Int) = Unit
        override fun side(side: Int) = Unit
        override fun pause(on: Boolean) = Unit
        override fun stop() { stopped = true }
    }

    private inner class Phone(name: String, val host: FakeHost? = null) {
        val guest = if (host == null) FakeGuest() else null
        var screen = TogetherScreen()
        val files = TogetherFiles(context, "prueba-$name")
        val session = TogetherSession(name, scope, files, host, guest, { FakeAir(sky, name, it) }, screen) { f -> screen = f(screen) }
        init { session.begin() }
    }

    private fun media(name: String, size: Int = 300_000): StoneMedia {
        val file = File(context.filesDir, "$name.mp3").apply { writeBytes(ByteArray(size) { (it * 31 + name.hashCode()).toByte() }) }
        return StoneMedia("local:$name", file.toURI().toString(), name, "Artista", "")
    }

    private fun wait(what: String, done: () -> Boolean) {
        repeat(400) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); if (done()) return; Thread.sleep(5) }
        fail("No llegó: $what")
    }

    private fun enter(host: Phone, name: String): Phone {
        val guest = Phone(name)
        wait("encontrarlo") { guest.screen.found.isNotEmpty() }
        guest.session.join(guest.screen.found.first())
        assertEquals("4821", guest.screen.requests.single().code)
        assertEquals(name to "4821", host.screen.requests.single().let { it.name to it.code })
        assertEquals("sin permiso del anfitrión no está dentro", TogetherPhase.JOINING, guest.screen.phase)
        host.session.letIn(name)
        wait("entrar") { guest.screen.phase == TogetherPhase.INSIDE }
        return guest
    }

    @Before fun setUp() {
        assertTrue(TogetherNative.available)
        ShadowStatFs.registerStats(context.cacheDir, 262_144, 262_144, 262_144)
        TogetherFiles(context).sweep()
    }
    @After fun tearDown() { scope.cancel() }

    @Test fun theSongIsCopiedWholeAndDeletedOnLeaving() {
        val songs = listOf(media("Uno"), media("Dos"), media("Tres"))
        val host = Phone("Ana", FakeHost(songs))
        val guest = enter(host, "Luis")
        wait("la copia") { guest.screen.group.songs.size == 3 && guest.screen.group.songs.all { it.here } }
        assertTrue(guest.screen.group.playing)
        assertEquals(listOf("Uno", "Dos", "Tres"), guest.screen.group.songs.map { it.title })
        assertEquals(60_000, guest.screen.group.now!!.durationMs)
        val copy = File(guest.guest!!.dir!!, guest.screen.group.key)
        assertArrayEquals(File(context.filesDir, "Uno.mp3").readBytes(), copy.readBytes())
        assertEquals(listOf("Ana", "Luis"), host.screen.group.phones.map { it.name })
        // La que ya sonó se borra sola.
        host.host!!.queue = songs.drop(1)
        wait("borrar la vieja") { !copy.exists() }
        host.session.finish()
        wait("la despedida") { guest.screen.phase == TogetherPhase.OUT && !guest.files.dir.exists() }
        assertEquals(TogetherProblem.HOST_LEFT, guest.screen.problem)
        assertTrue(guest.guest!!.stopped && host.host.stopped)
        songs.forEach { assertTrue("los originales no se tocan", File(java.net.URI(it.uri)).length() == 300_000L) }
    }

    @Test fun aGuestAddsASongAndEveryoneSeesWho() {
        val host = Phone("Ana", FakeHost(listOf(media("Uno"))))
        val luis = enter(host, "Luis")
        val mia = enter(host, "Mia")
        val own = media("De Luis", 500_000)
        val song = Song(own.uri, "De Luis", "Grupo", "", "", 90_000, 500_000, 0)
        luis.session.offer(song)
        wait("que entre") { host.host!!.queue.size == 2 }
        val added = host.host!!.queue[1]
        assertTrue(HostPlayer.isGuests(added) && added.title == "De Luis")
        assertArrayEquals(File(java.net.URI(own.uri)).readBytes(), File(java.net.URI(added.uri)).readBytes())
        wait("que Mia la tenga") { mia.screen.group.next.singleOrNull()?.here == true }
        assertEquals("Luis", mia.screen.group.phone(mia.screen.group.next.single().by))
        assertTrue("quien la puso ya la tiene", luis.screen.group.next.single().here)
        host.session.allow(false)
        wait("que se cierre") { !luis.screen.group.open }
        luis.session.offer(song.copy(uri = media("Otra").uri))
        wait("el aviso") { luis.screen.problem == TogetherProblem.SONG_REFUSED }
        // Se va uno: los demás siguen.
        luis.session.finish()
        wait("que se note") { mia.screen.group.phones.map { it.name } == listOf("Ana", "Mia") }
        assertEquals(TogetherPhase.INSIDE, mia.screen.phase)
    }

    @Test fun aSpoiledCopyIsNeverAccepted() {
        sky.spoil = true
        val host = Phone("Ana", FakeHost(listOf(media("Uno"))))
        val guest = enter(host, "Luis")
        wait("los intentos") { sky.transfer == 3L }
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(5) }
        assertFalse(guest.screen.group.now!!.here)
        assertEquals("no queda basura", 0, guest.files.dir.listFiles()!!.size)
        assertEquals("y no se insiste sin fin", 3L, sky.transfer)
    }

    @Test fun withoutTheHostsYesNobodyEnters() {
        val host = Phone("Ana", FakeHost(listOf(media("Uno"))))
        val guest = Phone("Intruso")
        guest.session.join(guest.screen.found.first())
        host.session.refuse("Intruso")
        assertEquals(TogetherPhase.OUT, guest.screen.phase)
        assertEquals(TogetherProblem.NOT_ADMITTED, guest.screen.problem)
        assertEquals(1, host.screen.group.phones.size.coerceAtLeast(1))
        // Tampoco si la conexión aparece sin haber dicho que sí.
        sky.airs.getValue("Ana").events.connected("fantasma")
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertEquals(listOf("Ana"), host.screen.group.phones.map { it.name })
    }

    @Test fun aVideoIsNotSharedAndAnUnreadableSongDoesNotStopTheRest() {
        val video = StoneMedia("local:v", "content://media/external/video/media/7", "Video", "", "", isVideo = true)
        val host = Phone("Ana", FakeHost(listOf(media("Uno"), video, media("Dos"))))
        val guest = enter(host, "Luis")
        wait("la primera") { guest.screen.group.songs.map { it.title } == listOf("Uno") && guest.screen.group.playing }
        host.host!!.queue = listOf(video, media("Dos"))
        wait("callar") { !guest.screen.group.playing }
        host.host.queue = listOf(media("Dos"))
        wait("volver") { guest.screen.group.playing && guest.screen.group.now?.title == "Dos" }
    }

    @Test fun filesBiggerThanPromisedOrWithoutRoomAreRefused() {
        val files = TogetherFiles(context, "suelto")
        val data = ByteArray(200_000) { it.toByte() }
        val good = files.adopt(media("Base").uri)!!
        assertTrue(files.file(good.key).exists())
        assertFalse("más larga", files.receive("ab".repeat(16), 1000, ByteArrayInputStream(data)) {})
        assertFalse("otra huella", files.receive("ab".repeat(16), 200_000, ByteArrayInputStream(data)) {})
        assertEquals(1, files.dir.listFiles()!!.size)
        assertNull(files.print("file:///no/existe.mp3"))
        TogetherFiles(context, "nuevo").sweep()
        assertFalse(files.dir.exists())
    }

    @Test fun eachAndroidAsksOnlyForWhatItNeeds() {
        assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION"), togetherPermissions(30))
        assertTrue(togetherPermissions(31).any { it.endsWith("ACCESS_FINE_LOCATION") } && togetherPermissions(31).any { it.endsWith("BLUETOOTH_CONNECT") })
        assertTrue(togetherPermissions(35).none { "LOCATION" in it } && togetherPermissions(35).last().endsWith("NEARBY_WIFI_DEVICES"))
    }
}
