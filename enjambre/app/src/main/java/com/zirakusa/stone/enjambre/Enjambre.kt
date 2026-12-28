package com.zirakusa.stone.enjambre

import android.app.Application
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Une el motor con la conexión, el altavoz y la pantalla. Todo pasa en el hilo principal, menos el altavoz. */
class Enjambre(app: Application) : AndroidViewModel(app), Aire {
    private val _pantalla = MutableStateFlow(Pantalla())
    val pantalla = _pantalla.asStateFlow()
    private val guarda = app.getSharedPreferences("enjambre", 0)
    private val nombre = Cerca.limpio(listOf(Build.MANUFACTURER.replaceFirstChar(Char::uppercase), Build.MODEL).distinct().joinToString(" "))
    /** Siempre hay uno: en el inicio, uno propio para que el pez ya nade. */
    @Volatile var motor = Motor.abre(true, nombre)
        private set
    private val sonido = Sonido(app) { motor }
    private var cerca: Cerca? = null
    private var anunciando = false
    private val manos = Handler(Looper.getMainLooper())
    private var vueltas = 0

    private val late = object : Runnable {
        override fun run() {
            bombea()
            if (vueltas++ % 5 == 0) mira()
            manos.postDelayed(this, 40)
        }
    }

    init {
        ajusta(guarda.getInt("ajuste", 0))
        manos.post(late)
    }

    /** Lleva a la radio lo que el motor quiere decir. */
    private fun bombea() {
        val salida = Motor.late(motor, Motor.ahora()) ?: return
        val c = cerca ?: return
        for (i in salida.indices step 2) c.manda(salida[i] as String, salida[i + 1] as ByteArray)
    }

    private fun mira() {
        val g = Grupo.lee(Motor.estado(motor)) ?: return
        if (g != _pantalla.value.grupo) _pantalla.update { it.copy(grupo = g) }
        // Sin capitán y ya en silencio: se acabó.
        if (_pantalla.value.fase == Fase.DENTRO && g.solo && !g.sonando) return sale(Fallo.SE_CORTO)
        // Mientras suena no se anuncia: la radio, tranquila.
        if (_pantalla.value.fase == Fase.CAPITAN) {
            val debe = !g.sonando && !g.afinando
            if (debe != anunciando) { anunciando = debe; if (debe) cerca?.anuncia(nombre) else cerca?.deja() }
        }
    }

    private fun empieza(capitan: Boolean, fase: Fase) {
        limpia()
        motor.let { viejo -> motor = Motor.abre(capitan, nombre); Motor.cierra(viejo) }
        cerca = Cerca(getApplication(), this)
        _pantalla.update { Pantalla(fase = fase, ajusteMs = it.ajusteMs, grupo = Grupo.lee(Motor.estado(motor)) ?: Grupo()) }
    }

    private fun limpia() { cerca?.apaga(); cerca = null; anunciando = false; sonido.para() }

    fun crea() { empieza(true, Fase.CAPITAN); sonido.empieza() }
    fun busca() { empieza(false, Fase.BUSCANDO); cerca?.busca() }
    fun elige(e: Encontrado) { _pantalla.update { it.copy(fase = Fase.ENTRANDO, encontrados = listOf(e), fallo = null) }; cerca?.entra(nombre, e.id) }
    /** Vuelve al inicio. [fallo] dice por qué, si no lo pidió la persona. */
    fun sale(fallo: Fallo? = null) { empieza(true, Fase.INICIO); cerca = null; _pantalla.update { it.copy(fallo = fallo) } }
    fun sinPermiso() = _pantalla.update { it.copy(fallo = Fallo.SIN_PERMISO) }

    /** La app dejó de verse: este teléfono sale de la mesa y no deja la radio encendida. */
    fun seVa() { if (_pantalla.value.fase != Fase.INICIO) sale() }

    fun responde(p: Peticion, si: Boolean) {
        _pantalla.update { it.copy(peticiones = it.peticiones - p) }
        if (si) cerca?.acepta(p.id) else cerca?.rechaza(p.id)
    }

    private fun ordena(que: Int, a: Int = 0, b: Int = 0) { Motor.ordena(motor, que, a, b, Motor.ahora()); bombea(); mira() }
    fun toca(si: Boolean) { ordena(if (si) Motor.TOCAR else Motor.PARAR); panel(!si) }
    fun cancion(c: Int) = ordena(Motor.CANCION, c)
    fun afina(si: Boolean) = ordena(Motor.AFINAR, if (si) 1 else 0)
    fun mueve(id: Int, pasos: Int) = ordena(Motor.MOVER, id, pasos)
    fun comida(x: Float, y: Float) { Motor.toca(motor, x, y, Motor.ahora()); bombea() }
    fun panel(si: Boolean) = _pantalla.update { it.copy(panel = si) }
    fun ajusta(ms: Int) {
        val v = ms.coerceIn(-AJUSTE_MAX, AJUSTE_MAX)
        sonido.ajusteUs = v * 1000L
        guarda.edit { putInt("ajuste", v) }
        _pantalla.update { it.copy(ajusteMs = v) }
    }

    // ---- El aire ----

    override fun aparece(quien: Encontrado) = _pantalla.update { p ->
        if (p.fase == Fase.BUSCANDO) p.copy(encontrados = p.encontrados.filter { it.id != quien.id } + quien) else p
    }
    override fun desaparece(id: String) = _pantalla.update { p ->
        if (p.fase == Fase.BUSCANDO) p.copy(encontrados = p.encontrados.filter { it.id != id }) else p
    }
    override fun pide(p: Peticion) {
        _pantalla.update { s -> s.copy(peticiones = (s.peticiones.filter { it.id != p.id } + p).takeLast(8)) }
        // Quien entra ya eligió: solo enseña el código. Decide el capitán.
        if (_pantalla.value.fase == Fase.ENTRANDO) cerca?.acepta(p.id)
    }
    override fun conectado(id: String) {
        Motor.conexion(motor, id, true, Motor.ahora())
        _pantalla.update { it.copy(fallo = null) }
        if (_pantalla.value.fase == Fase.ENTRANDO) { _pantalla.update { it.copy(fase = Fase.DENTRO, encontrados = emptyList(), peticiones = emptyList()) }; sonido.empieza() }
        bombea()
    }
    override fun fuera(id: String) {
        Motor.conexion(motor, id, false, Motor.ahora())
        _pantalla.update { s -> s.copy(peticiones = s.peticiones.filter { it.id != id }) }
        bombea(); mira()
        when (_pantalla.value.fase) {
            Fase.ENTRANDO -> sale(Fallo.NO_ENTRO)
            // Dentro, el motor sigue solo si ya sonaba; si no, [mira] ya nos sacó.
            else -> Unit
        }
    }
    override fun llega(id: String, bytes: ByteArray) { Motor.llega(motor, id, bytes, Motor.ahora()); bombea() }
    override fun falla() { if (_pantalla.value.fase == Fase.BUSCANDO) sale(Fallo.SIN_RADIO) else _pantalla.update { it.copy(fallo = Fallo.SIN_RADIO) } }

    override fun onCleared() { manos.removeCallbacks(late); limpia(); Motor.cierra(motor) }

    companion object { const val AJUSTE_MAX = 300 }
}
