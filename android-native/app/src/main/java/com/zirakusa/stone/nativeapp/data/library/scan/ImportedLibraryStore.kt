package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import com.zirakusa.stone.core.Song
import org.json.JSONArray
import java.io.File

/** Legacy app-private media index kept so imports from older releases remain playable.
 * There is no import/export UI in the current app. */
class ImportedLibraryStore(context: Context) {
    private val index = File(context.filesDir, "imported-media/index.json")

    init { index.parentFile?.mkdirs() }

    @Synchronized fun songs(): List<Song> = runCatching {
        val values = JSONArray(index.takeIf(File::exists)?.readText() ?: "[]")
        List(values.length()) { SongJson.fromJson(values.getJSONObject(it)) }.filter { LibraryFormats.acceptsUri(it.uri) }
    }.getOrDefault(emptyList())

    @Synchronized fun remove(uri: String) {
        val current = songs()
        if (current.none { it.uri == uri }) return
        write(current.filterNot { it.uri == uri })
    }

    @Synchronized fun merge(additions: List<Song>): List<Song> {
        val merged = (songs() + additions).distinctBy { it.uri }
        write(merged)
        return merged
    }

    private fun write(merged: List<Song>) {
        val values = JSONArray().apply { merged.forEach { put(SongJson.toJson(it)) } }
        val temporary = File(index.parentFile, "index.json.tmp")
        temporary.writeText(values.toString())
        check(temporary.renameTo(index) || temporary.copyTo(index, overwrite = true).let { temporary.delete(); true })
    }
}
