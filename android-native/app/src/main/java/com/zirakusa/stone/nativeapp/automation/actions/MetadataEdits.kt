package com.zirakusa.stone.nativeapp.automation.actions

import android.content.Context
import androidx.core.net.toUri
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTagEditor
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTags
import com.zirakusa.stone.nativeapp.data.library.artwork.CoverDownloader
import com.zirakusa.stone.nativeapp.data.library.tags.EditBackup
import com.zirakusa.stone.nativeapp.data.library.tags.EditJournal
import com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsOverrides
import com.zirakusa.stone.nativeapp.data.library.tags.MediaFileIo
import com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace
import com.zirakusa.stone.nativeapp.data.library.tags.VideoMetadataEditor
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Tag, lyrics and cover edits made by agents and from the screen. Every edit stores what it replaced in the
 * [EditJournal] first, so metadata_undo can put it back. Runs on a background thread.
 */
internal class MetadataEdits(private val context: Context) {
    val journal = EditJournal(context)
    /** The person's song files (a test puts a fake here to make saves fail). */
    private val files: TagFiles = tagFiles(context)
    private val lyrics = LyricsOverrides(context)

    /** Current values of the editable fields. */
    fun current(song: Song): JSONObject = if (song.isVideo) {
        val draft = VideoMetadataEditor(context).read(song.uri).draft
        JSONObject().put("title", draft.title).put("artist", draft.author).put("album", draft.album).put("genre", draft.genre)
            .put("description", draft.description).put("date", draft.date).put("keywords", draft.keywords)
    } else {
        val tags = files.read(song.uri)
        JSONObject().put("title", tags.title).put("artist", tags.artist).put("album", tags.album).put("genre", tags.genre)
            .put("language", tags.language)
    }

    /** What [change] would do, without touching anything (dryRun). */
    fun preview(song: Song, change: JSONObject): JSONObject {
        val now = current(song)
        val changes = JSONObject()
        FIELDS.filter(change::has).forEach { field ->
            val target = change.getString(field)
            if (now.optString(field) != target) changes.put(field, JSONObject().put("from", now.optString(field)).put("to", target))
        }
        if (change.has("coverUrl")) changes.put("cover", JSONObject().put("to", change.getString("coverUrl")))
        if (change.optBoolean("removeCover")) changes.put("cover", JSONObject().put("to", "removed"))
        val problem = writeProblem(song)
        return JSONObject().put("id", song.id).put("title", song.title).put("isVideo", song.isVideo).put("changes", changes)
            .apply { problem?.let { put("warning", JSONObject().put("code", it.first).put("message", it.second)) } }
    }

    /** Asks Android once for every file of the batch that needs it; returns the ids that stay locked. */
    suspend fun ensureWriteAccess(songs: List<Song>): Set<String> {
        val locked = songs.filter { MediaFileIo.needsWriteConsent(context, it.uri) }
        if (locked.isEmpty()) return emptySet()
        val sender = MediaFileIo.writeConsentRequest(context, locked.map { it.uri }) ?: return locked.ids()
        return if (StoneAutomation.requestWriteAccess(locked.size, sender)) emptySet() else locked.ids()
    }

    /** Applies one change set, backing up what it replaces. */
    fun apply(song: Song, change: JSONObject, batch: String): JSONObject {
        val cover = change.optString("coverUrl").takeIf { it.isNotBlank() }?.let(CoverDownloader::download)
        val removeCover = change.optBoolean("removeCover", false) && cover == null
        val coverChanged = cover != null || removeCover
        val id = UUID.randomUUID().toString().take(12)
        val before = current(song)
        return if (song.isVideo) {
            if (change.has("language")) throw ActionException("language is only for songs.", "INVALID_PARAM")
            val editor = VideoMetadataEditor(context)
            val draft = editor.read(song.uri).draft
            before.put("thumbnailUri", draft.thumbnailUri)
            val previousCover = if (coverChanged && draft.thumbnailUri.isNotBlank())
                runCatching { context.contentResolver.openInputStream(draft.thumbnailUri.toUri())?.use { it.readBytes() } }.getOrNull()
                else null
            val thumbnail = cover?.let { editor.saveVideoFrame(song.uri, CoverDownloader.decode(it)) }
            val saved = editor.save(song.uri, draft.copy(
                title = change.optString("title", draft.title), author = change.optString("artist", draft.author),
                album = change.optString("album", draft.album), genre = change.optString("genre", draft.genre),
                description = change.optString("description", draft.description), date = change.optString("date", draft.date),
                keywords = change.optString("keywords", draft.keywords),
                thumbnailUri = thumbnail ?: if (removeCover) "" else draft.thumbnailUri, thumbnailChanged = coverChanged))
            journal.add(EditBackup(id, System.currentTimeMillis(), batch, song.id, song.uri, song.title, "video", before,
                coverChanged, previousCover?.let { journal.saveCover(id, it) }))
            JSONObject().put("id", song.id).put("backupId", id).put("writtenToFile", saved.nativeFileWritten)
                .apply { saved.nativeFailureMessage?.let { put("note", "Kept in Stone only: $it") } }
        } else {
            writeProblem(song)?.let { (code, message) ->
                throw ActionException(message, code, if (code == "ANDROID_CONSENT") ANDROID_HINT else null)
            }
            if (FIELDS.drop(5).any(change::has))
                throw ActionException("description, date and keywords are only for videos.", "INVALID_PARAM")
            val previousCover = if (coverChanged) files.cover(song.uri) else null
            // The journal gets the entry only after the file was written and checked.
            safely(song.title) { files.write(song.uri, AudioTags(
                title = change.optString("title", before.optString("title")), artist = change.optString("artist", before.optString("artist")),
                album = change.optString("album", before.optString("album")), genre = change.optString("genre", before.optString("genre")),
                language = change.optString("language", before.optString("language")), cover = cover, removeCover = removeCover)) }
            journal.add(EditBackup(id, System.currentTimeMillis(), batch, song.id, song.uri, song.title, "audio", before,
                coverChanged, previousCover?.let { journal.saveCover(id, it) }))
            JSONObject().put("id", song.id).put("backupId", id).put("writtenToFile", true)
        }
    }

    /** «Guardar» in the tag editor: writes [tags] into the file and keeps what they replaced, so it can be undone. */
    fun saveFromScreen(song: Song, tags: AudioTags) {
        val before = current(song)
        val coverChanged = tags.cover != null || tags.removeCover
        val previousCover = if (coverChanged) files.cover(song.uri) else null
        files.write(song.uri, tags)
        val id = UUID.randomUUID().toString().take(12)
        journal.add(EditBackup(id, System.currentTimeMillis(), id, song.id, song.uri, song.title, "audio", before,
            coverChanged, previousCover?.let { journal.saveCover(id, it) }))
    }

    /** Lyrics saved in the lyrics sheet, also inside the file. [previous]: what Stone had for the song before. */
    fun saveLyricsFromScreen(song: Song, text: String, previous: String?) {
        val before = JSONObject().put("fileLyrics", files.lyrics(song.uri)).apply { previous?.let { put("lyrics", it) } }
        files.write(song.uri, AudioTags(lyrics = text.trim(), lyricsOnly = true))
        val id = UUID.randomUUID().toString().take(12)
        journal.add(EditBackup(id, System.currentTimeMillis(), id, song.id, song.uri, song.title, "lyrics", before))
    }

    /** The newest edit inside [song]'s file that «Deshacer el último cambio» can revert, or null. */
    fun lastEdit(song: Song): EditBackup? = journal.list().firstOrNull { it.uri == song.uri && it.kind != "video" }

    /** «Deshacer el último cambio»: puts back what [backup] replaced and forgets it. */
    fun undoFromScreen(backup: EditBackup) { undo(backup); journal.remove(setOf(backup.id)) }

    fun lyricsOf(song: Song): String = lyrics.get(song.id)
        ?: song.lyrics.ifEmpty { song.syncedLyrics.map { it.text } }.joinToString("\n")

    /**
     * Saves lyrics in Stone and, when the file allows it (a writable .mmpt2, MP3, M4A, FLAC or OGG), also inside the file
     * so they travel with it. Returns the backup id and whether the file got them (false only when the file cannot hold
     * them: another format, or Android has not allowed writing it). The file goes first: if writing it fails in any
     * way, nothing changes in Stone either, the journal gets nothing and the tool answers with the error.
     */
    fun setLyrics(song: Song, text: String, batch: String): Pair<String, Boolean> {
        val id = UUID.randomUUID().toString().take(12)
        val before = JSONObject().apply { lyrics.get(song.id)?.let { put("lyrics", it) } }
        val canEmbed = !song.isVideo && files.supports(song.uri) &&
            !MediaFileIo.needsWriteConsent(context, song.uri)
        val embedded = canEmbed && try {
            val fileLyrics = files.lyrics(song.uri)
            files.write(song.uri, AudioTags(lyrics = text.trim(), lyricsOnly = true))
            before.put("fileLyrics", fileLyrics)
            true
        } catch (failed: Exception) {
            // The file can hold lyrics, so any failure is the tool's error; nothing changes in Stone either.
            throw if (isSafetyRefusal(failed)) safetyError(song.title, failed) else ActionException(
                "Could not write the lyrics into '${song.title}': ${failed.message ?: "unknown error"}. Nothing was changed.",
                "WRITE_FAILED")
        }
        if (text.isBlank()) lyrics.clear(song.id) else lyrics.put(song.id, text.trim())
        journal.add(EditBackup(id, System.currentTimeMillis(), batch, song.id, song.uri, song.title, "lyrics", before))
        return id to embedded
    }

    /** Runs a file write; the safe-save refusals become clear MCP errors (the file is as it was). */
    private fun <T> safely(title: String, write: () -> T): T = try { write() } catch (e: Exception) {
        if (isSafetyRefusal(e)) throw safetyError(title, e) else throw e
    }

    /** Puts back what [backup] replaced. */
    fun undo(backup: EditBackup) {
        val before = backup.before
        val oldCover = backup.coverFile?.let { File(it) }?.takeIf { it.exists() }?.readBytes()
        when (backup.kind) {
            "lyrics" -> {
                // The file first (it gets back the lyrics it had; none = removed), then Stone: a refused save changes nothing.
                if (before.has("fileLyrics")) safely(backup.title) { files.write(backup.uri, AudioTags(lyrics = before.getString("fileLyrics"), lyricsOnly = true)) }
                if (before.has("lyrics")) lyrics.put(backup.songId, before.getString("lyrics")) else lyrics.delete(backup.songId)
            }
            "video" -> {
                val editor = VideoMetadataEditor(context)
                val draft = editor.read(backup.uri).draft
                val thumbnail = if (!backup.coverChanged) draft.thumbnailUri
                    else oldCover?.let { editor.saveVideoFrame(backup.uri, CoverDownloader.decode(it)) } ?: ""
                editor.save(backup.uri, draft.copy(title = before.optString("title"), author = before.optString("artist"),
                    album = before.optString("album"), genre = before.optString("genre"),
                    description = before.optString("description"), date = before.optString("date"),
                    keywords = before.optString("keywords"), thumbnailUri = thumbnail, thumbnailChanged = backup.coverChanged))
            }
            else -> {
                if (MediaFileIo.needsWriteConsent(context, backup.uri)) throw ActionException(
                    "Android has not allowed Stone to write '${backup.title}'.", "ANDROID_CONSENT", ANDROID_HINT)
                safely(backup.title) { files.write(backup.uri, AudioTags(before.optString("title"), before.optString("artist"),
                    before.optString("album"), before.optString("genre"), before.optString("language"),
                    cover = if (backup.coverChanged) oldCover else null, removeCover = backup.coverChanged && oldCover == null)) }
            }
        }
    }

    /** Code and message when an audio file cannot be written, else null. */
    private fun writeProblem(song: Song): Pair<String, String>? = when {
        song.isVideo -> null
        !files.supports(song.uri) -> "UNSUPPORTED_FORMAT" to "'${song.title}' cannot be tagged: Stone edits .mmpt2, MP3, M4A, FLAC and OGG files."
        MediaFileIo.needsWriteConsent(context, song.uri) -> "ANDROID_CONSENT" to "Android has not allowed Stone to write '${song.title}' yet."
        else -> null
    }


    private fun List<Song>.ids() = map { it.id }.toSet()

    /** Reads and writes the tags inside a person's song file; writes go through [SafeFileReplace]. */
    interface TagFiles {
        fun supports(uri: String): Boolean
        fun read(uri: String): AudioTags
        fun write(uri: String, tags: AudioTags)
        fun lyrics(uri: String): String
        fun cover(uri: String): ByteArray?
    }

    private class RealTagFiles(private val context: Context) : TagFiles {
        private val editor = AudioTagEditor(context)
        override fun supports(uri: String) = editor.supports(uri)
        override fun read(uri: String) = editor.read(uri)
        override fun write(uri: String, tags: AudioTags) = editor.write(uri, tags)
        override fun lyrics(uri: String) = editor.lyrics(uri)
        override fun cover(uri: String): ByteArray? = runCatching { editor.cover(uri) }.getOrNull()
    }

    companion object {
        /** Where [MetadataEdits] reaches the files; only tests replace it. */
        @Volatile var tagFiles: (Context) -> TagFiles = { RealTagFiles(it) }

        /** A save [SafeFileReplace] refused or undid (or could not undo yet: [SafeFileReplace.NotRestored]). */
        fun isSafetyRefusal(e: Throwable) = e is SafeFileReplace.NotEnoughSpace || e is SafeFileReplace.Restored ||
            e is SafeFileReplace.NotRestored || e is SafeFileReplace.Unfinished

        fun safetyError(title: String, e: Throwable): ActionException = when (e) {
            is SafeFileReplace.NotEnoughSpace -> ActionException("Not enough free space to keep a safety copy of " +
                "'$title' while saving; nothing was changed.", "NOT_ENOUGH_SPACE", "Free some space on the phone and try again.")
            is SafeFileReplace.Restored -> ActionException("Saving '$title' failed midway and the file was put back " +
                "exactly as it was; nothing was changed.", "FILE_RESTORED", "Try again; if it keeps failing, check the storage.")
            is SafeFileReplace.NotRestored -> ActionException("Saving '$title' failed midway and the file could not be " +
                "put back yet; Stone keeps its safety copy and puts it back the next time it starts.", "FILE_PENDING_RECOVERY",
                "Ask the user to open Stone (it may ask for permission); do not edit this file until then.")
            else -> ActionException("An earlier save of '$title' was interrupted and is not finished yet; nothing was " +
                "changed.", "SAVE_PENDING", "Open Stone so it can finish it (it may ask for permission), then try again.")
        }

        val FIELDS = listOf("title", "artist", "album", "genre", "language", "description", "date", "keywords")
        const val ANDROID_HINT = "Turn on Stone > Ajustes > Modo MCP > Seguridad > 'Acceso a todos los archivos' so Android stops asking."
    }
}
