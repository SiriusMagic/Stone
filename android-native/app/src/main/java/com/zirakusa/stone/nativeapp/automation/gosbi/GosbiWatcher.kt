package com.zirakusa.stone.nativeapp.automation.gosbi

import android.os.FileObserver
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.automation.actions.AutomationHost
import org.json.JSONObject
import java.io.File

/**
 * Watches Downloads/gosbi/stone/ for command.json written by the hub.
 * On each new command, executes it via AutomationHost and writes command.done.json
 * so the hub knows it was processed (idempotency marker).
 */
class GosbiWatcher(private val host: AutomationHost) {

    private var observer: FileObserver? = null

    fun start() {
        val dir = GosbiContract.dir()
        if (!dir.exists()) dir.mkdirs()
        @Suppress("DEPRECATION")
        observer = object : FileObserver(dir.absolutePath, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path == "command.json") handleCommand()
            }
        }
        observer?.startWatching()
    }

    fun stop() {
        observer?.stopWatching()
        observer = null
    }

    private fun handleCommand() {
        val file = GosbiContract.command()
        val json = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return

        val id = json.optString("id")
        val doneFile = GosbiContract.commandDone()
        if (id.isNotEmpty() && doneFile.exists()) {
            val doneId = runCatching { JSONObject(doneFile.readText()).optString("id") }.getOrNull()
            if (doneId == id) return  // already handled
        }

        val action = json.optString("action")
        val result = when (action) {
            "play" -> {
                val songId = json.optString("song_id")
                val query = json.optString("query")
                val songs = host.songs
                val target: Song? = when {
                    songId.isNotEmpty() -> songs.find { it.id == songId }
                    query.isNotEmpty() -> songs.find { it.matches(query) }
                    else -> null
                }
                if (target != null) {
                    host.play(target, songs)
                    "ok"
                } else "not_found"
            }
            "pause", "toggle" -> { host.toggle(); "ok" }
            "next" -> { host.next(); "ok" }
            "previous" -> { host.previous(); "ok" }
            else -> "unknown_action"
        }

        val done = JSONObject().apply {
            if (id.isNotEmpty()) put("id", id)
            put("result", result)
        }
        val part = File(GosbiContract.dir(), "command.done.json.part")
        part.writeText(done.toString())
        part.renameTo(doneFile)
    }
}
