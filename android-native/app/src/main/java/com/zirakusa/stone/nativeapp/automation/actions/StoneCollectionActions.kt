package com.zirakusa.stone.nativeapp.automation.actions

import com.zirakusa.stone.core.ScanFilter
import com.zirakusa.stone.core.VoicePlay
import org.json.JSONArray
import org.json.JSONObject

/** Added in 1.9.0: the short/small filter, playlist order, queue as playlist, «mezclar todo» and the local copy. */
internal object StoneCollectionActions {
    private fun host() = StoneAutomation.requireHost()
    private fun ok(message: String) = JSONObject().put("ok", true).put("message", message)
    private fun ids(args: JSONObject, name: String) = args.getString(name).split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun all(): List<StoneAction> = listOf(
        StoneAction("library.set_scan_filter", "Hide short or small audio (ringtones, notification sounds, clips) from the " +
            "library: songs lasting minSeconds or less, or smaller than minKb. 0 turns a limit off. Hidden songs appear in " +
            "library_hidden_list and library_show_hidden brings one back. Videos are never filtered. Omitted values stay.",
            ActionRisk.REVERSIBLE, listOf(
                ActionParam("minSeconds", "integer", "Minimum duration in seconds, 0-${ScanFilter.MAX_SECONDS} (screen offers ${ScanFilter.durationChoicesSeconds})."),
                ActionParam("minKb", "integer", "Minimum size in KB, 0-${ScanFilter.MAX_KB} (screen offers ${ScanFilter.sizeChoicesKb})."))) { args ->
            val (seconds0, kb0) = host().scanFilter
            val seconds = args.optInt("minSeconds", seconds0)
            val kb = args.optInt("minKb", kb0)
            if (seconds !in 0..ScanFilter.MAX_SECONDS) throw ActionException("minSeconds must be between 0 and ${ScanFilter.MAX_SECONDS}", "INVALID_PARAM")
            if (kb !in 0..ScanFilter.MAX_KB) throw ActionException("minKb must be between 0 and ${ScanFilter.MAX_KB}", "INVALID_PARAM")
            host().setScanFilter(seconds, kb)
            ok("Hiding songs of $seconds s or less, or under $kb KB (0 = off)").put("minSeconds", seconds).put("minKb", kb)
        },
        StoneAction("playlist.reorder", "Put a playlist's songs in a manual order (like dragging them in the list). Songs " +
            "left out of songIds keep their order after the ones given; nothing is removed.", ActionRisk.REVERSIBLE, listOf(
                ActionParam("playlistId", "string", "Id from playlist_list.", true),
                ActionParam("songIds", "string", "Comma separated song ids in the new order.", true))) { args ->
            val playlist = host().playlists.firstOrNull { it.id == args.getString("playlistId") }
                ?: throw ActionException("No playlist with that id. Use playlist_list.", "NOT_FOUND")
            val wanted = ids(args, "songIds").ifEmpty { throw ActionException("songIds is empty.", "INVALID_PARAM") }
            val unknown = wanted.filterNot { it in playlist.songIds }
            if (unknown.isNotEmpty()) throw ActionException("Not in '${playlist.name}': ${unknown.take(5)}", "NOT_FOUND",
                "Use playlist_songs or library_search to get the ids that are in the playlist.")
            host().reorderPlaylist(playlist.id, wanted); ok("'${playlist.name}' reordered")
        },
        StoneAction("playlist.from_queue", "Save the current playback queue, in its order, as a new playlist («guardar la " +
            "cola como lista»). Answer: playlistId.", ActionRisk.REVERSIBLE, listOf(
                ActionParam("name", "string", "Name of the new playlist.", true))) { args ->
            val name = args.getString("name").trim().ifEmpty { throw ActionException("name must not be empty", "INVALID_PARAM") }
            val queue = host().playback.queue.map { it.id }
            if (queue.isEmpty()) throw ActionException("The queue is empty.", "EMPTY_QUEUE", "Play something first.")
            val id = host().createPlaylistWith(name, queue) ?: throw ActionException("Could not create the playlist.")
            ok("Playlist '$name' with ${queue.size} song(s)").put("playlistId", id).put("songs", queue.size)
        },
        StoneAction("player.shuffle_all", "Play every song in the library shuffled («mezclar todo», the same as the " +
            "shortcut on Stone's icon). Videos are left out.", ActionRisk.REVERSIBLE) {
            val mix = VoicePlay.shuffled(host().songs, System.currentTimeMillis())
            val first = mix.firstOrNull() ?: throw ActionException("There are no songs in the library.", "EMPTY_LIBRARY")
            host().play(first, mix); ok("Shuffling ${mix.size} song(s)").put("songs", mix.size)
        },
        // ---- local copy (Ajustes › Copia de seguridad); never leaves the phone unless the person moves the file ----
        StoneAction("backup.summary", "What a local copy made now would hold: counts of playlists, favourites, play counts, " +
            "lyrics, hidden files and settings. Media files are never in it.", ActionRisk.READ) {
            host().backupSummary() ?: throw ActionException("Open Stone on the phone.", "STONE_CLOSED")
        },
        StoneAction("backup.export", "Open Android's «save as» dialog on the phone so the person saves a local copy " +
            "(a .json file) where they choose. Nothing is uploaded.", ActionRisk.REVERSIBLE) {
            if (!host().openBackupDialog(restore = false)) throw ActionException("Open Stone on the phone.", "STONE_CLOSED")
            ok("The save dialog is open on the phone")
        },
        StoneAction("backup.restore", "Restore a local copy: the person approves on the phone, picks the file, sees what " +
            "it holds and confirms; only then playlists, favourites, counts, lyrics and settings are replaced. Critical.",
            ActionRisk.CRITICAL, summary = { "Restaurar una copia de seguridad (reemplaza listas, favoritas y ajustes)" }) {
            if (!host().openBackupDialog(restore = true)) throw ActionException("Open Stone on the phone.", "STONE_CLOSED")
            ok("The file picker is open on the phone; Stone asks again before replacing anything")
        },
        StoneAction("backup.import_lite", "Bring playlists, favourites, play counts, hidden files and lyrics from a copy saved " +
            "in the Stone Lite app (Stone Lite › Ajustes › Copia de seguridad): the person approves on the phone, picks the " +
            "file, sees what it would add and confirms. It only adds; nothing in Stone is removed or replaced, and settings " +
            "stay as they are.", ActionRisk.CRITICAL, summary = { "Traer listas, favoritas y letras de Stone Lite" }) {
            if (!host().openLiteImport()) throw ActionException("Open Stone on the phone.", "STONE_CLOSED")
            ok("The file picker is open on the phone; Stone asks again before adding anything")
        },
    )
}
