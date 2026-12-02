package com.zirakusa.stone.nativeapp

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Stone has no floating window: going home or back from the player must close cleanly, never
 * shrink the video into a corner. Since 1.7.31 nothing may declare or start picture-in-picture.
 */
class NoPictureInPictureTest {
    private val main = File("src/main")

    @Test fun theManifestDoesNotAllowPictureInPicture() {
        assertFalse(File(main, "AndroidManifest.xml").readText().contains("supportsPictureInPicture"))
    }

    @Test fun noCodeEntersPictureInPicture() {
        val offenders = main.walkTopDown().filter { it.extension == "kt" }
            .filter { file -> listOf("PictureInPicture", "setAutoEnterEnabled").any { it in file.readText() } }
            .map { it.name }.toList()
        assertFalse("Picture-in-picture is back in $offenders", offenders.isNotEmpty())
    }
}
