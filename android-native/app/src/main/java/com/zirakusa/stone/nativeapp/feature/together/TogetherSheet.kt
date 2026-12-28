package com.zirakusa.stone.nativeapp.feature.together

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.together.Together
import com.zirakusa.stone.nativeapp.playback.together.TogetherPhase
import com.zirakusa.stone.nativeapp.playback.together.TogetherProblem
import com.zirakusa.stone.nativeapp.playback.together.TogetherScreen
import com.zirakusa.stone.nativeapp.ui.components.SegmentBar
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun TogetherSheet(screen: TogetherScreen, songs: List<Song>, onBegin: (TogetherPhase) -> Unit, onClose: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = StonePalette.Surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ImmersiveWindowEffect()
        if (picking && screen.phase == TogetherPhase.INSIDE) TogetherSongPicker(songs, { Together.offer(it); picking = false }) { picking = false }
        else TogetherContent(screen, onBegin) { picking = true }
    }
}

/** Lo que se ve según dónde esté la persona. */
@Composable internal fun TogetherContent(screen: TogetherScreen, onBegin: (TogetherPhase) -> Unit, onPick: () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.together), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        screen.problem?.let { Text(stringResource(textOf(it)), color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
        when (screen.phase) {
            TogetherPhase.OUT -> {
                Text(stringResource(R.string.together_info), color = StonePalette.SongSubtitle, fontSize = 15.sp)
                BigChoice(Icons.Outlined.Campaign, R.string.together_host, R.string.together_host_info) { onBegin(TogetherPhase.HOST) }
                BigChoice(Icons.Outlined.Sensors, R.string.together_join, R.string.together_join_info) { onBegin(TogetherPhase.SEARCHING) }
                Text(stringResource(R.string.together_copies), color = StonePalette.Muted, fontSize = 13.sp)
            }
            TogetherPhase.SEARCHING -> {
                Waiting(R.string.together_searching)
                screen.found.forEach { phone ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(StonePalette.Chip)
                        .clickable(role = Role.Button) { Together.join(phone) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhoneAndroid, null, tint = StonePalette.Yellow)
                        Text(phone.name, Modifier.weight(1f).padding(horizontal = 14.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton({ Together.leave() }) { Text(stringResource(R.string.cancel)) }
            }
            TogetherPhase.JOINING -> {
                val code = screen.requests.firstOrNull()?.code
                if (code != null) Text(code, Modifier.fillMaxWidth(), fontSize = 46.sp, fontWeight = FontWeight.Bold, color = StonePalette.Yellow,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, letterSpacing = 6.sp)
                Text(stringResource(R.string.together_code_guest, screen.hostName), fontSize = 15.sp)
                SegmentBar(null, height = 4.dp)
                TextButton({ Together.leave() }) { Text(stringResource(R.string.cancel)) }
            }
            TogetherPhase.HOST, TogetherPhase.INSIDE -> TogetherInside(screen, onPick)
        }
    }
}

@Composable internal fun Waiting(label: Int) {
    Text(stringResource(label), color = StonePalette.SongSubtitle, fontSize = 15.sp)
    SegmentBar(null, height = 4.dp)
}

@Composable private fun BigChoice(icon: ImageVector, title: Int, info: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(StonePalette.Chip).clickable(role = Role.Button, onClick = onClick)
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(StonePalette.Yellow), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(26.dp), tint = StonePalette.OnAccent)
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(stringResource(title), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(info), color = StonePalette.SongSubtitle, fontSize = 14.sp)
        }
    }
}

private fun textOf(p: TogetherProblem) = when (p) {
    TogetherProblem.NO_PERMISSION -> R.string.together_permission
    TogetherProblem.NO_RADIO -> R.string.together_no_radio
    TogetherProblem.NOT_ADMITTED -> R.string.together_not_admitted
    TogetherProblem.HOST_LEFT -> R.string.together_host_left
    TogetherProblem.SONG_REFUSED -> R.string.together_song_refused
    TogetherProblem.SONG_TOO_BIG -> R.string.together_song_too_big
    TogetherProblem.NO_ENGINE -> R.string.conv_no_engine
}
