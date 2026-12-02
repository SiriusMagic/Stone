package com.zirakusa.stone.nativeapp.feature.settings.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.components.StoneAvatar
import com.zirakusa.stone.nativeapp.ui.components.StoneGlyph
import com.zirakusa.stone.nativeapp.ui.components.StoneIcon
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Live preview at the top of Personalizado: a tiny mini player drawn with the current accent,
 * text and icon colours, letter size and style, icon size, cover shape and mascot. It reads the
 * same state as the rest of Stone, so every change shows here at once.
 */
@Composable internal fun LookPreview(modifier: Modifier = Modifier) {
    val accent = StonePalette.Yellow
    val round = StoneLook.artworkShape == "round" || StoneLook.artworkShape == "round_spin"
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.fillMaxWidth().testTag("look-preview").clip(shape).background(StonePalette.Background)
        .border(1.dp, StonePalette.Border, shape).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StoneAvatar(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
            Text(stringResource(R.string.look_preview), Modifier.weight(1f).padding(start = 8.dp),
                color = StonePalette.Muted, fontSize = 12.sp)
            StoneIcon(StoneGlyph.Settings, size = 20)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = .14f)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(if (round) CircleShape else RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(accent.copy(alpha = .8f), Color(0xFF241A3A)))))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(stringResource(R.string.look_preview_song), color = StonePalette.Text, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1)
                Text(StoneLook.appTitle.ifBlank { stringResource(R.string.app_name) }, color = StonePalette.Muted,
                    fontSize = 12.sp, maxLines = 1)
            }
            Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(22.dp * StoneLook.iconScale), tint = StonePalette.IconTint)
            Box(Modifier.padding(start = 8.dp).size(40.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(24.dp * StoneLook.iconScale), tint = StonePalette.OnAccent)
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f))) {
            Box(Modifier.fillMaxWidth(.4f).fillMaxHeight().background(accent))
        }
    }
}
