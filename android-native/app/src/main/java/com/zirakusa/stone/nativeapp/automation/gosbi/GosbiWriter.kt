package com.zirakusa.stone.nativeapp.automation.gosbi

import com.zirakusa.stone.core.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Writes the music library to Downloads/gosbi/stone/library.json atomically. */
object GosbiWriter {

    fun write(songs: List<Song>) {
        val dir = GosbiContract.dir()
        if (!dir.exists() && !dir.mkdirs()) return
        val array = JSONArray()
        songs.forEach { song ->
            array.put(JSONObject().apply {
                put("id", song.id)
                put("title", song.title)
                put("artist", song.artist)
                put("album", song.album)
                put("folder", song.folder)
                put("duration_ms", song.durationMs)
                put("genre", song.genre)
                put("has_lyrics", song.lyrics.isNotEmpty() || song.syncedLyrics.isNotEmpty())
                put("is_video", song.isVideo)
            })
        }
        val part = File(dir, "library.json.part")
        part.writeText(array.toString())
        part.renameTo(GosbiContract.library())
    }
}
