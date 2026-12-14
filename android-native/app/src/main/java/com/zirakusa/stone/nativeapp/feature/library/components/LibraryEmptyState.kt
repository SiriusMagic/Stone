package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.components.StoneEmptyState

/**
 * Nothing in the library yet: what goes here and the folder button that fills it ([onFolder]; without it, only the
 * words). Its label differs from the header's «Agregar carpeta», so the two buttons are never confused.
 */
@Composable fun LibraryEmptyState(videos: Boolean = false, onFolder: (() -> Unit)? = null) =
    StoneEmptyState(if (videos) Icons.Outlined.VideoLibrary else Icons.Outlined.LibraryMusic,
        stringResource(if (videos) R.string.no_videos else R.string.no_songs),
        stringResource(if (videos) R.string.state_videos_message else R.string.state_songs_message),
        actionLabel = stringResource(if (videos) R.string.state_videos_action else R.string.state_songs_action),
        onAction = onFolder)

/** A search that found nothing: say so and how to widen it. */
@Composable fun LibraryNoResults(modifier: Modifier = Modifier) =
    StoneEmptyState(Icons.Outlined.SearchOff, stringResource(R.string.no_results),
        stringResource(R.string.state_search_message), modifier)
