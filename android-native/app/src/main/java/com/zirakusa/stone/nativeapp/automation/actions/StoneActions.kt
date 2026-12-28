package com.zirakusa.stone.nativeapp.automation.actions

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.core.VoicePlay
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats
import org.json.JSONArray
import org.json.JSONObject

/** Catalogue of Stone actions, grouped by domain: player, library, playlist, metadata, appearance, settings. */
internal object StoneActions {
    private fun host() = StoneAutomation.requireHost()
    private fun ok(message: String) = JSONObject().put("ok", true).put("message", message)

    /** «mp3», «mmpt2»… or empty when the index does not know the file name yet. */
    private fun Song.formatName() = LibraryFormats.extensionOf(fileName.ifEmpty { LibraryFormats.nameOfUri(uri) })
    private fun Song.json() = JSONObject().put("id", id).put("title", title).put("artist", artist)
        .put("album", album).put("genre", genre).put("folder", folder).put("durationMs", durationMs).put("isVideo", isVideo)
        .put("format", formatName())

    private fun song(id: String): Song = host().songs.firstOrNull { it.id == id }
        ?: throw ActionException("No song with id '$id'. Use library_search to get valid ids.")

    private fun state(): JSONObject {
        val host = host(); val playback = host.playback; val (position, duration) = host.progress()
        return JSONObject().put("playing", playback.playing).put("title", playback.title).put("artist", playback.artist)
            .put("songId", playback.currentId).put("positionMs", position).put("durationMs", duration)
            .put("speed", playback.speed.toDouble()).put("volumePercent", playback.volumePercent)
            .put("maxVolumePercent", playback.audioMode.maxVolumePercent).put("audioMode", playback.audioMode.key)
            .put("queueSize", playback.queue.size).put("shuffle", playback.shuffle)
            .put("sleepMinutes", playback.sleepMinutes).put("sleepEndAtMs", playback.sleepEndAtMs)
    }

    private fun step(code: String) = JSONObject().put("code", code)

    /** [VoicePlay.byTitle] picks the song; this applies volume and equalizer and plays it, one step code each. */
    private fun playByTitle(args: JSONObject): JSONObject {
        val title = args.optString("titulo").trim()
        if (title.isEmpty() || title.length > 200) throw ActionException("titulo is required (1-200 characters)")
        val host = host()
        val steps = JSONObject()
        val answer = JSONObject().put("steps", steps)
        when (val pick = VoicePlay.byTitle(host.songs, title, args.optString("idPista").takeIf { it.isNotBlank() })) {
            VoicePlay.Pick.NotFound -> {
                steps.put("search", step("TRACK_NOT_FOUND"))
                return answer.put("status", "failed").put("matches", JSONArray())
            }
            is VoicePlay.Pick.Ambiguous -> {
                steps.put("search", step("AMBIGUOUS_TITLE"))
                return answer.put("status", "ambiguous").put("matches", JSONArray(pick.matches.map { it.json() }))
            }
            is VoicePlay.Pick.Found -> {
                steps.put("search", step("OK"))
                if (args.has("volumen")) {
                    val requested = args.optInt("volumen", -1)
                    val max = host.playback.audioMode.maxVolumePercent
                    steps.put("volume", if (requested in 0..max) { host.setVolume(requested); step("OK").put("requested", requested).put("actual", requested) }
                        else step("VOLUME_REJECTED").put("requested", requested).put("actual", host.playback.volumePercent))
                }
                if (args.has("ecualizador")) steps.put("equalizer", runCatching { host.setEqualizerEnabled(args.optBoolean("ecualizador")) }
                    .fold({ step("OK") }, { step("EQUALIZER_REJECTED") }))
                val target = pick.song
                val played = runCatching { host.play(target, host.songs.filter { it.isVideo == target.isVideo }) }.isSuccess
                steps.put("play", step(if (played) "OK" else "PLAYBACK_FAILED"))
                val partial = listOf("volume", "equalizer").any { steps.optJSONObject(it)?.optString("code").let { c -> c != null && c != "OK" } }
                return answer.put("status", if (!played) "failed" else if (partial) "partial" else "playing").put("track", target.json())
            }
        }
    }

    fun all(): List<StoneAction> = listOf(
        // ---- player ----
        StoneAction("player.state", "Current playback state: song, position, speed, volume and audio mode.", ActionRisk.READ) { state() },
        StoneAction("player.play", "Resume playback of the current song.", ActionRisk.REVERSIBLE) {
            if (!host().playback.playing) host().toggle(); ok("Playing")
        },
        StoneAction("player.pause", "Pause playback.", ActionRisk.REVERSIBLE) {
            if (host().playback.playing) host().toggle(); ok("Paused")
        },
        StoneAction("player.next", "Skip to the next song in the queue.", ActionRisk.REVERSIBLE) { host().next(); ok("Next song") },
        StoneAction("player.previous", "Go back to the previous song.", ActionRisk.REVERSIBLE) { host().previous(); ok("Previous song") },
        StoneAction("player.seek", "Jump to a position of the current song.", ActionRisk.REVERSIBLE,
            listOf(ActionParam("positionSeconds", "number", "Target position in seconds from the start.", true))) { args ->
            host().seek((args.getDouble("positionSeconds") * 1000).toLong()); ok("Moved")
        },
        StoneAction("player.set_speed", "Set playback speed (0.5 to 2.0).", ActionRisk.REVERSIBLE,
            listOf(ActionParam("speed", "number", "Speed multiplier between 0.5 and 2.0.", true))) { args ->
            val speed = args.getDouble("speed").toFloat()
            if (speed !in 0.5f..2f) throw ActionException("speed must be between 0.5 and 2.0")
            host().setSpeed(speed); ok("Speed ${speed}x")
        },
        StoneAction("player.set_volume", "Set the volume in percent. 0-100 is Android's volume; above 100 only up to the audio mode's maximum.",
            ActionRisk.REVERSIBLE, listOf(ActionParam("percent", "integer", "Volume percent.", true))) { args ->
            val max = host().playback.audioMode.maxVolumePercent
            val percent = args.getInt("percent")
            if (percent !in 0..max) throw ActionException("percent must be between 0 and $max in the current audio mode")
            host().setVolume(percent); ok("Volume $percent%")
        },
        StoneAction("player.play_song", "Play a song or video by id. The rest of the library becomes the queue.", ActionRisk.REVERSIBLE,
            listOf(ActionParam("songId", "string", "Id returned by library_search.", true))) { args ->
            val target = song(args.getString("songId"))
            host().play(target, host().songs.filter { it.isVideo == target.isVideo }); ok("Playing ${target.title}")
        },
        StoneAction("player.play_by_title", "Play a song by its title in one step (Lucía's «pon New Americana»): finds it " +
            "(accents and case ignored, songs before videos), plays it and optionally sets volume and equalizer. Several " +
            "songs with that title: status 'ambiguous' with 'matches'; call again with idPista. Answer: status " +
            "(playing, partial, ambiguous, failed), track and steps {search, play, volume, equalizer} each with a code.",
            ActionRisk.REVERSIBLE, listOf(
                ActionParam("titulo", "string", "Title as the person said it.", true),
                ActionParam("idPista", "string", "Id from 'matches' when the person chose one."),
                ActionParam("volumen", "integer", "Volume percent to set before playing (optional)."),
                ActionParam("ecualizador", "boolean", "Turn the equalizer on or off (optional)."),
                ActionParam("segundoPlano", "boolean", "Keep Stone in the background (Stone never comes to the front for this)."))) { args ->
            playByTitle(args)
        },
        StoneAction("player.queue_next", "Insert a song right after the current one.", ActionRisk.REVERSIBLE,
            listOf(ActionParam("songId", "string", "Id returned by library_search.", true))) { args ->
            val target = song(args.getString("songId")); host().playNext(listOf(target)); ok("${target.title} plays next")
        },
        StoneAction("player.sleep_timer", "Set the sleep timer: pause after N minutes (0 turns it off).", ActionRisk.REVERSIBLE, listOf(
            ActionParam("minutes", "integer", "Minutes until pause; 0 cancels.", true),
            ActionParam("finishTrack", "boolean", "Let the playing song end before pausing (default false)."),
            ActionParam("fadeOut", "boolean", "Lower the volume gradually during the last 30 seconds (default true)."))) { args ->
            val minutes = args.getInt("minutes")
            if (minutes !in 0..1439) throw ActionException("minutes must be between 0 and 1439")
            host().setSleepTimer(minutes, args.optBoolean("finishTrack", false), args.optBoolean("fadeOut", true))
            ok(if (minutes == 0) "Sleep timer off" else "Pausing in $minutes min")
        },
        StoneAction("player.sleep_timer_extend", "Add minutes to the running sleep timer.", ActionRisk.REVERSIBLE,
            listOf(ActionParam("minutes", "integer", "Minutes to add (1-180).", true))) { args ->
            val minutes = args.getInt("minutes")
            if (minutes !in 1..180) throw ActionException("minutes must be between 1 and 180")
            host().extendSleepTimer(minutes); ok("Added $minutes min")
        },
        // ---- library ----
        StoneAction("library.search", "Search songs and videos by title, artist, album or folder. Returns ids for other tools.",
            ActionRisk.READ, listOf(
                ActionParam("query", "string", "Text to look for. Empty lists everything."),
                ActionParam("kind", "string", "Restrict to audio or video.", options = listOf("audio", "video", "any")),
                ActionParam("limit", "integer", "Maximum results (default 25, max 200)."))) { args ->
            val query = args.optString("query")
            val kind = args.optString("kind", "any")
            val limit = args.optInt("limit", 25).coerceIn(1, 200)
            val matches = host().songs.asSequence()
                .filter { kind == "any" || (kind == "video") == it.isVideo }
                .filter { query.isBlank() || it.matches(query) }.toList()
            JSONObject().put("total", matches.size)
                .put("results", JSONArray(matches.take(limit).map { it.json() }))
        },
        StoneAction("library.stats", "Counts of songs, videos, artists, albums and playlists.", ActionRisk.READ) {
            val songs = host().songs
            JSONObject().put("songs", songs.count { !it.isVideo }).put("videos", songs.count { it.isVideo })
                .put("artists", songs.map { it.artist }.filter { it.isNotBlank() }.distinct().size)
                .put("albums", songs.map { it.album }.filter { it.isNotBlank() }.distinct().size)
                .put("playlists", host().playlists.size)
        },
        StoneAction("library.formats", "File formats of the library with how many songs and videos each has, and how many " +
            "originals are not listed because their converted .mmpt2/.mmpt5 is. Converting is optional: Stone plays its own " +
            ".mmpt2/.mmpt5 and whatever this phone can decode (MP3, M4A, FLAC, OGG, Opus, WAV, MP4, MKV, WebM…).", ActionRisk.READ) {
            val formats = host().songs.groupingBy { it.formatName().ifEmpty { "unknown" } }.eachCount().toList().sortedByDescending { it.second }
            JSONObject().put("formats", JSONArray(formats.map { (name, count) -> JSONObject().put("format", name).put("count", count)
                .put("decodedBy", if (LibraryFormats.isOwn("a.$name")) "stone" else "android") }))
                .put("convertedOriginalsNotListed", host().convertedOriginals)
        },
        StoneAction("library.rescan", "Scan the device and folders again for new or removed files.", ActionRisk.REVERSIBLE) {
            host().refreshLibrary(); ok("Scan started")
        },
        // ---- playlists ----
        StoneAction("playlist.list", "List playlists with their ids and song counts (only songs on this phone; a copy " +
            "restored from another phone can name songs this one does not have).", ActionRisk.READ) {
            val here = host().songs.mapTo(HashSet()) { it.id }
            JSONObject().put("playlists", JSONArray(host().playlists.map { playlist ->
                JSONObject().put("id", playlist.id).put("name", playlist.name).put("songs", playlist.songIds.count { it in here })
            }))
        },
        StoneAction("playlist.create", "Create an empty playlist.", ActionRisk.REVERSIBLE,
            listOf(ActionParam("name", "string", "Playlist name.", true))) { args ->
            val name = args.getString("name").trim()
            if (name.isEmpty()) throw ActionException("name must not be empty")
            host().createPlaylist(name); ok("Playlist '$name' created. Use playlist_list to get its id.")
        },
        StoneAction("playlist.add_songs", "Add songs to a playlist.", ActionRisk.REVERSIBLE, listOf(
            ActionParam("playlistId", "string", "Id from playlist_list.", true),
            ActionParam("songIds", "string", "Comma separated song ids from library_search.", true))) { args ->
            val playlist = host().playlists.firstOrNull { it.id == args.getString("playlistId") }
                ?: throw ActionException("No playlist with that id. Use playlist_list.")
            val targets = args.getString("songIds").split(',').map { it.trim() }.filter { it.isNotEmpty() }.map(::song)
            targets.forEach { host().addToPlaylist(playlist.id, it) }
            ok("${targets.size} song(s) added to '${playlist.name}'")
        },
    ) + StoneMediaActions.all() + StoneMetadataActions.all() + StoneSettingsActions.all() + StoneLookActions.all() +
        StoneBulkActions.all() + StoneAgentActions.all() + StoneCollectionActions.all() + StoneTogetherActions.all() + StoneGuide.action
}
