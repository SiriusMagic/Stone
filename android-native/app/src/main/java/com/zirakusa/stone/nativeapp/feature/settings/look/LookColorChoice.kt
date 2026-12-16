package com.zirakusa.stone.nativeapp.feature.settings.look

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Two choices instead of a row of presets: "Por defecto" (the app's own colour) and "Paleta".
 * Tapping Paleta opens the touch palette and the hex editor; tapping its name again hides them.
 */
@Composable internal fun ColorChoice(defaultColor: Color, isDefault: Boolean, current: Color, isPalette: Boolean,
    onDefault: () -> Unit, vanilla: Color? = null, vanillaSelected: Boolean = false, onVanilla: () -> Unit = {},
    onPick: (Color) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceCircle(stringResource(R.string.default_value), isDefault, { onDefault(); open = false }) {
            Box(Modifier.fillMaxSize().background(defaultColor), contentAlignment = Alignment.Center) {
                if (isDefault) Icon(Icons.Outlined.Check, null, tint = if (defaultColor.luminanceIsLight()) Color.Black else Color.White)
            }
        }
        if (vanilla != null) ChoiceCircle(stringResource(R.string.color_vanilla), vanillaSelected, { onVanilla(); open = false }) {
            Box(Modifier.fillMaxSize().background(vanilla), contentAlignment = Alignment.Center) {
                if (vanillaSelected) Icon(Icons.Outlined.Check, null, tint = Color.Black)
            }
        }
        ChoiceCircle(stringResource(R.string.color_palette), isPalette, { open = !open }) {
            Box(Modifier.fillMaxSize().background(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, .85f, 1f) })),
                contentAlignment = Alignment.Center) {
                Icon(if (isPalette) Icons.Outlined.Check else Icons.Outlined.Add, null, tint = Color.White,
                    modifier = Modifier.size(22.dp))
            }
        }
    }
    AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        Column {
            LookColorPalette(current, onPick)
            CustomAccentEditor(current, onPick)
        }
    }
}

@Composable private fun ChoiceCircle(label: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.width(72.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(CircleShape).border(2.dp, if (selected) Color.White else StonePalette.Border, CircleShape)) {
            content()
        }
        Text(label, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp), color = if (selected) StonePalette.Text else StonePalette.Secondary)
    }
}
