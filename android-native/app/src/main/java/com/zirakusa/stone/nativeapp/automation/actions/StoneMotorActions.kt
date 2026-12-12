package com.zirakusa.stone.nativeapp.automation.actions

import com.zirakusa.stone.nativeapp.automation.ipc.HubIpc
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionService
import com.zirakusa.stone.nativeapp.data.library.convert.LibraryConverter
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.feature.motor.folderLabel
import com.zirakusa.stone.nativeapp.motor.MotorNative
import com.zirakusa.stone.core.MotorStatus
import org.json.JSONObject

/**
 * El motor Rust: estado de la conversión de la biblioteca a `.mpt4`, convertir lo que falta y pausar.
 * Elegir la carpeta de destino no tiene herramienta a propósito: necesita el selector de Android y el permiso de
 * la persona.
 */
internal object StoneMotorActions {
    private val qualities = listOf("cinema", "balanced", "eco")

    private fun context() = HubIpc.appContext ?: throw ActionException("Stone is not open.", "NOT_READY")

    fun all(): List<StoneAction> = listOf(
        StoneAction("library.motor_status", "Stone's Rust engine: destination folder, quality (cinema = lossless, " +
            "balanced, eco = mono) and progress of converting the music library to .mpt4.", ActionRisk.READ) {
            val store = StoneSettingsStore(context())
            val state = LibraryConverter.state.value
            val folder = store.motorFolder()
            JSONObject().put("engineLoaded", MotorNative.available)
                .put("folder", if (folder.isEmpty()) JSONObject.NULL else folderLabel(folder))
                .put("quality", qualities[store.motorQuality()])
                .put("phase", state.phase.name.lowercase()).put("done", state.done).put("total", state.total)
                .put("failed", state.failed).put("converted", state.converted)
                .put("progressPercent", MotorStatus.percent(state.progress)).put("current", state.title)
                .put("status", MotorStatus.of(state.phase.name, state.failed,
                    if (state.updatedAt == 0L) 0 else System.nanoTime() / 1_000_000 - state.updatedAt, state.empty).name.lowercase())
                .put("seen", state.seen).put("unsupported", state.unsupportedCount).put("unreadable", state.unreadable)
                .put("error", state.error.ifEmpty { JSONObject.NULL })
                .put("problems", org.json.JSONArray(state.problems.map {
                    JSONObject().put("title", it.title).put("reason", it.reason) }))
        },
        StoneAction("library.motor_convert", "Convert to the engine every song that is not converted yet " +
            "(new or changed). Runs in the background; follow it with library_motor_status.", ActionRisk.REVERSIBLE) {
            val context = context()
            if (StoneSettingsStore(context).motorFolder().isEmpty()) throw ActionException(
                "No destination folder yet.", "NOT_FOUND", "The person chooses it on the phone: Ajustes › Carpeta de destino.")
            if (LibraryConverter.state.value.running) return@StoneAction JSONObject().put("ok", true).put("message", "Already converting")
            ConversionService.start(context)
            JSONObject().put("ok", true).put("message", "Conversion started")
        },
        StoneAction("library.motor_load", "Load the songs already converted to .mpt4 in the destination folder into " +
            "Stone's library, so they play with the engine even if the original file is gone. Songs whose original " +
            "is already in the library are not repeated.", ActionRisk.REVERSIBLE) {
            val context = context()
            if (StoneSettingsStore(context).motorFolder().isEmpty()) throw ActionException(
                "No destination folder yet.", "NOT_FOUND", "The person chooses it on the phone: Ajustes › Carpeta de destino.")
            val known = com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository(context).cached().songs.map { it.uri }
            val result = com.zirakusa.stone.nativeapp.data.library.convert.MotorSongs(context).load(known)
            when (result.error) {
                "" -> JSONObject().put("ok", true).put("songs", result.songs)
                    .put("alreadyInLibrary", result.alreadyInLibrary).put("missingFiles", result.missing)
                "empty" -> throw ActionException("The destination folder has no converted music yet.", "NOT_FOUND",
                    "Run library_motor_convert first.")
                else -> throw ActionException("Could not read the destination folder: ${result.error}", "ACTION_FAILED")
            }
        },
        StoneAction("library.motor_pause", "Pause the conversion to the engine; library_motor_convert continues it later.",
            ActionRisk.REVERSIBLE) {
            val running = LibraryConverter.state.value.running
            if (running) ConversionService.pause(context())
            JSONObject().put("ok", true).put("message", if (running) "Paused" else "Nothing was converting")
        },
    )
}
