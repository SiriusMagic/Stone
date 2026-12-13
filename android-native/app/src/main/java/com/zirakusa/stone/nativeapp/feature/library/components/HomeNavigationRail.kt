package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.components.StoneAvatar
import com.zirakusa.stone.nativeapp.feature.library.QuickActionDefinition
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Landscape rail, as clean as the portrait header: the mascot (home), the quick tools button —
 * it wears the active sound mode's icon (the moon for Dormilón) and opens "Herramientas rápidas"
 * with the four sound modes — and Ajustes. Sort lives above the list, the equalizer in ⋮.
 */
@Composable fun HomeNavigationRail(tools: List<QuickActionDefinition>, activeIds: Set<String>,
    expanded: Boolean, onHome: () -> Unit, onQuickTools: () -> Unit, onSettings: () -> Unit,
    onAnc: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val homeLabel = stringResource(R.string.home)
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onHome)
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = homeLabel },
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            StoneAvatar(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)))
            if (expanded) Text(homeLabel, Modifier.padding(start = 8.dp), maxLines = 1)
        }
        onAnc?.let { RailAction(Icons.Outlined.Headphones, stringResource(R.string.anc), expanded, onClick = it) }
        if (tools.isNotEmpty()) {
            val activeMode = tools.firstOrNull { it.id.startsWith("audio_mode_") && it.id in activeIds }
            RailAction(activeMode?.icon ?: Icons.Outlined.GraphicEq,
                stringResource(R.string.quick_tools) + (activeMode?.let { ": ${it.label}" } ?: ""), expanded,
                active = activeMode != null, onClick = onQuickTools)
        }
        Spacer(Modifier.weight(1f))
        RailAction(Icons.Outlined.Settings, stringResource(R.string.settings), expanded,
            onClick = onSettings)
    }
}

@Composable private fun RailAction(icon: ImageVector, label: String, expanded: Boolean,
    active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    // Same active style as the tabs and quick tools: a solid accent pill with a dark icon.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 2.dp).clip(RoundedCornerShape(14.dp))
        .background(if (active) StonePalette.Yellow else StonePalette.Background)
        .clickable(enabled = enabled, onClick = onClick)
        .semantics(mergeDescendants = true) {
            role = Role.Button; contentDescription = label; selected = active
        }.padding(horizontal = if (expanded) 10.dp else 0.dp, vertical = 8.dp),
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        val color = if (!enabled) StonePalette.Muted else if (active) StonePalette.OnAccent else StonePalette.Secondary
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        if (expanded) Text(label, Modifier.weight(1f).padding(start = 10.dp), color = color,
            fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
