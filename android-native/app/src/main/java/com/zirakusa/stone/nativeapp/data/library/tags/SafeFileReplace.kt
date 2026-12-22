package com.zirakusa.stone.nativeapp.data.library.tags

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Replaces the bytes of a person's music file without ever leaving it broken (a tag edit or its undo):
 * 1. checks there is room, then copies the original to private storage, syncs it to disk and checks its hash;
 * 2. writes a «pending» marker (also synced) naming the file, the backup and both hashes;
 * 3. overwrites the original, syncs it, and reads it back: size and SHA-256 must be the new ones;
 * 4. only then deletes the marker and the backup.
 * If step 3 fails, the backup goes back at once (and is checked): [Restored]. If even that fails, the marker and the
 * backup stay and [NotRestored] says the file waits for [recover]. If the app dies in the middle, the marker stays and
 * [recover] (run when the app starts) puts the backup back; a backup is never deleted until the original is good.
 * A marker whose backup is gone cannot be finished ([Recovery.NO_BACKUP]): the file is refused new saves ([Unfinished])
 * until the person is told and [abandon] clears it. Pure JVM apart from `org.json`, shared with Stone Lite.
 * Every save takes this path, also when the new tags would fit without moving the audio.
 */
/** [freeBytes]: what the phone can still give the app in [folder] (StorageManager, see [MediaFileIo.safety]). */
class SafeFileReplace(private val folder: File, private val freeBytes: () -> Long) {
    /** Where the bytes go: the person's file, opened by the caller (MediaStore, a chosen folder or a plain file). */
    interface Target {
        val key: String
        fun read(): InputStream
        fun open(): Sink
    }

    /** A positional writer: writes from the start, cuts the rest off, and syncs to disk. */
    interface Sink : AutoCloseable {
        fun write(bytes: ByteArray, length: Int)
        fun truncate(size: Long)
        fun sync()
    }

    class NotEnoughSpace : IOException("Not enough free space for a safe copy")
    class Restored(cause: Throwable) : IOException("The file was put back as it was", cause)
    /** The save failed and putting the file back failed too: marker and backup are kept for [recover]. */
    class NotRestored(cause: Throwable) : IOException("The file could not be put back yet; it waits for recovery", cause)
    /** An earlier save of this file was cut off and cannot be finished yet: nothing was touched. */
    class Unfinished : IOException(UNFINISHED)

    data class Pending(val id: String, val key: String, val backup: File, val oldHash: String, val newHash: String)

    /** What [recover] did with an interrupted save. */
    enum class Recovery {
        /** The backup was put back. */
        RESTORED,
        /** The file already held the old or the new bytes; only the leftovers were cleared. */
        ALREADY_GOOD,
        /** Nothing to do: the save finished meanwhile (its marker is gone). */
        GONE,
        /** The marker is there but its backup is not; nothing was touched. */
        NO_BACKUP,
    }

    /**
     * Puts [replacement] in place of [target]'s bytes, or leaves the original exactly as it was. Holds the
     * process-wide [LOCK] the whole time, so a recovery (e.g. after the screen is recreated) never runs during a save.
     * An earlier interrupted save of the same file is finished first; if that fails, this save is refused.
     */
    fun replace(target: Target, replacement: File) = synchronized(LOCK) {
        folder.mkdirs()
        pending().filter { it.key == target.key }.forEach { earlier ->
            if (recover(earlier, target) == Recovery.NO_BACKUP) throw Unfinished()
        }
        val id = UUID.randomUUID().toString()
        val backup = File(folder, "$id.bak")
        val expected = replacement.length()
        check(expected > 0) { "The new file is empty" }
        if (!hasRoomFor(expected)) throw NotEnoughSpace()
        val oldHash = try { target.read().use { input -> copyDurably(input, backup) } }
            catch (e: Exception) { backup.delete(); throw e }        // the original was not touched yet
        val newHash = replacement.inputStream().use(::sha256)
        val marker = File(folder, "$id.pending")
        try {
            writeDurably(marker, JSONObject().put("key", target.key).put("backup", backup.name).put("old", oldHash)
                .put("new", newHash).toString().toByteArray())
        } catch (e: Exception) { forget(marker, backup); throw e }   // the original was not touched yet
        try {
            replacement.inputStream().use { overwrite(target, it, expected) }
            verify(target, expected, newHash)
        } catch (e: Exception) {
            try { restore(target, backup, oldHash) }
            catch (notBack: Exception) { e.addSuppressed(notBack); throw NotRestored(e) }   // marker and backup stay
            forget(marker, backup)
            throw Restored(e)
        }
        forget(marker, backup)
    }

    /** Free space needed before a save of a [size]-byte file: its backup plus a margin. */
    fun hasRoomFor(size: Long) = freeBytes() >= size + MARGIN

    /** Interrupted saves (the app died in the middle), oldest first. */
    fun pending(): List<Pending> = folder.listFiles { f -> f.name.endsWith(".pending") }.orEmpty()
        .sortedBy { it.lastModified() }.mapNotNull { marker ->
            runCatching {
                val json = JSONObject(marker.readText())
                Pending(marker.name.removeSuffix(".pending"), json.getString("key"), File(folder, json.getString("backup")),
                    json.getString("old"), json.getString("new"))
            }.getOrNull()
        }

    /**
     * Finishes an interrupted save: if the file already holds the new bytes or the old ones, nothing is written;
     * otherwise the backup goes back. The backup is deleted only once the file is good. Runs under [LOCK] and
     * re-checks the marker there: a save that was still running when [entry] was listed has finished by then.
     */
    fun recover(entry: Pending, target: Target): Recovery = synchronized(LOCK) {
        val marker = File(folder, "${entry.id}.pending")
        if (!marker.exists()) return Recovery.GONE
        val now = runCatching { target.read().use(::sha256) }.getOrNull()
        if (now == entry.newHash || now == entry.oldHash) { forget(marker, entry.backup); return Recovery.ALREADY_GOOD }
        if (!entry.backup.exists()) return Recovery.NO_BACKUP
        restore(target, entry.backup, entry.oldHash)
        forget(marker, entry.backup)
        Recovery.RESTORED
    }

    /**
     * Deletes backups that no marker names (a save that died between copying and marking: its file was not touched).
     * Under [LOCK], so never the backup of a save in progress.
     */
    fun clearOrphans(): Int = synchronized(LOCK) {
        val named = pending().mapTo(HashSet()) { it.backup.name }
        folder.listFiles { f -> f.name.endsWith(".bak") && f.name !in named }.orEmpty().count { it.delete() }
    }

    /**
     * After the person was told that [entry]'s file could not be recovered (its backup is gone), forgets the marker so
     * the file can be edited again. Does nothing while the backup exists: then [recover] must run instead.
     */
    fun abandon(entry: Pending): Boolean = synchronized(LOCK) {
        if (entry.backup.exists()) return false
        File(folder, "${entry.id}.pending").delete()
    }

    private fun restore(target: Target, backup: File, hash: String) {
        backup.inputStream().use { overwrite(target, it, backup.length()) }
        verify(target, backup.length(), hash)
    }

    private fun overwrite(target: Target, input: InputStream, size: Long) {
        target.open().use { sink ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                sink.write(buffer, read)
            }
            sink.truncate(size)
            sink.sync()
        }
    }

    private fun verify(target: Target, size: Long, hash: String) {
        var length = 0L
        val digest = MessageDigest.getInstance("SHA-256")
        target.read().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) { val n = input.read(buffer); if (n < 0) break; length += n; digest.update(buffer, 0, n) }
        }
        if (length != size || hex(digest.digest()) != hash) throw IOException("The file does not match after writing")
    }

    private fun forget(marker: File, backup: File) { marker.delete(); backup.delete() }

    companion object {
        /** One lock for the whole process: every instance on the same folder shares it. */
        private val LOCK = Any()
        /** Why a save is refused while an earlier interrupted save of the same file cannot be finished. */
        const val UNFINISHED = "An earlier save of this file is unfinished"
        private const val BUFFER = 64 * 1024
        /** Room kept free on top of the backup, so the phone is never filled to the last byte. */
        const val MARGIN = 8L * 1024 * 1024

        fun sha256(input: InputStream): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
            return hex(digest.digest())
        }

        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

        /** Copies [input] into [file], syncs it to disk and returns the SHA-256 of what was copied. */
        fun copyDurably(input: InputStream, file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileOutputStream(file).use { out ->
                val buffer = ByteArray(BUFFER)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n); out.write(buffer, 0, n) }
                out.flush(); out.fd.sync()
            }
            val hash = hex(digest.digest())
            check(file.inputStream().use(::sha256) == hash) { "The backup copy does not match" }
            return hash
        }

        private fun writeDurably(file: File, bytes: ByteArray) =
            FileOutputStream(file).use { it.write(bytes); it.flush(); it.fd.sync() }
    }
}
