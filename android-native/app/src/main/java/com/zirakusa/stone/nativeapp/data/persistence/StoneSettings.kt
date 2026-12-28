package com.zirakusa.stone.nativeapp.data.persistence

import com.zirakusa.stone.nativeapp.ui.theme.StoneThemeSpec
import android.content.Context
import org.json.JSONArray
import com.zirakusa.stone.core.LandscapeLayoutMode
import com.zirakusa.stone.core.ScanFilter

data class StoneSettings(
    val theme: String = "dark",
    val language: String = "es",
    val playWithOthers: Boolean = false,
    val gapless: Boolean = true,
    val crossfade: Boolean = false,
    val crossfadeSeconds: Int = 5,
    /** «Igualar el volumen» entre canciones. */
    val volumeLeveling: Boolean = false,
    val notifyNewFiles: Boolean = false,
    val pushNotifications: Boolean = false,
    /** Last custom duration chosen in the sleep timer (minutes). */
    val sleepMinutes: Int = 0,
    val sleepFinishTrack: Boolean = false,
    val sleepFadeOut: Boolean = true,
    val audioMode: String = "balanced",
    val autoRescan: Boolean = true,
    /** Con [autoRescan]: escanear solo la primera vez que se abre Stone en cada arranque de la app. */
    val scanOnceOnLaunch: Boolean = false,
    /** Index every song/video on the device through MediaStore (needs media permission). */
    val deviceScan: Boolean = true,
    val hardwareAcceleration: String = "automatic",
    val musicReminders: Boolean = false,
    val landscapeLayoutMode: LandscapeLayoutMode = LandscapeLayoutMode.ALWAYS,
    val videoScale: String = "auto",
    val videoLibraryLayout: String = "grid",
    /** One global policy for every Stone screen and player window. */
    val immersiveEnabled: Boolean = true,
    val shakeToReport: Boolean = true,
    /** Ajustes › Escanear: songs shorter than this (seconds) or smaller than [scanMinKb] are hidden; 0 = off. */
    val scanMinSeconds: Int = 0,
    val scanMinKb: Int = 0,
) {
    val scanFilter: ScanFilter get() = ScanFilter(scanMinSeconds * 1000L, scanMinKb * 1000L)
}

class StoneSettingsStore(context: Context) {
    private val appContext = context.applicationContext ?: context
    private val db = StoneDatabase.get(context)
    fun read() = StoneSettings(
        theme = db.setting("theme", "dark").takeIf { it in StoneThemeSpec.keys } ?: "dark",
        language = StoneLanguages.normalize(db.setting("language", StoneLanguages.deviceDefault())) ?: "es",
        playWithOthers = db.setting("playWithOthers", "false").toBoolean(),
        gapless = db.setting("gapless", "true").toBoolean(),
        crossfade = db.setting("crossfade", "false").toBoolean(),
        crossfadeSeconds = db.setting("crossfadeSeconds", "5").toIntOrNull()?.coerceIn(0, 12) ?: 5,
        volumeLeveling = db.setting("volumeLeveling", "false").toBoolean(),
        notifyNewFiles = db.setting("notifyNewFiles", "false").toBoolean(),
        pushNotifications = db.setting("pushNotifications", "false").toBoolean(),
        sleepMinutes = db.setting("sleepMinutes", "0").toIntOrNull()?.coerceAtLeast(0) ?: 0,
        sleepFinishTrack = db.setting("sleepFinishTrack", "false").toBoolean(),
        sleepFadeOut = db.setting("sleepFadeOut", "true").toBoolean(),
        audioMode = db.setting("audioMode", "balanced")
            .takeIf { it in setOf("battery", "balanced", "hifi", "sleepy", "custom") } ?: "balanced",
        autoRescan = db.setting("autoRescan", "true").toBoolean(),
        scanOnceOnLaunch = db.setting("scanOnceOnLaunch", "false").toBoolean(),
        deviceScan = db.setting("deviceScan", "true").toBoolean(),
        hardwareAcceleration = db.setting("hardwareAcceleration", "automatic")
            .takeIf { it in setOf("automatic", "disabled", "decoding", "full", "adaptive") } ?: "automatic",
        musicReminders = db.setting("musicReminders", "false").toBoolean(),
        landscapeLayoutMode = LandscapeLayoutMode.fromKey(db.setting("landscapeLayoutMode", "always")),
        videoScale = db.setting("videoScale", "auto")
            .takeIf { it in setOf("auto", "fit", "zoom", "fill") } ?: "auto",
        videoLibraryLayout = db.setting("videoLibraryLayout", "grid")
            .takeIf { it in setOf("grid", "list", "compact") } ?: "grid",
        immersiveEnabled = db.setting("immersiveMode", legacyImmersiveDefault(db)).toBoolean(),
        shakeToReport = db.setting("shakeToReport", "true").toBoolean(),
        scanMinSeconds = db.setting("scanMinSeconds", "0").toIntOrNull()?.coerceIn(0, ScanFilter.MAX_SECONDS) ?: 0,
        scanMinKb = db.setting("scanMinKb", "0").toIntOrNull()?.coerceIn(0, ScanFilter.MAX_KB) ?: 0,
    )
    fun setScanFilter(seconds: Int, kb: Int) {
        db.setSetting("scanMinSeconds", seconds.coerceIn(0, ScanFilter.MAX_SECONDS).toString())
        db.setSetting("scanMinKb", kb.coerceIn(0, ScanFilter.MAX_KB).toString())
    }
    fun setTheme(value: String) = db.setSetting("theme", value.takeIf { it in StoneThemeSpec.keys } ?: "dark")
    fun setLandscapeLayoutMode(value: LandscapeLayoutMode) = db.setSetting("landscapeLayoutMode", value.key)
    /** Saved, and on Android 13+ also told to the system so its «Idioma de la app» screen shows the same. */
    fun setLanguage(value: String) {
        val code = StoneLanguages.normalize(value) ?: "es"
        db.setSetting("language", code)
        StoneLanguages.tellSystem(appContext, code)
    }

    /** Android 13+: a language picked in the system's «Idioma de la app» screen wins over the saved one. */
    fun adoptSystemLanguage() {
        val picked = StoneLanguages.fromSystem(appContext) ?: return
        if (picked != db.setting("language", "")) db.setSetting("language", picked)
    }
    fun setBoolean(key: String, value: Boolean) = db.setSetting(key, value.toString())
    /** Free-form setting (notification times, delivery mode…). */
    fun text(key: String, fallback: String) = db.setting(key, fallback)
    fun setText(key: String, value: String) = db.setSetting(key, value)
    /** Personalizado values (colours, sizes, images, name, custom audio level). */
    fun look(key: String, fallback: String) = db.setting("look.$key", fallback)
    fun setLook(key: String, value: String) = db.setSetting("look.$key", value)
    fun setCrossfadeSeconds(value: Int) = db.setSetting("crossfadeSeconds", value.coerceIn(0, 12).toString())
    fun setSleepMinutes(value: Int) = db.setSetting("sleepMinutes", value.coerceAtLeast(0).toString())
    fun setAudioMode(value: String) = db.setSetting("audioMode",
        value.takeIf { it in setOf("battery", "balanced", "hifi", "sleepy", "custom") } ?: "balanced")
    fun setHardwareAcceleration(value: String) = db.setSetting("hardwareAcceleration",
        value.takeIf { it in setOf("automatic", "disabled", "decoding", "full", "adaptive") } ?: "automatic")
    fun setVideoScale(value: String) = db.setSetting("videoScale",
        value.takeIf { it in setOf("auto", "fit", "zoom", "fill") } ?: "auto")
    fun setVideoLibraryLayout(value: String) = db.setSetting("videoLibraryLayout",
        value.takeIf { it in setOf("grid", "list", "compact") } ?: "grid")
    fun setDeviceScan(value: Boolean) = db.setSetting("deviceScan", value.toString())
    fun setAutoRescan(value: Boolean) = db.setSetting("autoRescan", value.toString())
    /** Ajustes › Convertidor: carpeta de origen y de destino (`content://` de árbol SAF), o vacío. */
    fun convertSource() = db.setting("convertSource", "")
    fun setConvertSource(uri: String) = db.setSetting("convertSource", uri)
    fun convertDestination() = db.setting("convertDestination", "")
    fun setConvertDestination(uri: String) = db.setSetting("convertDestination", uri)
    /** «Convertir sin prisa»: una canción a la vez, con prioridad baja y pausas (apagado de fábrica). */
    fun convertSlow() = db.setting("convertSlow", "false").toBoolean()
    fun setConvertSlow(value: Boolean) = db.setSetting("convertSlow", value.toString())
    /** True once Stone asked for the media permission on first launch. */
    fun onboardingDone() = db.setting("onboardingDone", "false").toBoolean()
    fun setOnboardingDone() = db.setSetting("onboardingDone", "true")
    fun mediaPermissionAsked() = db.setting("mediaPermissionAsked", "false").toBoolean()
    fun setMediaPermissionAsked() = db.setSetting("mediaPermissionAsked", "true")
    fun setImmersiveEnabled(value: Boolean) = db.setSetting("immersiveMode", value.toString())
    fun setShakeToReport(value: Boolean) = db.setSetting("shakeToReport", value.toString())
    fun videoControlVisible(key: String, fallback: Boolean = true) =
        db.setting("video.control.$key", fallback.toString()).toBoolean()
    fun setVideoControlVisible(key: String, value: Boolean) =
        db.setSetting("video.control.$key", value.toString())
    fun videoControlOrder(defaults: List<String>): List<String> {
        val saved = runCatching { JSONArray(db.setting("video.control.order", "[]")).let { array ->
            List(array.length()) { array.getString(it) }
        } }.getOrDefault(emptyList())
        return (saved + defaults).distinct().filter { it in defaults }
    }
    fun setVideoControlOrder(order: List<String>) =
        db.setSetting("video.control.order", JSONArray(order.distinct()).toString())
    fun lastVideoPreviewId() = db.setting("video.lastPreviewId", "")
    fun setLastVideoPreviewId(id: String) = db.setSetting("video.lastPreviewId", id)

    private fun legacyImmersiveDefault(database: StoneDatabase): String {
        // Migrate the two retired switches without changing a user's previous
        // choice. New installs keep the former player default (enabled).
        val players = database.setting("immersivePlayers", "true").toBoolean()
        val library = database.setting("immersiveLibrary", "false").toBoolean()
        return (players || library).toString()
    }
}
