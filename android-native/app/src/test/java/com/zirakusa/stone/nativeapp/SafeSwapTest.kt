package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.convert.SafeSwap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Completing a converted `.mmpt2`: whatever fails, the folder keeps one good file under the song's name. */
class SafeSwapTest {
    /** A folder of name → content whose renames can be made to fail. */
    private class Folder(vararg files: Pair<String, String>) : SafeSwap.Folder {
        val files = linkedMapOf(*files)
        var failRename: (String, String) -> Boolean = { _, _ -> false }
        override fun delete(name: String): Boolean { files.remove(name); return true }
        override fun rename(name: String, to: String): Boolean {
            if (failRename(name, to) || name !in files || to in files) return false
            files[to] = files.remove(name)!!
            return true
        }
    }

    @Test fun theNewFileTakesTheNameAndTheOldOneGoesAtTheEnd() {
        val folder = Folder("song.mmpt2" to "old", "song.mmpt2.part" to "new")
        assertTrue(SafeSwap.replace(folder, "song.mmpt2", "song.mmpt2.part"))
        assertEquals(mapOf("song.mmpt2" to "new"), folder.files)
    }

    @Test fun ifTheNewFileCannotTakeTheNameTheOldOneComesBack() {
        val folder = Folder("song.mmpt2" to "old", "song.mmpt2.part" to "new")
        folder.failRename = { from, _ -> from == "song.mmpt2.part" }
        assertFalse(SafeSwap.replace(folder, "song.mmpt2", "song.mmpt2.part"))
        assertEquals(mapOf("song.mmpt2" to "old"), folder.files)
    }

    @Test fun ifTheOldFileCannotMoveAsideNothingIsTouched() {
        val folder = Folder("song.mmpt2" to "old", "song.mmpt2.part" to "new")
        folder.failRename = { from, _ -> from == "song.mmpt2" }
        assertFalse(SafeSwap.replace(folder, "song.mmpt2", "song.mmpt2.part"))
        assertEquals(mapOf("song.mmpt2" to "old"), folder.files)
    }

    @Test fun aLeftoverOfAnEarlierCutOffSwapIsCleared() {
        val folder = Folder("song.mmpt2" to "old", "song.mmpt2.old" to "older", "song.mmpt2.part" to "new")
        assertTrue(SafeSwap.replace(folder, "song.mmpt2", "song.mmpt2.part"))
        assertEquals(mapOf("song.mmpt2" to "new"), folder.files)
    }
}
