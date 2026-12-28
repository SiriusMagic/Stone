package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.QuickActionDefinition
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** The header's wave button: it wears the icon of the active sound mode, in the accent. */
@Composable internal fun QuickToolsButton(actions: List<QuickActionDefinition>, activeIds: Set<String>,
    onClick: () -> Unit) {
    val activeMode = actions.firstOrNull { it.id.startsWith("audio_mode_") && it.id in activeIds }
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(activeMode?.icon ?: Icons.Outlined.GraphicEq,
            stringResource(R.string.quick_tools) + (activeMode?.let { ": ${it.label}" } ?: ""),
            tint = if (activeMode != null) StonePalette.Yellow else StonePalette.IconTint,
            modifier = Modifier.size(24.dp * StoneLook.iconScale))
    }
}

/** ANC on its own, next to the quick tools: noise cancelling is not a sound mode. */
@Composable internal fun AncButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(Icons.Outlined.Headphones, stringResource(R.string.anc), tint = StonePalette.IconTint,
            modifier = Modifier.size(24.dp * StoneLook.iconScale))
    }
}

/** "Herramientas rápidas": the sound modes, with the active one highlighted, and «Escuchar juntos». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun QuickToolsSheet(actions: List<QuickActionDefinition>, activeIds: Set<String>,
    onAction: (String) -> Unit, onTogether: () -> Unit = {}, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = StonePalette.Surface) {
        ImmersiveWindowEffect()
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            item {
                Text(stringResource(R.string.quick_tools), Modifier.padding(start = 8.dp, bottom = 8.dp),
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            items(actions, key = { it.id }) { action ->
                val active = action.id in activeIds
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .then(if (active) Modifier.background(StonePalette.Yellow.copy(alpha = .12f)) else Modifier)
                    .clickable(role = Role.Button) { onAction(action.id) }
                    .semantics { selected = active }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape)
                        .background(if (active) StonePalette.Yellow else StonePalette.Border),
                        contentAlignment = Alignment.Center) {
                        Icon(action.icon, null, tint = if (active) StonePalette.OnAccent else StonePalette.IconTint,
                            modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(action.label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(action.description, color = StonePalette.SongSubtitle, fontSize = 12.sp, maxLines = 1)
                    }
                    if (active) Icon(Icons.Outlined.Check, null, tint = StonePalette.Yellow)
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = StonePalette.Border)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onTogether)
                    .padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(StonePalette.Border), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Groups, null, tint = StonePalette.IconTint, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(stringResource(R.string.together), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(stringResource(R.string.together_info), color = StonePalette.SongSubtitle, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
