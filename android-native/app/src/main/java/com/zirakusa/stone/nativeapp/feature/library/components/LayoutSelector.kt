package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ViewHeadline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryLayout
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** Order of the single layout button: Grande → lista → compacta → Grande. */
internal fun VideoLibraryLayout.next(): VideoLibraryLayout = when (this) {
    VideoLibraryLayout.GRID -> VideoLibraryLayout.LIST
    VideoLibraryLayout.LIST -> VideoLibraryLayout.COMPACT
    VideoLibraryLayout.COMPACT -> VideoLibraryLayout.GRID
}

private val VideoLibraryLayout.icon: ImageVector get() = when (this) {
    VideoLibraryLayout.GRID -> Icons.Outlined.GridView
    VideoLibraryLayout.LIST -> Icons.AutoMirrored.Outlined.ViewList
    VideoLibraryLayout.COMPACT -> Icons.Outlined.ViewHeadline
}

/** One button instead of three: it shows, and switches to, the next layout. */
@Composable internal fun LayoutSelector(current: VideoLibraryLayout, onChange: (VideoLibraryLayout) -> Unit,
    modifier: Modifier = Modifier) {
    val next = current.next()
    val description = stringResource(when (next) {
        VideoLibraryLayout.GRID -> R.string.video_layout_grid
        VideoLibraryLayout.LIST -> R.string.video_layout_list
        VideoLibraryLayout.COMPACT -> R.string.layout_compact_action
    })
    IconButton(onClick = { onChange(next) }, modifier = modifier.testTag("layout-selector")) {
        Icon(next.icon, description, tint = StonePalette.IconTint)
    }
}

/** "Agregar carpeta" and "Carpetas" behind one folder button. */
@Composable internal fun FolderMenuButton(scanning: Boolean, onAddFolder: () -> Unit, onOpenFolders: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.Folder, stringResource(R.string.folders), tint = StonePalette.IconTint)
        }
        DropdownMenu(open, onDismissRequest = { open = false }, containerColor = StonePalette.Surface) {
            DropdownMenuItem(text = { Text(stringResource(R.string.choose_folder)) },
                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, null) }, enabled = !scanning,
                onClick = { open = false; onAddFolder() })
            DropdownMenuItem(text = { Text(stringResource(R.string.folders)) },
                leadingIcon = { Icon(Icons.Outlined.Folder, null) },
                onClick = { open = false; onOpenFolders() })
        }
    }
}
