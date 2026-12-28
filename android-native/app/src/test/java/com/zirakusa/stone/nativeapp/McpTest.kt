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
 * Stone's tools through Arka's IPC channel: the list, a correct call, bad arguments and «not found», the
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
    private var hidden = listOf<Song>()
    private var played: String? = null
    private var volume = -1
    private var extraSongs = listOf<Song>()
    private var scan = 0 to 0
    private var created: Pair<String, List<String>>? = null
    private var reordered: List<String>? = null
    private var backupDialog: Boolean? = null
    private var liteImport: Boolean? = null
    private var queue = listOf<com.zirakusa.stone.nativeapp.playback.control.QueueEntry>()
    private var myPlaylists = listOf(StonePlaylist("custom-1", "Mix", listOf("content://fixture/1.mp3", "content://fixture/2.mp3").map { "local:$it" }))

    @Before fun start() {
        HubIpc.load(RuntimeEnvironment.getApplication()); HubIpc.enable(false)
        StoneAutomation.host = object : AutomationHost {
            override val playback get() = PlaybackState(ready = true, title = "After Dark", artist = "Mr.Kitty", playing = false,
                currentId = songs[0].id, queue = queue)
            override val songs get() = this@McpTest.songs + extraSongs
            override val playlists get() = myPlaylists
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
            override val hiddenSongs get() = hidden
            override fun hide(song: Song) { hidden = hidden + song }
            override fun showHidden(song: Song) { hidden = hidden - song }
            override val scanFilter get() = scan
            override fun setScanFilter(seconds: Int, kb: Int) { scan = seconds to kb }
            override fun createPlaylistWith(name: String, songIds: List<String>): String { created = name to songIds; return "custom-9" }
            override fun reorderPlaylist(playlistId: String, songIds: List<String>) { reordered = songIds }
            override fun openBackupDialog(restore: Boolean): Boolean { backupDialog = restore; return true }
            override fun openLiteImport(): Boolean { val open = liteImport != null; liteImport = true; return open }
            override val convertedOriginals get() = 3
            override fun backupSummary() = JSONObject().put("playlists", 1)
        }
    }

    @After fun stop() {
        StoneAutomation.host = null; HubIpc.enable(false)
        com.zirakusa.stone.nativeapp.automation.actions.MetadataEdits.tagFiles = defaultTagFiles
    }
    private val defaultTagFiles = com.zirakusa.stone.nativeapp.automation.actions.MetadataEdits.tagFiles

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

    @Test fun libraryFormatsCountsEveryFormatAndSaysWhoDecodesIt() {
        extraSongs = listOf(Song("content://fixture/3.mmpt2", "Propia", "", "", "", 1, 1, 1),
            Song("content://media/external/audio/media/9", "Índice", "", "", "", 1, 1, 1, fileName = "a.FLAC"))
        val answer = tool("library_formats").getJSONObject("structuredContent")
        val formats = answer.getJSONArray("formats")
        val seen = (0 until formats.length()).map { formats.getJSONObject(it) }.associate { it.getString("format") to (it.getInt("count") to it.getString("decodedBy")) }
        assertEquals(mapOf("mp3" to (2 to "android"), "mmpt2" to (1 to "stone"), "flac" to (1 to "android")), seen)
        assertEquals(3, answer.getInt("convertedOriginalsNotListed"))
    }

    /** Only opens the phone's file dialog; critical, so in Arka's mode the phone asks first. */
    @Test fun bringingFromStoneLiteNeedsThePerson() {
        val action = StoneAutomation.find("backup_import_lite")!!
        assertEquals(ActionRisk.CRITICAL, action.risk)
        assertTrue(AccessMode.WRITE.needsApproval(action.risk))
        val full = AuthContext("f", "Total", AccessMode.FULL, emptySet())
        assertEquals("STONE_CLOSED", code(tool("backup_import_lite", caller = full)))
        assertFalse(tool("backup_import_lite", caller = full).getBoolean("isError"))
        assertEquals(true, liteImport)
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

    @Test fun listeningTogetherSaysWhereItIsAndNeverLetsAnyoneIn() {
        val state = tool("together_status").getJSONObject("structuredContent")
        assertEquals("out", state.getString("phase")); assertEquals(0, state.getJSONArray("phones").length())
        assertEquals("NOT_TOGETHER", code(tool("together_everyone_adds", JSONObject().put("enabled", true))))
        assertEquals("INVALID_PARAM", code(tool("together_start", JSONObject().put("mode", "radio"))))
        assertFalse(tool("together_leave").getBoolean("isError"))
        // Dejar entrar a alguien lo decide quien compara el código en la pantalla: no hay herramienta.
        val names = StoneAutomation.actions.map { it.name }.filter { it.startsWith("together.") }.toSet()
        assertEquals(setOf("together.status", "together.start", "together.leave", "together.everyone_adds", "together.sound"), names)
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

    @Test fun languageAndShuffleAreInTheToolSchemas() {
        val tools = rpc("tools/list").getJSONObject("result").getJSONArray("tools")
        fun props(name: String) = (0 until tools.length()).map { tools.getJSONObject(it) }.first { it.getString("name") == name }
            .getJSONObject("inputSchema").getJSONObject("properties")
        assertTrue(props("metadata_update").has("language"))
        assertTrue(props("playlist_play").has("shuffle"))
        assertTrue(props("library_sort").getJSONObject("by").toString().contains("language"))
    }

    @Test fun unknownPlaylistAndBadLanguageAreToolErrors() {
        assertTrue(tool("playlist_play", JSONObject().put("playlistId", "nope").put("shuffle", true)).getBoolean("isError"))
        assertTrue(tool("metadata_update", JSONObject().put("songId", "local:missing").put("language", "spa")).getBoolean("isError"))
    }

    @Test fun likesAnySong() {
        assertFalse(tool("library_set_favorite", JSONObject().put("songIds", songs[1].id).put("favorite", true)).getBoolean("isError"))
        assertEquals(setOf(songs[1].id), liked)
    }

    @Test fun hidesListsAndShowsFiles() {
        assertFalse(tool("library_hide", JSONObject().put("songIds", songs[1].id)).getBoolean("isError"))
        assertEquals(listOf(songs[1]), hidden)
        val list = tool("library_hidden_list").getJSONObject("structuredContent")
        assertEquals(1, list.getInt("count"))
        assertEquals(songs[1].id, list.getJSONArray("items").getJSONObject(0).getString("id"))
        assertTrue(tool("library_show_hidden", JSONObject().put("songIds", songs[0].id)).getBoolean("isError"))
        assertTrue(tool("library_hide", JSONObject().put("songIds", "local:missing")).getBoolean("isError"))
        assertFalse(tool("library_show_hidden", JSONObject().put("songIds", songs[1].id)).getBoolean("isError"))
        assertEquals(emptyList<Song>(), hidden)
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

    /** 1.9.0: short/small filter, manual order, queue as playlist, «mezclar todo» and the local copy. */
    @Test fun scanFilterPlaylistOrderQueueShuffleAndBackup() {
        assertFalse(tool("library_set_scan_filter", JSONObject().put("minSeconds", 30)).getBoolean("isError"))
        assertEquals(30 to 0, scan)
        tool("library_set_scan_filter", JSONObject().put("minKb", 100))
        assertEquals("omitted values stay", 30 to 100, scan)
        assertEquals("INVALID_PARAM", code(tool("library_set_scan_filter", JSONObject().put("minSeconds", 9999))))

        val ids = songs.map { it.id }
        assertFalse(tool("playlist_reorder", JSONObject().put("playlistId", "custom-1").put("songIds", ids[1])).getBoolean("isError"))
        assertEquals(listOf(ids[1]), reordered)
        assertEquals("NOT_FOUND", code(tool("playlist_reorder", JSONObject().put("playlistId", "custom-1").put("songIds", "local:other"))))
        assertEquals("NOT_FOUND", code(tool("playlist_reorder", JSONObject().put("playlistId", "nope").put("songIds", ids[0]))))

        assertEquals("EMPTY_QUEUE", code(tool("playlist_from_queue", JSONObject().put("name", "Cola"))))
        queue = ids.map { com.zirakusa.stone.nativeapp.playback.control.QueueEntry(it, "t", "a") }
        val saved = tool("playlist_from_queue", JSONObject().put("name", "Cola")).getJSONObject("structuredContent")
        assertEquals("custom-9", saved.getString("playlistId"))
        assertEquals("Cola" to ids, created)

        played = null
        assertFalse(tool("player_shuffle_all").getBoolean("isError"))
        assertTrue(played in songs.map { it.title })

        assertEquals(1, tool("backup_summary").getJSONObject("structuredContent").getInt("playlists"))
        assertFalse(tool("backup_export").getBoolean("isError"))
        assertEquals(false, backupDialog)
        // Restoring is critical: in Arka's mode the phone asks first (then Stone asks again before replacing anything).
        assertEquals(ActionRisk.CRITICAL, StoneAutomation.find("backup_restore")!!.risk)
        assertTrue(AccessMode.WRITE.needsApproval(StoneAutomation.find("backup_restore")!!.risk))
        val full = AuthContext("f", "Total", AccessMode.FULL, emptySet())
        assertFalse(tool("backup_restore", caller = full).getBoolean("isError"))
        assertEquals(true, backupDialog)
    }

    /** A restored copy can name songs this phone does not have: playlist_list counts only the ones here. */
    @Test fun playlistListCountsOnlySongsOnThisPhone() {
        myPlaylists = listOf(StonePlaylist("custom-1", "Mix", listOf(songs[0].id, "local:content://elsewhere/9", songs[1].id)))
        val list = tool("playlist_list").getJSONObject("structuredContent").getJSONArray("playlists")
        assertEquals(2, list.getJSONObject(0).getInt("songs"))
    }

    /** A `.mmpt2` whose safe save fails as asked; it stands for the person's file. */
    private class FailingFiles(var fail: Throwable?) : com.zirakusa.stone.nativeapp.automation.actions.MetadataEdits.TagFiles {
        var writes = 0
        override fun supports(uri: String) = uri.endsWith(".mmpt2")
        override fun read(uri: String) = com.zirakusa.stone.nativeapp.data.library.tags.AudioTags("Old", "Artist", "Album", "Pop")
        override fun write(uri: String, tags: com.zirakusa.stone.nativeapp.data.library.tags.AudioTags) { fail?.let { throw it }; writes++ }
        override fun lyrics(uri: String) = "old lyrics"
        override fun cover(uri: String): ByteArray? = null
    }

    /**
     * 1.9.1: a save that the safe path refused (no room for the safety copy, an earlier save pending) or undid (the
     * file was put back) is the tool's error, never a success, and the undo journal gets nothing.
     */
    @Test fun refusedOrRestoredSavesAreErrorsAndLeaveNoUndoEntry() {
        val context = RuntimeEnvironment.getApplication()
        // The metadata tools run where the player runs (they need its service, not the screen).
        val service = org.robolectric.Robolectric.buildService(com.zirakusa.stone.nativeapp.playback.StonePlaybackService::class.java).create()
        val file = Song("file:///sdcard/Music/safe-${System.nanoTime()}.mmpt2", "Safe", "Artist", "Album", "Pop", 200_000, 1, 1)
        extraSongs = listOf(file)
        val journal = com.zirakusa.stone.nativeapp.data.library.tags.EditJournal(context)
        val lyrics = com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsOverrides(context)
        val entries = journal.list().size
        val files = FailingFiles(com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace.NotEnoughSpace())
        com.zirakusa.stone.nativeapp.automation.actions.MetadataEdits.tagFiles = { files }

        val update = tool("metadata_update", JSONObject().put("songId", file.id).put("title", "New"))
        assertTrue(update.getBoolean("isError"))
        assertEquals("NOT_ENOUGH_SPACE", code(update))
        files.fail = com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace.Restored(java.io.IOException("disk"))
        val restored = tool("metadata_set_lyrics", JSONObject().put("songId", file.id).put("lyrics", "[00:01.00] hola"))
        assertTrue(restored.getBoolean("isError"))
        assertEquals("FILE_RESTORED", code(restored))
        assertNull("Stone keeps no lyrics the file did not get", lyrics.get(file.id))
        files.fail = com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace.Unfinished()
        assertEquals("SAVE_PENDING", code(tool("metadata_update", JSONObject().put("songId", file.id).put("album", "X"))))
        assertEquals("nothing to undo", entries, journal.list().size)

        // The same edit once the file can be written: one entry, after the write.
        files.fail = null
        assertFalse(tool("metadata_update", JSONObject().put("songId", file.id).put("title", "New")).getBoolean("isError"))
        assertEquals(1, files.writes)
        assertEquals(entries + 1, journal.list().size)
        // Its undo is refused the same way and the entry stays for a later try.
        files.fail = com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace.NotEnoughSpace()
        val undo = tool("metadata_undo")
        assertTrue("nothing reverted is an error", undo.getBoolean("isError"))
        assertEquals("NOT_ENOUGH_SPACE", code(undo))
        assertEquals(entries + 1, journal.list().size)

        // Any other failure to write a file that can hold lyrics is an error too, never «saved in Stone only».
        files.fail = java.io.IOException("motor could not rewrite")
        assertEquals("WRITE_FAILED", code(tool("metadata_set_lyrics", JSONObject().put("songId", file.id).put("lyrics", "la"))))
        assertNull(lyrics.get(file.id))
        // The save failed and the file could not be put back yet: it waits for recovery, and the tool says so.
        files.fail = com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace.NotRestored(java.io.IOException("gone"))
        assertEquals("FILE_PENDING_RECOVERY", code(tool("metadata_update", JSONObject().put("songId", file.id).put("title", "X"))))
        assertEquals(entries + 1, journal.list().size)
        service.destroy()
    }
}
