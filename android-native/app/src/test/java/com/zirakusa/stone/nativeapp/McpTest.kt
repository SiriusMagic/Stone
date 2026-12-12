package com.zirakusa.stone.nativeapp

import android.os.Bundle
import android.os.Looper
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.automation.actions.ActionRisk
import com.zirakusa.stone.nativeapp.automation.actions.AutomationHost
import com.zirakusa.stone.nativeapp.automation.actions.StoneAutomation
import com.zirakusa.stone.nativeapp.automation.auth.AccessMode
import com.zirakusa.stone.nativeapp.automation.auth.AuthContext
import com.zirakusa.stone.nativeapp.automation.ipc.HubIpc
import com.zirakusa.stone.nativeapp.automation.ipc.StoneMcp
import com.zirakusa.stone.nativeapp.data.library.user.StonePlaylist
import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.ui.theme.StoneInk
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CompletableFuture

/**
 * Stone's tools through Arka's IPC channel (FAMILIA.md §3): the list, a correct call, bad arguments and «not found», the
 * channel's locks, and the tools agents use most.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpTest {
    private val songs = listOf(
        Song("content://fixture/1.mp3", "After Dark", "Mr.Kitty", "Time", "Music", 258_000, 1, 1),
        Song("content://fixture/2.mp3", "Skyfall", "Adele", "Skyfall", "Music", 286_000, 1, 1))
    private var toggles = 0
    private var playlistsCreated = listOf<String>()
    private var sleepMinutes = 0
    private var launcherIcon = "penguin"
    private var liked = setOf<String>()
    private var played: String? = null
    private var volume = -1

    @Before fun start() {
        HubIpc.load(RuntimeEnvironment.getApplication()); HubIpc.enable(false)
        StoneAutomation.host = object : AutomationHost {
            override val playback = PlaybackState(ready = true, title = "After Dark", artist = "Mr.Kitty", playing = false,
                currentId = songs[0].id)
            override val songs get() = this@McpTest.songs
            override val playlists = emptyList<StonePlaylist>()
            override val theme = "dark"
            override val language = "es"
            override fun progress() = 1000L to 258_000L
            override fun toggle() { toggles++ }
            override fun next() = Unit
            override fun previous() = Unit
            override fun seek(positionMs: Long) = Unit
            override fun setSpeed(speed: Float) = Unit
            override fun setVolume(percent: Int) { volume = percent }
            override fun play(song: Song, queue: List<Song>) { played = song.title }
            override fun playNext(songs: List<Song>) = Unit
            override fun setAudioMode(mode: AudioMode) = Unit
            override fun createPlaylist(name: String) { playlistsCreated = playlistsCreated + name }
            override fun addToPlaylist(playlistId: String, song: Song) = Unit
            override fun setTheme(key: String) = Unit
            override fun setLanguage(code: String) = Unit
            override fun refreshLibrary() = Unit
            override fun setSleepTimer(minutes: Int, finishTrack: Boolean, fadeOut: Boolean) { sleepMinutes = minutes }
            override fun extendSleepTimer(minutes: Int) { sleepMinutes += minutes }
            override fun setLauncherIcon(key: String) { launcherIcon = key }
            override fun setFavorite(songId: String, favorite: Boolean) { liked = if (favorite) liked + songId else liked - songId }
        }
    }

    @After fun stop() { StoneAutomation.host = null; HubIpc.enable(false) }

    /** Tools run on the main looper, which Robolectric only advances when asked: call from another thread and pump it. */
    private fun <T> pumped(block: () -> T): T {
        val call = CompletableFuture.supplyAsync(block)
        while (!call.isDone) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(2) }
        return call.get()
    }

    private fun rpc(method: String, params: JSONObject = JSONObject(), caller: AuthContext = StoneMcp.ARKA): JSONObject = pumped {
        JSONObject(StoneMcp.answer(JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString(), caller)!!)
    }

    private fun tool(name: String, args: JSONObject = JSONObject(), caller: AuthContext = StoneMcp.ARKA) =
        rpc("tools/call", JSONObject().put("name", name).put("arguments", args), caller).getJSONObject("result")

    private fun code(result: JSONObject) = result.getJSONObject("structuredContent").getJSONObject("error").getString("code")

    @Test fun onlyArkaWithTheSwitchOnReachesTheTools() {
        val list = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
        val run: (String) -> String? = { StoneMcp.answer(it) }
        fun ask(method: String, arka: Boolean = true) = HubIpc.answer(method, Bundle().apply { putString("request", list) }, arka, "com.zirakusa.gatewayhub", run)
        assertEquals("NOT_SAME_DEVELOPER", ask("tool", arka = false).getString("error"))
        assertEquals("IPC_OFF", ask("tool").getString("error"))
        assertTrue(ask("connect").getBoolean("remote"))
        val answer = ask("tool")
        assertNull(answer.getString("error"))
        assertTrue(JSONObject(answer.getString("response")!!).getJSONObject("result").getJSONArray("tools").length() > 40)
        assertEquals("IPC_ONLY", ask("link").getString("error"))   // no public link any more
    }

    @Test fun initializeAndListTools() {
        val init = rpc("initialize", JSONObject().put("protocolVersion", "2025-06-18")).getJSONObject("result")
        assertEquals("2025-06-18", init.getString("protocolVersion"))
        assertEquals("stone", init.getJSONObject("serverInfo").getString("name"))
        val tools = rpc("tools/list").getJSONObject("result").getJSONArray("tools")
        val names = (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }
        assertTrue(names.containsAll(listOf("player_play", "library_search", "metadata_update", "appearance_set_theme", "playlist_delete")))
        assertFalse("the metrics of the old server are gone", "stone_metrics" in names)
        assertEquals("object", tools.getJSONObject(0).getJSONObject("inputSchema").getString("type"))
        assertNull("notifications get no answer", StoneMcp.answer("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""))
        assertEquals(-32700, JSONObject(StoneMcp.answer("{nope")!!).getJSONObject("error").getInt("code"))
        assertEquals(-32601, rpc("nope").getJSONObject("error").getInt("code"))
    }

    @Test fun callsToolsAndReportsToolErrorsToTheModel() {
        val search = tool("library_search", JSONObject().put("query", "adele"))
        assertFalse(search.getBoolean("isError"))
        val found = search.getJSONObject("structuredContent")
        assertEquals(1, found.getInt("total"))
        assertEquals("Skyfall", found.getJSONArray("results").getJSONObject(0).getString("title"))
        tool("player_play")
        assertEquals(1, toggles)
        tool("playlist_create", JSONObject().put("name", "Rock"))
        assertEquals(listOf("Rock"), playlistsCreated)
    }

    /** Lucía's «pon Skyfall» (Arka › StoneOrder): one call finds, sets the volume and plays. */
    @Test fun playByTitleForLucia() {
        assertTrue("player_play_by_title" in rpc("tools/list").getJSONObject("result").getJSONArray("tools").let { t ->
            (0 until t.length()).map { t.getJSONObject(it).getString("name") } })
        val ok = tool("player_play_by_title", JSONObject().put("titulo", "skyfall").put("volumen", 40).put("segundoPlano", true))
        assertFalse(ok.getBoolean("isError"))
        val answer = ok.getJSONObject("structuredContent")
        assertEquals("playing", answer.getString("status")); assertEquals("Skyfall", answer.getJSONObject("track").getString("title"))
        assertEquals("OK", answer.getJSONObject("steps").getJSONObject("play").getString("code"))
        assertEquals(40, answer.getJSONObject("steps").getJSONObject("volume").getInt("actual"))
        assertEquals("Skyfall", played); assertEquals(40, volume)
        // Too loud for the audio mode: plays anyway and says so.
        val loud = tool("player_play_by_title", JSONObject().put("titulo", "After Dark").put("volumen", 900)).getJSONObject("structuredContent")
        assertEquals("partial", loud.getString("status")); assertEquals("VOLUME_REJECTED", loud.getJSONObject("steps").getJSONObject("volume").getString("code"))
        // Not found: nothing plays.
        played = null
        val none = tool("player_play_by_title", JSONObject().put("titulo", "Metallica")).getJSONObject("structuredContent")
        assertEquals("failed", none.getString("status")); assertEquals("TRACK_NOT_FOUND", none.getJSONObject("steps").getJSONObject("search").getString("code"))
        assertNull(played)
        // Bad arguments.
        assertEquals("INVALID_PARAM", code(tool("player_play_by_title")))
        assertTrue(tool("player_play_by_title", JSONObject().put("titulo", "  ")).getBoolean("isError"))
    }

    /** El motor Rust: lista, una llamada correcta, argumentos malos y «no encontrado» (sin carpeta de destino). */
    @Test fun motorTools() {
        val names = rpc("tools/list").getJSONObject("result").getJSONArray("tools")
            .let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("name") } }
        assertTrue(names.containsAll(listOf("library_motor_status", "library_motor_convert", "library_motor_pause", "library_motor_load")))
        val status = tool("library_motor_status")
        assertFalse(status.getBoolean("isError"))
        val body = status.getJSONObject("structuredContent")
        assertEquals("idle", body.getString("phase")); assertEquals("cinema", body.getString("quality"))
        assertTrue(body.isNull("folder"))
        assertEquals("INVALID_PARAM", code(tool("library_motor_status", JSONObject().put("bogus", 1))))
        assertEquals("NOT_FOUND", code(tool("library_motor_convert")))
        assertEquals("NOT_FOUND", code(tool("library_motor_load")))
        assertEquals("INVALID_PARAM", code(tool("library_motor_load", JSONObject().put("bogus", 1))))
        assertEquals("Nothing was converting", tool("library_motor_pause").getJSONObject("structuredContent").getString("message"))
    }

    @Test fun badArgumentsAreToolErrorsWithACode() {
        assertTrue(tool("player_set_speed", JSONObject().put("speed", 9)).getBoolean("isError"))
        assertEquals("INVALID_PARAM", code(tool("player_seek")))
        assertEquals("INVALID_PARAM", code(tool("player_seek", JSONObject().put("bogus", 1))))
        assertTrue(tool("equalizer_set_band", JSONObject().put("band", 12).put("value", 3)).getBoolean("isError"))
        assertFalse(tool("equalizer_set_bands", JSONObject().put("values", "5,4,2,0,0,0,1,2,3,4")).getBoolean("isError"))
    }

    @Test fun unknownToolsAndMissingThingsAreNotFound() {
        assertEquals(-32602, rpc("tools/call", JSONObject().put("name", "player_fly")).getJSONObject("error").getInt("code"))
        assertEquals("NOT_FOUND", code(tool("stone_job_status", JSONObject().put("jobId", "nope"))))
        // A critical change asks on the phone; with nobody there to answer it is refused, and nothing changes.
        assertTrue(tool("playlist_delete", JSONObject().put("playlistId", "nope")).getBoolean("isError"))
    }

    @Test fun helpFindsToolsByIntention() {
        val help = tool("stone_help", JSONObject().put("query", "brightness")).getJSONObject("structuredContent")
        val names = help.getJSONArray("tools").let { found -> (0 until found.length()).map { found.getJSONObject(it).getString("name") } }
        assertTrue("video_set_brightness" in names)
    }

    @Test fun aReadOnlyCallerNeverWrites() {
        val reader = AuthContext("r", "Lector", AccessMode.READ, emptySet())
        val names = rpc("tools/list", caller = reader).getJSONObject("result").getJSONArray("tools")
            .let { tools -> (0 until tools.length()).map { tools.getJSONObject(it).getString("name") } }
        assertFalse("player_play" in names)
        assertTrue(names.containsAll(listOf("library_search", "metadata_get", "player_state")))
        assertEquals("READ_ONLY_TOKEN", code(tool("player_play", caller = reader)))
        assertEquals(0, toggles)
    }

    @Test fun accessModesOnlyAskForCriticalActions() {
        assertFalse(AccessMode.WRITE.needsApproval(ActionRisk.PERSISTENT))
        assertTrue(AccessMode.WRITE.needsApproval(ActionRisk.CRITICAL))
        assertFalse(AccessMode.FULL.needsApproval(ActionRisk.CRITICAL))
        assertFalse(AccessMode.READ.permits(ActionRisk.REVERSIBLE))
        assertTrue(AccessMode.READ.permits(ActionRisk.READ))
    }

    @Test fun likesAnySong() {
        assertFalse(tool("library_set_favorite", JSONObject().put("songIds", songs[1].id).put("favorite", true)).getBoolean("isError"))
        assertEquals(setOf(songs[1].id), liked)
    }

    @Test fun customisationAndSleepTimerTools() {
        tool("player_sleep_timer", JSONObject().put("minutes", 20))
        tool("player_sleep_timer_extend", JSONObject().put("minutes", 5))
        assertEquals(25, sleepMinutes)
        val look = tool("appearance_set_look", JSONObject().put("accentHex", "#3FA7FF").put("textColor", "soft").put("fontScale", 1.2)
            .put("appTitle", "Mi música").put("launcherIcon", "panda"))
        assertFalse(look.getBoolean("isError"))
        assertEquals("custom", StoneLook.accent.key)
        assertEquals("#3FA7FF", StoneLook.hex(StoneLook.customAccent))
        assertEquals(StoneInk.SOFT, StoneLook.textInk)
        assertEquals(1.2f, StoneLook.fontScale)
        assertEquals("Mi música", StoneLook.appTitle)
        assertEquals("panda", launcherIcon)
        assertEquals("#3FA7FF", tool("appearance_get").getJSONObject("structuredContent").getString("accentHex"))
        assertTrue(tool("appearance_set_look", JSONObject().put("accentHex", "azul")).getBoolean("isError"))
        tool("appearance_reset_look")
        assertEquals("gold", StoneLook.accent.key)
    }
}
