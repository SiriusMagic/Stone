package com.zirakusa.stone.enjambre

import org.json.JSONObject

/** Un teléfono de la mesa; [partes] son los bits de lo que toca. */
data class Telefono(val id: Int, val nombre: String, val partes: Int)

/** Lo que dice el motor del grupo. [lugar] es el sitio de este teléfono (-1: aún ninguno) y [margenUs], cuánto podría fallar su hora. */
data class Grupo(val capitan: Boolean = true, val solo: Boolean = false, val sonando: Boolean = false, val afinando: Boolean = false,
    val cancion: Int = 0, val lugar: Int = -1, val margenUs: Long = -1, val telefonos: List<Telefono> = emptyList()) {
    companion object {
        fun lee(json: String?): Grupo? = json?.let {
            val o = JSONObject(it)
            val t = o.getJSONArray("telefonos")
            Grupo(o.getBoolean("capitan"), o.getBoolean("solo"), o.getBoolean("sonando"), o.getBoolean("afinando"),
                o.getInt("cancion"), o.getInt("lugar"), o.getLong("margen"),
                (0 until t.length()).map { i -> t.getJSONObject(i).run { Telefono(getInt("id"), getString("nombre"), getInt("partes")) } })
        }
    }
}

/** Dónde está la persona. */
enum class Fase { INICIO, CAPITAN, BUSCANDO, ENTRANDO, DENTRO }
/** Lo que no salió bien, en palabras de la pantalla. */
enum class Fallo { SIN_PERMISO, SIN_RADIO, NO_ENTRO, SE_CORTO }
data class Encontrado(val id: String, val nombre: String)
/** Alguien quiere entrar (o yo en el suyo): el código tiene que ser el mismo en las dos pantallas. */
data class Peticion(val id: String, val nombre: String, val codigo: String)

data class Pantalla(val fase: Fase = Fase.INICIO, val grupo: Grupo = Grupo(), val encontrados: List<Encontrado> = emptyList(),
    val peticiones: List<Peticion> = emptyList(), val fallo: Fallo? = null, val ajusteMs: Int = 0, val panel: Boolean = true)

/** Los permisos que pide Nearby Connections en cada Android. */
fun permisos(sdk: Int): List<String> {
    val bluetooth = listOf("SCAN", "ADVERTISE", "CONNECT").map { "android.permission.BLUETOOTH_$it" }
    val ubicacion = "android.permission.ACCESS_FINE_LOCATION"
    return when {
        sdk >= 33 -> bluetooth + "android.permission.NEARBY_WIFI_DEVICES"
        sdk >= 31 -> bluetooth + ubicacion + "android.permission.ACCESS_COARSE_LOCATION"
        else -> listOf(ubicacion)
    }
}

/**
 * Cuándo saldrá por el altavoz cada muestra, según lo que cuenta Android de vez en cuando («la muestra tal salió a tal
 * hora»). Una lectura suelta baila; aquí se suavizan y solo se salta si de verdad cambió algo (otro altavoz, un corte).
 */
class HoraDeSalida(private val ritmo: Int) {
    private var cero = Double.NaN // ns en los que salió la muestra 0

    fun lee(muestra: Long, nanos: Long) {
        val c = nanos - muestra * 1e9 / ritmo
        cero = if (cero.isNaN() || kotlin.math.abs(c - cero) > 20e6) c else cero + (c - cero) * 0.08
    }
    val lista get() = !cero.isNaN()
    /** Hora (µs) en la que saldrá la muestra [muestra]. */
    fun de(muestra: Long): Long = ((cero + muestra * 1e9 / ritmo) / 1000).toLong()
}
