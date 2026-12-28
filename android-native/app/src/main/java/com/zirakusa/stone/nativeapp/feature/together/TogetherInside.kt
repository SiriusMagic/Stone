package com.zirakusa.stone.nativeapp.feature.together

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.together.Together
import com.zirakusa.stone.nativeapp.playback.together.TogetherGroup
import com.zirakusa.stone.nativeapp.playback.together.TogetherRequest
import com.zirakusa.stone.nativeapp.playback.together.TogetherScreen
import com.zirakusa.stone.nativeapp.playback.together.TogetherSong
import com.zirakusa.stone.nativeapp.ui.components.ArtworkPlaceholder
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlin.math.roundToInt

/** Dentro del grupo, como anfitrión o como invitado. */
@Composable internal fun TogetherInside(screen: TogetherScreen, onPick: () -> Unit) {
    val group = screen.group
    screen.requests.forEach { Knock(it) }
    Playing(screen)
    if (group.host && group.phones.size < 2 && screen.requests.isEmpty()) Waiting(R.string.together_waiting)
    if (!group.host) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (group.open) Button(onPick, enabled = !screen.offering, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp))
                Text(stringResource(R.string.together_add), Modifier.padding(start = 6.dp), maxLines = 2)
            }
            OutlinedButton({ Together.pause(!screen.paused) }, Modifier.weight(1f)) {
                Text(stringResource(if (screen.paused) R.string.together_resume_here else R.string.together_pause_here), maxLines = 2)
            }
        }
    }
    if (group.next.isNotEmpty()) {
        Heading(R.string.queue)
        group.next.take(5).forEach { NextSong(it, group) }
    }
    Phones(group)
    if (group.host) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        val label = stringResource(R.string.together_allow)
        Text(label, Modifier.weight(1f).padding(end = 12.dp), fontSize = 16.sp)
        Switch(group.open, { Together.allow(it) }, Modifier.semantics { contentDescription = label })
    }
    SoundSettings(screen)
    Button({ Together.leave() }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(
        containerColor = StonePalette.DangerStrong, contentColor = androidx.compose.ui.graphics.Color.White)) {
        Text(stringResource(R.string.together_leave))
    }
}

/** Alguien quiere entrar: el código tiene que ser el mismo que ve en su pantalla. */
@Composable private fun Knock(request: TogetherRequest) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(StonePalette.Chip).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(request.code, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = StonePalette.Yellow, letterSpacing = 4.sp)
        Text(stringResource(R.string.together_code_host, request.name), fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button({ Together.letIn(request.id) }) { Text(stringResource(R.string.together_let_in)) }
            TextButton({ Together.refuse(request.id) }) { Text(stringResource(R.string.scan_filter_off)) }
        }
    }
}

@Composable private fun Playing(screen: TogetherScreen) {
    val group = screen.group
    val song = group.now
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ArtworkPlaceholder(song?.title, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(song?.title ?: stringResource(R.string.together_nothing), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (song != null) Text(detail(song, group), color = StonePalette.SongSubtitle, fontSize = 14.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (song != null && song.durationMs > 0) LinearProgressIndicator({ (group.positionMs.toFloat() / song.durationMs).coerceIn(0f, 1f) },
                Modifier.fillMaxWidth().padding(top = 8.dp), color = StonePalette.Yellow, trackColor = StonePalette.Border)
        }
    }
}

/** Artista y, si hace falta decirlo, quién la puso o por qué aún no se oye aquí. */
@Composable private fun detail(song: TogetherSong, group: TogetherGroup): String = listOfNotNull(
    song.artist.ifBlank { null },
    if (song.mute) stringResource(R.string.together_cannot_play)
    else if (!song.here && group.copying == song.key) stringResource(R.string.together_copying) else null,
    group.phone(song.by)?.takeIf { song.by != 0 }?.let { stringResource(R.string.together_added_by, it) },
).joinToString(" · ")

@Composable private fun NextSong(song: TogetherSong, group: TogetherGroup) = Column(Modifier.fillMaxWidth()) {
    Text(song.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    val more = detail(song, group)
    if (more.isNotEmpty()) Text(more, color = StonePalette.SongSubtitle, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Phones(group: TogetherGroup) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)) {
    group.phones.forEach { phone ->
        Row(Modifier.clip(RoundedCornerShape(50)).background(if (phone.id == group.me) StonePalette.Yellow.copy(alpha = .22f) else StonePalette.Chip)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(16.dp), tint = StonePalette.Yellow)
            Text(phone.name, Modifier.padding(start = 6.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun Heading(label: Int) = Text(stringResource(label), color = StonePalette.Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)

/** Dos teléfonos pueden ser los dos lados del estéreo; y un altavoz que suena tarde se corrige a oído. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun SoundSettings(screen: TogetherScreen) {
    val context = LocalContext.current
    Heading(R.string.together_side)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.together_side_both, R.string.together_side_left, R.string.together_side_right).forEachIndexed { i, label ->
            FilterChip(screen.side == i, { Together.side(context, i) }, { Text(stringResource(label)) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StonePalette.Yellow, selectedLabelColor = StonePalette.OnAccent))
        }
    }
    var ms by remember(screen.adjustMs) { mutableIntStateOf(screen.adjustMs) }
    val title = stringResource(R.string.together_adjust)
    Column {
        Text("$title: $ms ms", color = StonePalette.Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.together_adjust_info), color = StonePalette.Muted, fontSize = 13.sp)
        Slider(ms.toFloat(), { ms = (it / 5).roundToInt() * 5 }, Modifier.semantics { contentDescription = title },
            valueRange = -Together.ADJUST_MAX.toFloat()..Together.ADJUST_MAX.toFloat(), onValueChangeFinished = { Together.adjust(context, ms) },
            colors = SliderDefaults.colors(thumbColor = StonePalette.Yellow, activeTrackColor = StonePalette.Yellow, inactiveTrackColor = StonePalette.Border))
    }
}
