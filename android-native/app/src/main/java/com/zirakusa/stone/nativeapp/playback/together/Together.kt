package com.zirakusa.stone.nativeapp.playback.together

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.zirakusa.stone.core.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * «Escuchar juntos»: varios teléfonos cercanos oyen la misma música a la vez, sin internet. Vive aparte de la pantalla para
 * que siga al salir de ella. Usar desde el hilo principal.
 */
internal object Together {
    private val mutable = MutableStateFlow(TogetherScreen())
    val screen = mutable.asStateFlow()
    /** La hoja está abierta (también la abre Arka). */
    var sheet by mutableStateOf(false)
    /** Lo que Arka pidió empezar: la hoja pide los permisos y sigue. */
    var wanted by mutableStateOf<TogetherPhase?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: TogetherSession? = null

    /** [host]: esta música para los demás; si no, busca a quien la ponga. Los permisos ya están dados. */
    fun start(context: Context, host: Boolean) {
        leave()
        val app = context.applicationContext
        val saved = prefs(app)
        mutable.value = TogetherScreen(adjustMs = saved.getInt(ADJUST, 0), side = saved.getInt(SIDE, 0))
        lateinit var mine: TogetherSession
        mine = TogetherSession(phoneName(app), scope, TogetherFiles(app), if (host) StoneHostPlayer() else null,
            if (host) null else MotorGuestPlayer(app) { mine.paused(it) }, { NearbyAir(app, it) }, mutable.value) { f ->
            // Un aviso tardío de un grupo anterior no toca al de ahora.
            if (session === mine) {
                val before = mutable.value.active
                mutable.update(f)
                if (mutable.value.active && !before) TogetherService.start(app)
                if (mutable.value.phase == TogetherPhase.OUT) session = null
            }
        }
        session = mine
        mine.begin()
    }

    /** Al abrir Stone: copias que quedaron si se cerró a mitad. Fuera del hilo principal. */
    fun sweep(context: Context) { if (session == null) TogetherFiles(context).sweep() }

    fun leave() { session?.finish(); session = null }
    fun door(open: Boolean) { session?.door(open) }
    fun join(who: TogetherFound) { session?.join(who) }
    fun letIn(id: String) { session?.letIn(id) }
    fun refuse(id: String) { session?.refuse(id) }
    fun allow(on: Boolean) { session?.allow(on) }
    fun offer(song: Song) { session?.offer(song) }
    fun pause(on: Boolean) { session?.pause(on) }
    fun problem(p: TogetherProblem?) = mutable.update { it.copy(problem = p) }

    /** Lo que un altavoz Bluetooth tarda de más; se recuerda. */
    fun adjust(context: Context, ms: Int) {
        val value = ms.coerceIn(-ADJUST_MAX, ADJUST_MAX)
        prefs(context).edit { putInt(ADJUST, value) }
        session?.adjust(value) ?: mutable.update { it.copy(adjustMs = value) }
    }
    fun side(context: Context, side: Int) {
        val value = side.coerceIn(0, 2)
        prefs(context).edit { putInt(SIDE, value) }
        session?.side(value) ?: mutable.update { it.copy(side = value) }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("stone-juntos", Context.MODE_PRIVATE)
    private fun phoneName(context: Context) = NearbyAir.tidy(
        runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull() ?: Build.MODEL.orEmpty())

    const val ADJUST_MAX = 300
    private const val ADJUST = "adjust-ms"
    private const val SIDE = "side"
}
