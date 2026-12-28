package com.zirakusa.stone.enjambre

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** Un color por instrumento: melodía, bajo, arpa, ritmo y cuerdas. */
val COLORES = listOf(Color(0xFFFFC46B), Color(0xFF6C8CFF), Color(0xFF5FE3C0), Color(0xFFFF6F91), Color(0xFFC792FF))
private val AGUA = Brush.verticalGradient(listOf(Color(0xFF0E6F8C), Color(0xFF0A3F5C), Color(0xFF04141F)))
private val NARANJA = Color(0xFFFF8A3C); private val CREMA = Color(0xFFFFE8CC); private val BRASA = Color(0xFFE8562A)

/** El trozo de agua de este teléfono. Todo lo que se mueve sale de [Motor.cuadro]; aquí solo se pinta. */
@Composable
fun Tanque(motor: () -> Long, onComida: (Float, Float) -> Unit, modifier: Modifier = Modifier) {
    var hora by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { hora = it } }
    val lienzo = remember { Pez() }
    Canvas(modifier.pointerInput(Unit) { detectTapGestures { onComida(it.x / size.width, it.y / size.height) } }) {
        val t = hora / 1000
        drawRect(AGUA)
        burbujas(hora / 1e9)
        Motor.cuadro(motor(), t)?.takeIf { it.isNotEmpty() }?.let { lienzo.pinta(this, it) }
    }
}

private fun DrawScope.burbujas(t: Double) {
    for (i in 0 until 14) {
        val v = (t * (0.028 + 0.004 * (i % 5)) + i * 0.137) % 1.0
        val x = ((i * 0.618) % 1.0 + 0.015 * sin(t * 1.3 + i)) * size.width
        drawCircle(Color.White.copy(alpha = 0.10f), (2 + i % 4) * density, Offset(x.toFloat(), size.height * (1 - v).toFloat()), style = Stroke(density))
    }
}

/** El pez y su cardumen. Guarda los trazos para no pedir memoria en cada cuadro. */
private class Pez {
    private val cuerpo = Path(); private val aleta = Path()
    private val lx = FloatArray(Motor.LOMO); private val ly = FloatArray(Motor.LOMO)
    private val borde = Array(2 * Motor.LOMO + 1) { Offset.Zero }

    /** Medio grosor del cuerpo, de la cabeza (0) a la cola (1), en largos de cuerpo. */
    private fun grosor(f: Float) = 0.155f * sin(PI.toFloat() * (0.025f + 0.975f * f).let { Math.pow(it.toDouble(), 0.62).toFloat() }) + 0.018f

    fun pinta(d: DrawScope, v: FloatArray) = with(d) {
        val toques = v[0].toInt()
        var k = 1 + toques * 3
        val w = size.width; val h = size.height
        // La luz de lo que toca este teléfono sube desde el fondo.
        var luz = 0f
        for (p in 0 until Motor.PARTES) {
            val b = v[k + p]
            luz = maxOf(luz, b)
            if (b > 0.01f) {
                val c = Offset(w * (0.1f + 0.2f * p), h * 1.02f)
                drawCircle(Brush.radialGradient(listOf(COLORES[p].copy(alpha = 0.55f * b), Color.Transparent), c, w * (0.45f + 0.3f * b)), w * (0.45f + 0.3f * b), c, blendMode = BlendMode.Plus)
            }
        }
        k += Motor.PARTES
        for (i in 0 until toques) {
            val c = Offset(v[1 + i * 3] * w, v[2 + i * 3] * h); val e = v[3 + i * 3]
            for (o in 0 until 3) {
                val r = e - o * 0.22f
                if (r in 0f..1.6f) drawCircle(Color.White.copy(alpha = 0.35f * (1 - r / 1.6f)), w * 0.32f * r, c, style = Stroke(1.5f * density))
            }
            if (e < 3f) drawCircle(CREMA, 4 * density * (1 - e / 3f) + density, c)
        }
        val chicos = k + Motor.LOMO * 2
        for (i in 0 until Motor.CHICOS) chico(v, chicos + i * 5, i)
        for (i in 0 until Motor.LOMO) { lx[i] = v[k + 2 * i] * w; ly[i] = v[k + 2 * i + 1] * h }
        grande(luz)
    }

    private fun DrawScope.chico(v: FloatArray, k: Int, i: Int) {
        val x = v[k] * size.width; val y = v[k + 1] * size.height
        val s = size.width * 0.05f * v[k + 4]
        if (x < -3 * s || x > size.width + 3 * s) return
        val l = hypot(v[k + 2], v[k + 3]).coerceAtLeast(1e-6f)
        val dx = v[k + 2] / l * s; val dy = v[k + 3] / l * s
        val color = COLORES[i % COLORES.size]
        cuerpo.rewind()
        cuerpo.moveTo(x + dx, y + dy)
        cuerpo.quadraticTo(x - dy * 0.75f, y + dx * 0.75f, x - dx, y - dy)
        cuerpo.lineTo(x - dx * 1.7f - dy * 0.5f, y - dy * 1.7f + dx * 0.5f)
        cuerpo.lineTo(x - dx * 1.7f + dy * 0.5f, y - dy * 1.7f - dx * 0.5f)
        cuerpo.lineTo(x - dx, y - dy)
        cuerpo.quadraticTo(x + dy * 0.75f, y - dx * 0.75f, x + dx, y + dy)
        drawPath(cuerpo, color.copy(alpha = 0.85f))
        drawCircle(Color(0xFF04141F), s * 0.09f, Offset(x + dx * 0.5f - dy * 0.12f, y + dy * 0.5f + dx * 0.12f))
    }

    private fun DrawScope.grande(luz: Float) {
        val n = Motor.LOMO
        var largo = 0f
        for (i in 1 until n) largo += hypot(lx[i] - lx[i - 1], ly[i] - ly[i - 1])
        if (lx.max() < -largo * 0.3f || lx.min() > size.width + largo * 0.3f) return
        // El lado izquierdo del lomo en el punto i, a [r] largos de cuerpo.
        fun lado(i: Int, r: Float): Offset {
            val a = maxOf(i - 1, 0); val b = minOf(i + 1, n - 1)
            val dx = lx[b] - lx[a]; val dy = ly[b] - ly[a]
            val l = hypot(dx, dy).coerceAtLeast(1e-3f)
            return Offset(lx[i] - dy / l * r * largo, ly[i] + dx / l * r * largo)
        }
        val medio = Offset(lx[n / 3], ly[n / 3])
        drawCircle(Brush.radialGradient(listOf(NARANJA.copy(alpha = 0.16f + 0.4f * luz), Color.Transparent), medio, largo * (0.75f + 0.25f * luz)),
            largo * (0.75f + 0.25f * luz), medio, blendMode = BlendMode.Plus)
        // Cola en dos velos, y dos aletas a los lados.
        val punta = Offset(lx[n - 1], ly[n - 1])
        val ax = lx[n - 1] - lx[n - 3]; val ay = ly[n - 1] - ly[n - 3]
        val al = hypot(ax, ay).coerceAtLeast(1e-3f); val ux = ax / al * largo; val uy = ay / al * largo
        for (s in floatArrayOf(1f, -1f)) {
            aleta.rewind()
            aleta.moveTo(lx[n - 2], ly[n - 2])
            aleta.quadraticTo(punta.x + ux * 0.12f - uy * 0.2f * s, punta.y + uy * 0.12f + ux * 0.2f * s,
                punta.x + ux * 0.4f - uy * 0.2f * s, punta.y + uy * 0.4f + ux * 0.2f * s)
            aleta.quadraticTo(punta.x + ux * 0.2f - uy * 0.03f * s, punta.y + uy * 0.2f + ux * 0.03f * s, lx[n - 2], ly[n - 2])
            drawPath(aleta, BRASA.copy(alpha = 0.75f))
            val raiz = lado(5, 0.12f * s); val codo = lado(7, 0.34f * s); val fin = lado(9, 0.24f * s); val vuelve = lado(7, 0.1f * s)
            aleta.rewind()
            aleta.moveTo(raiz.x, raiz.y); aleta.quadraticTo(codo.x, codo.y, fin.x, fin.y); aleta.quadraticTo(vuelve.x, vuelve.y, raiz.x, raiz.y)
            drawPath(aleta, BRASA.copy(alpha = 0.65f))
        }
        cuerpo.rewind()
        val hocico = Offset(lx[0] - (lx[1] - lx[0]) * 0.8f, ly[0] - (ly[1] - ly[0]) * 0.8f)
        // Contorno curvo: cada punto tira de la línea y se pasa por la mitad entre dos.
        for (j in 0..2 * n) {
            val i = if (j < n) j else 2 * n - 1 - j
            borde[j] = if (j == 2 * n) hocico else lado(i, grosor(i / (n - 1f)) * if (j < n) 1 else -1)
        }
        val fin = 2 * n + 1
        val inicio = (borde[fin - 1] + borde[0]) / 2f
        cuerpo.moveTo(inicio.x, inicio.y)
        for (j in 0 until fin) { val m = (borde[j] + borde[(j + 1) % fin]) / 2f; cuerpo.quadraticTo(borde[j].x, borde[j].y, m.x, m.y) }
        cuerpo.close()
        drawPath(cuerpo, Brush.linearGradient(listOf(CREMA, NARANJA, BRASA), hocico, punta))
        // Manchas claras sobre el lomo y los ojos.
        for ((i, r) in listOf(4 to 0.075f, 8 to 0.06f, 11 to 0.035f)) drawCircle(CREMA.copy(alpha = 0.8f), largo * r, lado(i, if (i == 8) -0.03f else 0.02f))
        for (s in floatArrayOf(1f, -1f)) lado(1, 0.075f * s).let { drawCircle(Color.White, largo * 0.022f, it); drawCircle(Color(0xFF04141F), largo * 0.014f, it) }
    }
}
