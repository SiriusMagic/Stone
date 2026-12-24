package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.persistence.SafeDocumentWrite
import com.zirakusa.stone.nativeapp.data.persistence.SafeDocumentWrite.Outcome
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

/** «Guardar copia» over a file that already holds an older copy never loses that copy silently. */
class SafeDocumentWriteTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A document whose writes can fail after some bytes (truncating first, like "wt"). */
    private class Document(var content: ByteArray) {
        var failures = 0
        fun output(): OutputStream {
            content = ByteArray(0)
            val failNow = failures-- > 0
            return object : ByteArrayOutputStream() {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    super.write(b, off, minOf(len, 3)); content = toByteArray()
                    if (failNow) throw IOException("disk full")
                    super.write(b, off + minOf(len, 3), len - minOf(len, 3)); content = toByteArray()
                }
            }
        }
    }

    private fun save(doc: Document) =
        SafeDocumentWrite.write("new copy".toByteArray(), tmp.root, { doc.content.inputStream() }, doc::output)

    @Test fun aGoodWriteReplacesTheOldCopy() {
        val doc = Document("old copy".toByteArray())
        assertEquals(Outcome.WRITTEN, save(doc))
        assertArrayEquals("new copy".toByteArray(), doc.content)
        assertEquals("nothing left in the cache", 0, tmp.root.listFiles()!!.size)
    }

    @Test fun aFailedWriteGivesTheOldCopyBack() {
        val doc = Document("old copy".toByteArray()).apply { failures = 1 }
        assertEquals(Outcome.FAILED_OLD_KEPT, save(doc))
        assertArrayEquals("old copy".toByteArray(), doc.content)
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    @Test fun whenEvenTheOldCopyCannotGoBackItSaysSo() {
        val doc = Document("old copy".toByteArray()).apply { failures = 2 }
        assertEquals(Outcome.FAILED_OLD_LOST, save(doc))
    }

    @Test fun aNewOrEmptyDocumentHadNothingToLose() {
        val doc = Document(ByteArray(0)).apply { failures = 1 }
        assertEquals(Outcome.FAILED_WAS_EMPTY, save(doc))
    }

    /** A document that exists but cannot be read is not called empty: a failure says its old content is unknown. */
    @Test fun anUnreadableDocumentIsNeverCalledEmpty() {
        listOf<() -> java.io.InputStream?>({ throw SecurityException("no read access") }, { null }).forEach { read ->
            val failing = Document("old copy".toByteArray()).apply { failures = 1 }
            assertEquals(Outcome.FAILED_OLD_UNKNOWN,
                SafeDocumentWrite.write("new copy".toByteArray(), tmp.root, read, failing::output))
            val fine = Document("old copy".toByteArray())
            assertEquals(Outcome.WRITTEN, SafeDocumentWrite.write("new copy".toByteArray(), tmp.root, read, fine::output))
            assertArrayEquals("new copy".toByteArray(), fine.content)
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    /** A document bigger than the largest copy Stone accepts is not touched at all. */
    @Test fun aTooBigDocumentIsLeftAlone() {
        var left = SafeDocumentWrite.MAX_BYTES + 1
        val huge = object : java.io.InputStream() {
            override fun read() = if (left-- > 0) 1 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len.toLong(), left).toInt(); left -= n; return n
            }
        }
        var opened = false
        assertEquals(Outcome.TOO_LARGE, SafeDocumentWrite.write("new copy".toByteArray(), tmp.root, { huge },
            { opened = true; ByteArrayOutputStream() }))
        assertEquals("never opened for writing", false, opened)
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
