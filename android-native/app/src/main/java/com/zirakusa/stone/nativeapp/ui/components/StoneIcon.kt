package com.zirakusa.stone.nativeapp.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Stone's own icons, all from one family (Material Outlined: same stroke and corners). Play and
 * pause are solid in every family, so they use the rounded set.
 */
enum class StoneGlyph(val vector: ImageVector) {
    Search(Icons.Outlined.Search), Folder(Icons.Outlined.Folder),
    Sort(Icons.AutoMirrored.Outlined.Sort), Settings(Icons.Outlined.Settings), Video(Icons.Outlined.PlayCircle),
    Music(Icons.Outlined.LibraryMusic), Note(Icons.Outlined.MusicNote), Close(Icons.Outlined.Close),
    Play(Icons.Rounded.PlayArrow), Pause(Icons.Rounded.Pause),
    Back(Icons.AutoMirrored.Outlined.ArrowBack), Forward(Icons.AutoMirrored.Outlined.KeyboardArrowRight),
    Check(Icons.Outlined.Check), Person(Icons.Outlined.Person), Album(Icons.Outlined.Album)
}

/** Follows "tamaño de iconos" (Personalizado), not the text size. */
@Composable fun StoneIcon(glyph: StoneGlyph, modifier: Modifier = Modifier,
    color: Color = StonePalette.IconTint, size: Int = 22) {
    Icon(glyph.vector, null, modifier.size(size.dp * StoneLook.iconScale), tint = color)
}

@Composable fun StoneIconButton(glyph: StoneGlyph, label: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = StonePalette.IconTint) {
    Box(modifier.size(44.dp).clickable(enabled = enabled, role = Role.Button, onClickLabel = label,
        onClick = onClick).then(Modifier.semantics(mergeDescendants = true) {
            contentDescription = label
        }), contentAlignment = Alignment.Center) {
        StoneIcon(glyph, color = if (enabled) tint else StonePalette.Muted)
    }
}
