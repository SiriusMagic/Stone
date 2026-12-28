package com.zirakusa.stone.enjambre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El motor de verdad (compilado para este ordenador) a través del mismo puente que usa la app. */
class MotorTest {
    private class Tel(val nombre: String, capitan: Boolean) { val n = Motor.abre(capitan, nombre); val g get() = Grupo.lee(Motor.estado(n))!! }

    /** Lleva los mensajes de un lado a otro hasta que nadie tiene nada nuevo que decir, durante [ms]. */
    private fun corre(tels: List<Tel>, desde: Long, ms: Int): Long {
        var t = desde
        repeat(ms / 10) {
            t += 10_000
            for (de in tels) Motor.late(de.n, t)?.toList()?.chunked(2)?.forEach { (a, b) ->
                tels.firstOrNull { it.nombre == a }?.let { Motor.llega(it.n, de.nombre, b as ByteArray, t) }
            }
        }
        return t
    }

    private fun mesa(): Triple<Tel, List<Tel>, Long> {
        val c = Tel("Capitán \"1\" \\", true)
        val otros = listOf(Tel("Dos", false), Tel("Tres ñ📱", false))
        otros.forEach { Motor.conexion(c.n, it.nombre, true, 0); Motor.conexion(it.n, c.nombre, true, 0) }
        return Triple(c, otros, corre(listOf(c) + otros, 1_000_000, 3000))
    }

    @Test fun `tres telefonos forman la mesa y se reparten la musica`() {
        val (c, otros, t) = mesa()
        val todos = listOf(c) + otros
        todos.forEach { x -> assertEquals(listOf("Capitán \"1\" \\", "Dos", "Tres ñ📱"), x.g.telefonos.map { it.nombre }) }
        assertEquals(listOf(0, 1, 2), todos.map { it.g.lugar })
        val reparto: Int = c.g.telefonos.fold(0) { m, x -> m or x.partes }
        assertEquals(31, reparto)
        assertTrue(otros.all { it.g.margenUs in 0L..20_000L })
        Motor.ordena(c.n, Motor.CANCION, 1, 0, t)
        Motor.ordena(c.n, Motor.TOCAR, 0, 0, t)
        val t2 = corre(todos, t, 25_000)
        assertTrue(todos.all { it.g.sonando && it.g.cancion == 1 })
        // Los tres suenan, y ninguno se sale de escala.
        val pcm = ShortArray(480)
        for (x in todos) {
            var pico = 0
            repeat(200) { i -> Motor.suena(x.n, t2 + i * 10_000L, 48_000, pcm); pico = maxOf(pico, pcm.maxOf { kotlin.math.abs(it.toInt()) }) }
            assertTrue("$pico", pico in 1500..32_100)
        }
        Motor.conexion(c.n, "Dos", false, t2)
        corre(todos, t2, 1000)
        assertEquals(2, otros[1].g.telefonos.size)
        todos.forEach { Motor.cierra(it.n) }
    }

    @Test fun `lo que se pinta mide lo que la pantalla espera`() {
        val (c, otros, t) = mesa()
        Motor.toca(otros[0].n, 0.5f, 0.5f, t)
        val t2 = corre(listOf(c) + otros, t, 400)
        val v = Motor.cuadro(c.n, t2)!!
        assertEquals(1f, v[0])
        assertEquals(1 + 3 + Motor.PARTES + Motor.LOMO * 2 + Motor.CHICOS * 5, v.size)
        (listOf(c) + otros).forEach { Motor.cierra(it.n) }
    }

    @Test fun `un motor cerrado o inventado no hace nada`() {
        val n = Motor.abre(true, "x")
        Motor.cierra(n); Motor.cierra(n)
        for (malo in longArrayOf(n, 0, -7, Long.MAX_VALUE)) {
            assertNull(Motor.estado(malo)); assertNull(Motor.cuadro(malo, 0)); assertNull(Motor.late(malo, 0))
            assertEquals(0.0, Motor.suena(malo, 0, 48_000, ShortArray(10)), 0.0)
            Motor.llega(malo, "a", ByteArray(5000), 0); Motor.ordena(malo, 99, -1, 0, 0); Motor.toca(malo, Float.NaN, 0f, 0)
        }
    }

    @Test fun `la hora de salida se suaviza y sigue los cambios de altavoz`() {
        val h = HoraDeSalida(48_000)
        assertTrue(!h.lista)
        val azar = java.util.Random(3)
        for (i in 1..100) h.lee(i * 4800L, 5_000_000_000 + i * 100_000_000L + azar.nextInt(2_000_000) - 1_000_000)
        assertEquals(5_000_000 + 20_000_000.0, h.de(960_000).toDouble(), 500.0)
        h.lee(960_000, 5_000_000_000 + 20_000_000_000 + 150_000_000) // de pronto, 150 ms más tarde: unos auriculares
        assertEquals(25_150_000.0, h.de(960_000).toDouble(), 1.0)
    }

    @Test fun `los permisos son los de cada Android y nunca internet ni microfono`() {
        assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION"), permisos(30))
        assertTrue(permisos(31).any { it.endsWith("FINE_LOCATION") })
        assertTrue(permisos(34).none { "LOCATION" in it })
        for (s in 26..36) assertTrue(permisos(s).none { "INTERNET" in it || "RECORD_AUDIO" in it })
    }

    @Test fun `el nombre de otro telefono llega limpio`() {
        assertEquals("ab", Cerca.limpio("\u202Ea\nb "))
        assertEquals("?", Cerca.limpio("\u200B"))
        assertEquals(32, Cerca.limpio("x".repeat(500)).length)
    }
}
