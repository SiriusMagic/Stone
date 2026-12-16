package com.zirakusa.stone.nativeapp.feature.settings.look

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** The three shapes offered; "round_spin" and "round" are one shape with a spin switch. */
private val shapeChoices = listOf(
    "square" to (R.string.artwork_square to null),
    "round" to (R.string.artwork_round to null),
    "fullscreen" to (R.string.artwork_fullscreen to R.string.artwork_fullscreen_hint))

/** "Forma de portada" in Personalizado: the shapes together, and "Girar al reproducir" under Redonda. */
@Composable internal fun LookArtworkShape(persist: () -> Unit) {
    val current = StoneLook.artworkShape
    val round = current == "round" || current == "round_spin"
    shapeChoices.forEach { (key, labels) ->
        val (title, hint) = labels
        val selected = if (key == "round") round else current == key
        fun choose() { StoneLook.artworkShape = if (key == "round") (if (round) current else "round_spin") else key; persist() }
        Row(Modifier.fillMaxWidth().clickable(onClick = ::choose).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), fontSize = 16.sp)
                hint?.let { Text(stringResource(it), color = StonePalette.Muted, fontSize = 13.sp) }
            }
            RadioButton(selected, ::choose)
        }
        if (key == "round" && round) Row(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.artwork_spin), Modifier.weight(1f), color = StonePalette.Secondary, fontSize = 14.sp)
            Switch(current == "round_spin", { spin -> StoneLook.artworkShape = if (spin) "round_spin" else "round"; persist() })
        }
    }
}

/** "Tipo de letra" in Personalizado: Romana (upright, default) or Cursiva; each option shows its own style. */
@Composable internal fun LookFontStyle(persist: () -> Unit) {
    val options = listOf("roman" to R.string.custom_font_roman, "italic" to R.string.custom_font_italic,
        "serif" to R.string.custom_font_serif, "mono" to R.string.custom_font_mono)
    // Two rows of two, so every label stays readable at the largest text size.
    Column(Modifier.fillMaxWidth()) {
        options.chunked(2).forEachIndexed { row, pair ->
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                pair.forEachIndexed { column, (key, label) ->
                    SegmentedButton(StoneLook.fontStyle == key, { StoneLook.fontStyle = key; persist() },
                        SegmentedButtonDefaults.itemShape(column, pair.size)) {
                        Text(stringResource(label), fontStyle = if (key == "italic") FontStyle.Italic else FontStyle.Normal,
                            fontFamily = when (key) { "serif" -> FontFamily.Serif; "mono" -> FontFamily.Monospace; else -> null })
                    }
                }
            }
            if (row == 0) Spacer(Modifier.height(6.dp))
        }
    }
}
