package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.components.StoneGlyph
import com.zirakusa.stone.nativeapp.ui.components.StoneIconButton
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

@Composable fun LandscapeLibraryHeading(tab: LibraryTab, songCount: Int, scanning: Boolean,
    onFolder: () -> Unit, onOpenFolders: () -> Unit, onSort: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(tab.label), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (tab == LibraryTab.Songs) Text(pluralStringResource(R.plurals.song_count, songCount, songCount),
                color = StonePalette.Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (!tab.isVideo) {
            // Same two actions as the portrait list: folders (add / browse) and sort.
            FolderMenuButton(scanning, onFolder, onOpenFolders)
            StoneIconButton(StoneGlyph.Sort, stringResource(R.string.sort), onSort)
        }
    }
}
