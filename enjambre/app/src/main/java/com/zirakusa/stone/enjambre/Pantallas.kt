package com.zirakusa.stone.enjambre

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val Colores = darkColorScheme(primary = Color(0xFFFFB25C), onPrimary = Color(0xFF2B1600), surface = Color(0xFF082433),
    background = Color(0xFF04141F), onSurface = Color(0xFFE9F4F8), onSurfaceVariant = Color(0xFFB4CCD6), secondaryContainer = Color(0xFF17475C))
private val PARTES = listOf(R.string.parte_melodia, R.string.parte_bajo, R.string.parte_arpa, R.string.parte_ritmo, R.string.parte_cuerdas)
private val CANCIONES = listOf("Canon", "Marea")

@Composable
fun Todo(e: Enjambre, conPermiso: (() -> Unit) -> Unit) {
    val p by e.pantalla.collectAsState()
    MaterialTheme(Colores) {
        Surface(color = Colores.background) {
            Box(Modifier.fillMaxSize()) {
                Tanque({ e.motor }, e::comida, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    when (p.fase) {
                        Fase.INICIO -> Inicio(p, { conPermiso(e::crea) }, { conPermiso(e::busca) })
                        Fase.BUSCANDO, Fase.ENTRANDO -> Buscar(p, e)
                        Fase.CAPITAN, Fase.DENTRO -> Mesa(p, e)
                    }
                }
            }
        }
        if (p.fase == Fase.CAPITAN) p.peticiones.firstOrNull()?.let { q -> Entrada(q) { si -> e.responde(q, si) } }
    }
    BackHandler(p.fase != Fase.INICIO) { e.sale() }
}

@Composable
private fun Hoja(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth().padding(12.dp).widthIn(max = 560.dp), RoundedCornerShape(28.dp), color = Colores.surface.copy(alpha = 0.92f)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenido)
    }

@Composable
private fun Aviso(f: Fallo?) {
    val texto = when (f ?: return) {
        Fallo.SIN_PERMISO -> R.string.fallo_permiso; Fallo.SIN_RADIO -> R.string.fallo_radio
        Fallo.NO_ENTRO -> R.string.fallo_no_entro; Fallo.SE_CORTO -> R.string.fallo_corto
    }
    Text(stringResource(texto), color = Colores.primary)
}

@Composable
private fun Inicio(p: Pantalla, crea: () -> Unit, busca: () -> Unit) = Box(Modifier.fillMaxSize()) {
    Column(Modifier.align(Alignment.TopCenter).padding(top = 48.dp, start = 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.app_name), fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(stringResource(R.string.lema), color = Colores.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
    Hoja(Modifier.align(Alignment.BottomCenter)) {
        Aviso(p.fallo)
        Text(stringResource(R.string.inicio_como), color = Colores.onSurfaceVariant)
        Button(crea, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.crear)) }
        OutlinedButton(busca, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.unirme)) }
    }
}

@Composable
private fun Buscar(p: Pantalla, e: Enjambre) = Box(Modifier.fillMaxSize()) {
    Hoja(Modifier.align(Alignment.BottomCenter)) {
        val entrando = p.fase == Fase.ENTRANDO
        Text(stringResource(if (entrando) R.string.entrando else R.string.buscando), fontWeight = FontWeight.Bold, fontSize = 18.sp)
        LinearProgressIndicator(Modifier.fillMaxWidth())
        if (entrando) {
            p.peticiones.firstOrNull()?.let {
                Text(it.codigo, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = Colores.primary, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(stringResource(R.string.codigo_invitado, it.nombre), color = Colores.onSurfaceVariant)
            }
        } else {
            if (p.encontrados.isEmpty()) Text(stringResource(R.string.buscando_ayuda), color = Colores.onSurfaceVariant)
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                p.encontrados.forEach { q ->
                    Button({ e.elige(q) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Icon(Icons.Default.Smartphone, null); Text(q.nombre, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        TextButton({ e.sale() }, Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancelar)) }
    }
}

@Composable
private fun Mesa(p: Pantalla, e: Enjambre) = Box(Modifier.fillMaxSize()) {
    val g = p.grupo
    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val yo = g.telefonos.getOrNull(g.lugar)
        Column(Modifier.weight(1f)) {
            Text(if (yo == null) stringResource(R.string.esperando) else pluralStringResource(R.plurals.lugar, g.telefonos.size, g.lugar + 1, g.telefonos.size), fontWeight = FontWeight.Bold)
            if (yo != null) Partes(yo.partes)
            if (g.solo) Text(stringResource(R.string.sin_capitan), color = Colores.primary, fontSize = 13.sp)
        }
        IconButton({ e.panel(!p.panel) }) { Icon(Icons.Default.Tune, stringResource(R.string.controles)) }
    }
    AnimatedVisibility(p.panel, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        Hoja {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Aviso(p.fallo)
                if (g.capitan) MandosDelCapitan(g, e) else Text(stringResource(if (g.sonando) R.string.invitado_sonando else R.string.invitado_espera), color = Colores.onSurfaceVariant)
                if (g.telefonos.size > 1) g.telefonos.forEachIndexed { i, t -> Fila(i, t, g, e) }
                Ajuste(p, e)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ e.sale() }) { Text(stringResource(R.string.salir)) }
                TextButton({ e.panel(false) }) { Text(stringResource(R.string.ver_agua)) }
            }
        }
    }
}

@Composable
private fun MandosDelCapitan(g: Grupo, e: Enjambre) {
    if (g.telefonos.size == 1) Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Add, null, tint = Colores.primary)
        Text(stringResource(R.string.capitan_ayuda), Modifier.padding(start = 10.dp), color = Colores.onSurfaceVariant)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CANCIONES.forEachIndexed { i, c -> FilterChip(g.cancion == i, { e.cancion(i) }, { Text(c) }) }
    }
    Button({ e.toca(!g.sonando) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Icon(if (g.sonando) Icons.Default.Stop else Icons.Default.PlayArrow, null)
        Text(stringResource(if (g.sonando) R.string.parar else R.string.tocar), Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun Fila(i: Int, t: Telefono, g: Grupo, e: Enjambre) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text("${i + 1}", Modifier.size(28.dp), color = Colores.primary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Column(Modifier.weight(1f)) {
        Text(if (i == g.lugar) stringResource(R.string.este, t.nombre) else t.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Partes(t.partes)
    }
    if (g.capitan) {
        IconButton({ e.mueve(t.id, -1) }, enabled = i > 0) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.izquierda, t.nombre)) }
        IconButton({ e.mueve(t.id, 1) }, enabled = i < g.telefonos.size - 1) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.derecha, t.nombre)) }
    }
}

/** Los instrumentos de un teléfono, con el color de su luz. */
@Composable
private fun Partes(partes: Int) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
    val suyas = PARTES.indices.filter { partes shr it and 1 == 1 }
    suyas.forEach { i ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(COLORES[i]))
            if (suyas.size < 4) Text(stringResource(PARTES[i]), Modifier.padding(start = 4.dp), fontSize = 13.sp, color = Colores.onSurfaceVariant)
        }
    }
}

@Composable
private fun Ajuste(p: Pantalla, e: Enjambre) = Column {
    val g = p.grupo
    Text(stringResource(R.string.ajuste, if (p.ajusteMs == 0) "0" else "%+d".format(p.ajusteMs)), fontWeight = FontWeight.Bold)
    if (!g.capitan && g.margenUs >= 0) Text(stringResource(R.string.reloj, (g.margenUs / 1000.0).roundToInt().coerceAtLeast(1)), fontSize = 13.sp, color = Colores.onSurfaceVariant)
    Text(stringResource(R.string.ajuste_ayuda), fontSize = 13.sp, color = Colores.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton({ e.ajusta(p.ajusteMs - 1) }) { Text("−1") }
        Slider(p.ajusteMs.toFloat(), { e.ajusta(it.roundToInt()) }, Modifier.weight(1f), valueRange = -Enjambre.AJUSTE_MAX.toFloat()..Enjambre.AJUSTE_MAX.toFloat())
        TextButton({ e.ajusta(p.ajusteMs + 1) }) { Text("+1") }
    }
    if (g.capitan) FilterChip(g.afinando, { e.afina(!g.afinando) }, { Text(stringResource(R.string.afinar)) })
}

@Composable
private fun Entrada(q: Peticion, responde: (Boolean) -> Unit) = AlertDialog({}, title = { Text(stringResource(R.string.quiere_entrar, q.nombre)) },
    text = {
        Column {
            Text(q.codigo, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = Colores.primary)
            Text(stringResource(R.string.codigo_capitan))
        }
    },
    confirmButton = { Button({ responde(true) }) { Text(stringResource(R.string.dejar_entrar)) } },
    dismissButton = { TextButton({ responde(false) }) { Text(stringResource(R.string.rechazar)) } })
