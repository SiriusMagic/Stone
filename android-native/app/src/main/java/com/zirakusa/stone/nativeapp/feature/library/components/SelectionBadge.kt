package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlin.math.sqrt

/** Medidas de un check de selección: el círculo ([badge]), el aire hasta lo que lo abraza ([gap]) y el icono. */
internal class HugSize(val badge: Dp, val gap: Dp, val icon: Dp) {
    /** Radio del hueco: la mitad del check más el aire. */
    val radius: Dp get() = badge / 2 + gap
    /** Centro del check desde la esquina (en x y en y). */
    val center: Dp get() = radius * sqrt(2f)
}

/**
 * Medidas del check: tarjetas de la cuadrícula (24 dp, 4 dp de aire) y, en la lista, la proporción del diseño (check
 * de 20 dp con 3 dp de aire sobre una carátula de 72 dp, el hueco ocupa media carátula): [Row] para miniaturas de
 * unos 72 dp de alto, [List] para la carátula de 52 dp y [ListCompact] para la de 44 dp (o el video denso).
 */
internal object SelectionHug {
    val Card = HugSize(24.dp, 4.dp, 16.dp)
    val Row = HugSize(20.dp, 3.dp, 12.dp)
    val List = HugSize(16.dp, 2.dp, 10.dp)
    val ListCompact = HugSize(14.dp, 2.dp, 9.dp)
    val Badge = Card.badge
    val Gap = Card.gap
    val Radius = Card.radius
    val Center = Card.center
}

/**
 * Tarjeta cuya esquina superior izquierda se curva hacia dentro alrededor del check: el borde sigue el hueco, sin
 * arcos sueltos. [cornerRadius] redondea las otras tres esquinas.
 */
internal class HuggingCornerShape(private val cornerRadius: Dp, private val hug: HugSize = SelectionHug.Card) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { hug.radius.toPx() }
        val cr = with(density) { cornerRadius.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2)
        val c = r * sqrt(2f)
        val d = 2f * c
        val k = r * 0.70710678f
        val w = size.width
        val h = size.height
        // Una tarjeta demasiado baja para el hueco (miniatura compacta) queda con las cuatro esquinas redondas.
        if (d + cr > minOf(w, h)) return Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h,
            androidx.compose.ui.geometry.CornerRadius(cr, cr)))
        val path = Path().apply {
            moveTo(0f, d)
            cubicTo(0f, d - r * 0.45f, c - k - r * 0.33f, c + k + r * 0.33f, c - k, c + k)
            arcTo(Rect(c - r, c - r, c + r, c + r), startAngleDegrees = 135f, sweepAngleDegrees = -180f, forceMoveTo = false)
            cubicTo(c + k + r * 0.33f, c - k - r * 0.33f, d - r * 0.45f, 0f, d, 0f)
            lineTo(w - cr, 0f)
            arcTo(Rect(w - 2 * cr, 0f, w, 2 * cr), -90f, 90f, false)
            lineTo(w, h - cr)
            arcTo(Rect(w - 2 * cr, h - 2 * cr, w, h), 0f, 90f, false)
            lineTo(cr, h)
            arcTo(Rect(0f, h - 2 * cr, 2 * cr, h), 90f, 90f, false)
            close()
        }
        return Outline.Generic(path)
    }
}

/** El círculo de selección: relleno amarillo con check al marcar; vacío con borde claro si no. */
@Composable internal fun SelectionCheck(checked: Boolean, modifier: Modifier = Modifier, hug: HugSize = SelectionHug.Card) {
    val fill by animateColorAsState(if (checked) StonePalette.Yellow else Color(0x66000000), label = "selection-fill")
    val edge by animateColorAsState(if (checked) StonePalette.Yellow else Color(0xCCFFFFFF), label = "selection-edge")
    Box(modifier.size(hug.badge).background(fill, CircleShape).border(1.5.dp, edge, CircleShape),
        contentAlignment = Alignment.Center) {
        if (checked) Icon(Icons.Rounded.Check, null, tint = StonePalette.OnAccent, modifier = Modifier.size(hug.icon))
    }
}

/**
 * Tarjeta o carátula seleccionable. Marcada ([checked] = true), su esquina abraza el check y el borde del acento
 * sigue esa curva; sin marcar, esquinas redondas y el círculo vacío en el mismo sitio. [checked] = null: sin
 * selección. [highlighted]: borde del acento (la que suena). [hug] y [edgeWidth]: grande en la cuadrícula, fino en
 * la lista.
 */
@Composable internal fun SelectableCard(checked: Boolean?, cornerRadius: Dp, highlighted: Boolean,
    modifier: Modifier = Modifier, background: Color = Color.Transparent, hug: HugSize = SelectionHug.Card,
    edgeWidth: Dp = 2.dp, content: @Composable BoxScope.() -> Unit) {
    val hugging = remember(cornerRadius, hug) { HuggingCornerShape(cornerRadius, hug) }
    val round = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val shape = if (checked == true) hugging else round
    val edge = checked == true || highlighted
    Box(modifier) {
        Box(Modifier.matchParentSize().clip(shape).background(background)
            .border(if (edge) edgeWidth else 0.dp, if (edge) StonePalette.Yellow else Color.Transparent, shape), content = content)
        if (checked != null) SelectionCheck(checked, Modifier.offset(hug.center - hug.badge / 2, hug.center - hug.badge / 2), hug)
    }
}
