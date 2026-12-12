package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.net.Uri
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.tags.LanguageTagReader
import com.zirakusa.stone.nativeapp.data.library.tags.MediaFileIo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Adds the language to the songs Android's media index gives (it has no language column). A file is opened only the
 * first time, or when it changed since the last scan; songs that are unchanged keep what was read before.
 */
class LanguageFiller(private val context: Context) {
    suspend fun fill(fresh: List<Song>, previous: List<Song>): List<Song> {
        val known = previous.associateBy { it.id }
        return fresh.map { song ->
            currentCoroutineContext().ensureActive()
            val old = known[song.id]
            when {
                old != null && old.languageChecked && old.canReuse(song.size, song.modifiedMs) ->
                    song.copy(language = old.language, languageChecked = true)
                song.isVideo -> song
                else -> {
                    val head = runCatching { MediaFileIo.readHead(context, Uri.parse(song.uri), LanguageTagReader.HEAD) }
                        .getOrDefault(ByteArray(0))
                    song.copy(language = LanguageTagReader.read(head), languageChecked = true)
                }
            }
        }
    }
}
