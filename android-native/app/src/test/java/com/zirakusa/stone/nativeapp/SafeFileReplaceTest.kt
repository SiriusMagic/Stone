package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** A tag save never leaves the person's file broken: a failure anywhere, or the app dying, ends with the original. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafeFileReplaceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var folder: File
    private lateinit var song: File
    private lateinit var replacement: File
    private val original = ByteArray(300_000) { (it * 7).toByte() }
    private val edited = ByteArray(310_000) { (it * 13).toByte() }

    /** Stands for the app being killed: not an Exception, so nothing in the app catches it. */
    private class ProcessDeath : Error()

    private enum class Fail { NONE, FIRST_BYTE, MIDDLE, TRUNCATE, SYNC, DEATH }

    /** The song as a plain file whose writer can fail at a chosen point (and then fails only once). */
    private inner class FaultyTarget(var fail: Fail) : SafeFileReplace.Target {
        override val key = "file://${song.absolutePath}"
        override fun read() = song.inputStream()
        override fun open(): SafeFileReplace.Sink {
            val file = RandomAccessFile(song, "rw")
            val mode = fail.also { fail = Fail.NONE }
            var written = 0L
            return object : SafeFileReplace.Sink {
                override fun write(bytes: ByteArray, length: Int) {
                    if (mode == Fail.FIRST_BYTE) throw IOException("disk full")
                    if ((mode == Fail.MIDDLE || mode == Fail.DEATH) && written > 100_000) {
                        file.write(bytes, 0, length / 2)                        // half a buffer reached the disk
                        if (mode == Fail.DEATH) throw ProcessDeath() else throw IOException("access revoked")
                    }
                    file.write(bytes, 0, length); written += length
                }
                override fun truncate(size: Long) { if (mode == Fail.TRUNCATE) throw IOException("truncate"); file.setLength(size) }
                override fun sync() { if (mode == Fail.SYNC) throw IOException("sync"); file.fd.sync() }
                override fun close() = file.close()
            }
        }
    }

    @Before fun setUp() {
        folder = File(context.filesDir, "safety-test").apply { deleteRecursively(); mkdirs() }
        song = File(context.cacheDir, "song.mp3").apply { writeBytes(original) }
        replacement = File(context.cacheDir, "new.mp3").apply { writeBytes(edited) }
    }

    private fun safety(free: Long = Long.MAX_VALUE) = SafeFileReplace(folder) { free }
    private fun leftovers() = folder.listFiles().orEmpty().map { it.name }

    @Test fun aGoodSaveWritesTheNewBytesAndLeavesNothingBehind() {
        safety().replace(FaultyTarget(Fail.NONE), replacement)
        assertArrayEquals(edited, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test fun aFailureAnywhereGivesTheOriginalBack() {
        listOf(Fail.FIRST_BYTE, Fail.MIDDLE, Fail.TRUNCATE, Fail.SYNC).forEach { fail ->
            song.writeBytes(original)
            assertThrows(fail.name, SafeFileReplace.Restored::class.java) { safety().replace(FaultyTarget(fail), replacement) }
            assertArrayEquals(fail.name, original, song.readBytes())
            assertEquals(fail.name, emptyList<String>(), leftovers())
        }
    }

    @Test fun whenTheAppDiesMidWriteTheNextStartPutsTheOriginalBack() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        assertFalse("the file is broken right now", original.contentEquals(song.readBytes()))
        assertTrue("backup and marker survive", leftovers().any { it.endsWith(".pending") } && leftovers().any { it.endsWith(".bak") })
        val restart = safety()                                                          // a new process
        val pending = restart.pending().single()
        assertEquals(SafeFileReplace.Recovery.RESTORED, restart.recover(pending, FaultyTarget(Fail.NONE)))
        assertArrayEquals(original, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test fun aRecoveryThatCannotWriteKeepsTheBackup() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        val restart = safety()
        assertThrows(SecurityException::class.java) {
            restart.recover(restart.pending().single(), object : SafeFileReplace.Target by FaultyTarget(Fail.NONE) {
                override fun open(): SafeFileReplace.Sink = throw SecurityException("access lost")
            })
        }
        assertEquals("nothing is thrown away until the file is good", 2, leftovers().size)
        assertEquals(SafeFileReplace.Recovery.RESTORED, restart.recover(restart.pending().single(), FaultyTarget(Fail.NONE)))
        assertArrayEquals(original, song.readBytes())
    }

    @Test fun aSaveThatHadFinishedIsLeftAlone() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        song.writeBytes(edited)                                // as if the write completed just before the app died
        val restart = safety()
        assertEquals(SafeFileReplace.Recovery.ALREADY_GOOD, restart.recover(restart.pending().single(), FaultyTarget(Fail.NONE)))
        assertArrayEquals(edited, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    @Test fun withoutRoomForTheBackupNothingIsTouched() {
        assertThrows(SafeFileReplace.NotEnoughSpace::class.java) { safety(free = 1_000).replace(FaultyTarget(Fail.NONE), replacement) }
        assertArrayEquals(original, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    /**
     * The screen is recreated while a save is still writing: the start-up recovery (another instance, another
     * thread) waits for the save, then finds its marker gone and touches nothing. The file ends up complete and new.
     */
    @Test fun aRecoveryDuringASaveWaitsAndLeavesTheSaveAlone() {
        val paused = java.util.concurrent.CountDownLatch(1)
        val resume = java.util.concurrent.CountDownLatch(1)
        val slow = object : SafeFileReplace.Target by FaultyTarget(Fail.NONE) {
            override fun open(): SafeFileReplace.Sink {
                val file = RandomAccessFile(song, "rw")
                var written = 0L
                return object : SafeFileReplace.Sink {
                    override fun write(bytes: ByteArray, length: Int) {
                        if (written > 100_000 && paused.count > 0) { paused.countDown(); resume.await() }
                        file.write(bytes, 0, length); written += length
                    }
                    override fun truncate(size: Long) = file.setLength(size)
                    override fun sync() = file.fd.sync()
                    override fun close() = file.close()
                }
            }
        }
        var saveError: Throwable? = null
        val save = Thread { runCatching { safety().replace(slow, replacement) }.onFailure { saveError = it } }.apply { start() }
        assertTrue(paused.await(10, java.util.concurrent.TimeUnit.SECONDS))
        val other = safety()
        val live = other.pending().single()                                     // the running save's marker
        var result: SafeFileReplace.Recovery? = null
        val recovery = Thread { result = other.recover(live, FaultyTarget(Fail.NONE)) }.apply { start() }
        val until = System.currentTimeMillis() + 10_000
        while (recovery.state != Thread.State.BLOCKED && System.currentTimeMillis() < until) Thread.sleep(5)
        assertEquals("the recovery waits for the save", Thread.State.BLOCKED, recovery.state)
        resume.countDown()
        save.join(10_000); recovery.join(10_000)
        assertEquals(null, saveError)
        assertEquals(SafeFileReplace.Recovery.GONE, result)
        assertArrayEquals(edited, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    /** A save of a file with an unfinished earlier save finishes that one first, then writes. */
    @Test fun anEarlierInterruptedSaveIsFinishedBeforeANewOne() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        safety().replace(FaultyTarget(Fail.NONE), replacement)
        assertArrayEquals(edited, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    /** If the earlier save cannot be finished (its backup is gone), the new save is refused and nothing is touched. */
    @Test fun aSaveIsRefusedWhileAnEarlierOneCannotBeFinished() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        folder.listFiles()!!.filter { it.name.endsWith(".bak") }.forEach { it.delete() }
        val broken = song.readBytes()
        assertThrows(SafeFileReplace.Unfinished::class.java) { safety().replace(FaultyTarget(Fail.NONE), replacement) }
        assertArrayEquals(broken, song.readBytes())
        // Once the person was told the file cannot be recovered, the marker goes and the file can be saved again.
        val lost = safety().pending().single()
        assertEquals(SafeFileReplace.Recovery.NO_BACKUP, safety().recover(lost, FaultyTarget(Fail.NONE)))
        assertTrue(safety().abandon(lost))
        safety().replace(FaultyTarget(Fail.NONE), replacement)
        assertArrayEquals(edited, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    /** The write fails and putting the file back fails too: marker and backup stay, and the next start fixes it. */
    @Test fun whenPuttingTheFileBackFailsTheBackupWaitsForRecovery() {
        var opens = 0
        val target = object : SafeFileReplace.Target by FaultyTarget(Fail.MIDDLE) {
            val faulty = FaultyTarget(Fail.MIDDLE)
            override fun open(): SafeFileReplace.Sink = if (opens++ == 0) faulty.open() else throw IOException("storage gone")
        }
        val failure = assertThrows(SafeFileReplace.NotRestored::class.java) { safety().replace(target, replacement) }
        assertTrue(failure.cause!!.suppressed.isNotEmpty())
        assertEquals("marker and backup are kept", 2, leftovers().size)
        val restart = safety()
        assertEquals(SafeFileReplace.Recovery.RESTORED, restart.recover(restart.pending().single(), FaultyTarget(Fail.NONE)))
        assertArrayEquals(original, song.readBytes())
        assertEquals(emptyList<String>(), leftovers())
    }

    /** A backup no marker names (the app died between copying and marking; the file was not touched) is deleted. */
    @Test fun orphanBackupsAreClearedAndNamedOnesKept() {
        assertThrows(ProcessDeath::class.java) { safety().replace(FaultyTarget(Fail.DEATH), replacement) }
        File(folder, "orphan.bak").writeBytes(original)
        assertEquals(1, safety().clearOrphans())
        assertEquals(2, leftovers().size)
        assertFalse("a backup with its marker is kept", leftovers().contains("orphan.bak"))
    }

    /**
     * Stone: the save cut off is finished by whatever starts first (Arka's channel or the player, no screen needed),
     * through the app's own safety folder; and while it cannot be finished, a new save of that file is refused.
     */
    @Test fun recoveryWithoutTheScreenPutsTheFileBackAndBlocksNewSavesUntilThen() {
        val io = com.zirakusa.stone.nativeapp.data.library.tags.MediaFileIo
        val real = io.safety(context)
        val target = io.target(context, android.net.Uri.fromFile(song))
        // A save the app died in: the marker and the backup are there, the file is half written.
        File(context.filesDir, "tag-safety").apply { deleteRecursively(); mkdirs() }
        val backup = File(context.filesDir, "tag-safety/cut.bak")
        val oldHash = SafeFileReplace.copyDurably(song.inputStream(), backup)
        File(context.filesDir, "tag-safety/cut.pending").writeText(org.json.JSONObject().put("key", target.key)
            .put("backup", backup.name).put("old", oldHash).put("new", "0".repeat(64)).toString())
        song.writeBytes(edited.copyOf(1000))
        val (restored, blocked) = io.recoverPending(context)
        assertEquals(1, restored)
        assertTrue(blocked.isEmpty())
        assertArrayEquals(original, song.readBytes())
        assertTrue(real.pending().isEmpty())

        // A marker whose backup is gone cannot be finished: the file is left alone and a new save is refused.
        File(context.filesDir, "tag-safety/lost.pending").writeText(org.json.JSONObject().put("key", target.key)
            .put("backup", "lost.bak").put("old", "1".repeat(64)).put("new", "2".repeat(64)).toString())
        song.writeBytes(edited.copyOf(2000))
        val refused = assertThrows(IOException::class.java) { real.replace(target, replacement) }
        assertEquals(SafeFileReplace.UNFINISHED, refused.message)
        assertArrayEquals(edited.copyOf(2000), song.readBytes())
        File(context.filesDir, "tag-safety").deleteRecursively()
    }
}
