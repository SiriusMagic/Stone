package com.zirakusa.stone.nativeapp.data.library.convert

/**
 * Puts a finished `part` file in place of `output` in a folder that can only delete and rename (a SAF folder), without
 * ever losing both: the old file is renamed aside first, put back if the new one cannot take its name, and deleted
 * only at the end. Pure, for the tests.
 */
internal object SafeSwap {
    interface Folder {
        fun delete(name: String): Boolean
        fun rename(name: String, to: String): Boolean
    }

    /** True when `part` now carries `output`'s name; false leaves `output` as it was (the part is removed). */
    fun replace(folder: Folder, output: String, part: String): Boolean {
        val aside = "$output.old"
        folder.delete(aside)                                          // a leftover of an earlier cut-off swap
        if (!folder.rename(output, aside)) { folder.delete(part); return false }   // the old one was not touched
        if (!folder.rename(part, output)) {
            folder.rename(aside, output)                              // the old one goes back under its name
            folder.delete(part)
            return false
        }
        folder.delete(aside)
        return true
    }
}
