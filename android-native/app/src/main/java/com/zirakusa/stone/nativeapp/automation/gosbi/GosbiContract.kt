package com.zirakusa.stone.nativeapp.automation.gosbi

import android.os.Environment
import java.io.File

/** Paths for the shared Gosbi folder of Stone. */
object GosbiContract {
    const val APP = "stone"

    fun dir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "model/gosbi/$APP"
    )

    fun library(): File = File(dir(), "library.json")
    fun command(): File = File(dir(), "command.json")
    fun commandDone(): File = File(dir(), "command.done.json")
}
