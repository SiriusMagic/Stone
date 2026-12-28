package com.zirakusa.stone.nativeapp.feature.library

import android.net.Uri
import com.zirakusa.stone.nativeapp.ui.components.SegmentBar
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.core.HomeLayout
import com.zirakusa.stone.core.LandscapeLayoutMode
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.components.*
import com.zirakusa.stone.nativeapp.feature.library.video.*
import com.zirakusa.stone.nativeapp.feature.settings.*
import com.zirakusa.stone.nativeapp.feature.settings.feedback.*
import com.zirakusa.stone.nativeapp.feature.settings.look.*
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.control.HardwareAcceleration
import com.zirakusa.stone.nativeapp.feature.player.video.VideoScale
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LibraryScreen(state: LibraryState, canPlay: Boolean, onFolder: () -> Unit,
    onPlay: (Song, List<Song>) -> Unit, modifier: Modifier = Modifier,
    currentId: String = "", playlistActions: PlaylistActions = PlaylistActions(),
    onRemoveFromPlaylist: (String, Song) -> Unit = { _, _ -> },
    onRestoreDeleted: (Song) -> Unit = {}, onShowHidden: (Song) -> Unit = {},
    onDeletePermanently: (List<Song>, (List<Song>) -> Unit) -> Unit = { _, _ -> },
    onMarkPurged: (List<Song>) -> Unit = {},
    selectionActions: com.zirakusa.stone.nativeapp.feature.library.components.LibrarySelectionActions =
        com.zirakusa.stone.nativeapp.feature.library.components.LibrarySelectionActions(),
    theme: String = "dark", onThemeChange: (String) -> Unit = {}, language: String = "es",
    onLanguageChange: (String) -> Unit = {}, settingsStore: StoneSettingsStore? = null,
    settingsPage: String? = null, onSettingsPage: (String?) -> Unit = {},
    playbackViewModel: PlaybackViewModel? = null, onOpenSettings: () -> Unit = {},
    settingsSheetVisible: Boolean = false, onSettingsSheetVisible: (Boolean) -> Unit = {},
    artistDestination: String? = null, onArtistDestinationConsumed: () -> Unit = {},
    onDelete: (Song) -> Unit = {}, onAudioOnly: (Song) -> Unit = {},
    onVideoOptions: (Song) -> Unit = {},
    layout: HomeLayout = HomeLayout(false),
    landscapeLayoutMode: LandscapeLayoutMode = LandscapeLayoutMode.ALWAYS,
    onLandscapeLayoutChange: (LandscapeLayoutMode) -> Unit = {},
    onHome: () -> Unit = {},
    playerContent: @Composable (Boolean, Boolean) -> Unit = { _, _ -> },
    videoScale: VideoScale = VideoScale.AUTO,
    onVideoScaleChange: (VideoScale) -> Unit = {},
    onVideoControlChange: () -> Unit = {},
    videoLibraryLayout: VideoLibraryLayout = VideoLibraryLayout.GRID,
    onVideoLibraryLayoutChange: (VideoLibraryLayout) -> Unit = {},
    onSetPlaylistCover: (String, Uri) -> Unit = { _, _ -> },
    onRestorePlaylistCover: (String) -> Unit = {},
    immersiveEnabled: Boolean = true,
    onImmersiveEnabledChange: (Boolean) -> Unit = {},
    shakeToReport: Boolean = true,
    onShakeToReportChange: (Boolean) -> Unit = {},
    // «Reintentar» after a failed library update; null hides the button.
    onRetryScan: (() -> Unit)? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(LibraryTab.Songs) }
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by LibraryViewState::sort
    var descending by LibraryViewState::descending
    var quickToolsOpen by rememberSaveable { mutableStateOf(false) }
    var searchCollapsed by rememberSaveable { mutableStateOf(false) }
    val collapseSearch = rememberCollapseOnScroll { searchCollapsed = it }
    var feedbackQuickActionId by remember { mutableStateOf<String?>(null) }
    val contentState = rememberSaveableStateHolder()
    val context = LocalContext.current
    val stoneResources = androidx.compose.ui.platform.LocalResources.current
    // "Herramientas rápidas" always offers the four sound modes; sort has its own button above the list.
    val headerTools = if (settingsStore == null) emptyList() else QuickActionRegistry.definitions
    LaunchedEffect(artistDestination) {
        artistDestination?.takeIf { it.isNotBlank() }?.let { artist ->
            tab = LibraryTab.Artists
            collection = artist
            onArtistDestinationConsumed()
        }
    }
    val playbackState = playbackViewModel?.state?.collectAsStateWithLifecycle()?.value
    val activeQuickActionIds = setOfNotNull(
        when (playbackState?.audioMode) {
            AudioMode.BATTERY -> "audio_mode_battery"
            AudioMode.BALANCED -> "audio_mode_balanced"
            AudioMode.HIFI -> "audio_mode_hifi"
            AudioMode.SLEEPY -> "audio_mode_sleepy"
            AudioMode.SPORTS -> "audio_mode_sports"
            AudioMode.CUSTOM, null -> null
        }
    )
    LaunchedEffect(feedbackQuickActionId) {
        val id = feedbackQuickActionId ?: return@LaunchedEffect
        delay(900)
        if (feedbackQuickActionId == id) feedbackQuickActionId = null
    }
    val highlightedQuickActionIds = if (feedbackQuickActionId == null) activeQuickActionIds
    else activeQuickActionIds + feedbackQuickActionId!!
    fun showQuickActionConfirmation(id: String) {
        val label = QuickActionRegistry.definitions.firstOrNull { it.id == id }?.label ?: id
        Toast.makeText(context, stoneResources.getString(R.string.quick_action_activated, label),
            Toast.LENGTH_SHORT).show()
    }
    // ANC propio: aún sin audífonos cableados conectados. Se avisa, no se finge que está activo.
    val openAnc: (() -> Unit)? = if (settingsStore == null) null else {
        { Toast.makeText(context, stoneResources.getString(R.string.anc_coming_soon), Toast.LENGTH_LONG).show() }
    }
    val dispatchQuickAction: (String) -> Unit = { id ->
        // Every shortcut gets immediate visual feedback. Stateful modes remain highlighted by
        // their real state.
        feedbackQuickActionId = id
        showQuickActionConfirmation(id)
        when (id) {
            "audio_mode_battery" -> {
                playbackViewModel?.setPlaybackProfile(AudioMode.BATTERY, HardwareAcceleration.ADAPTIVE)
            }
            "audio_mode_balanced" -> {
                playbackViewModel?.setPlaybackProfile(AudioMode.BALANCED, HardwareAcceleration.AUTOMATIC)
            }
            "audio_mode_hifi" -> {
                playbackViewModel?.setPlaybackProfile(AudioMode.HIFI, HardwareAcceleration.FULL)
            }
            "audio_mode_sleepy" -> {
                playbackViewModel?.setPlaybackProfile(AudioMode.SLEEPY, HardwareAcceleration.ADAPTIVE)
            }
            "audio_mode_sports" -> {
                playbackViewModel?.setPlaybackProfile(AudioMode.SPORTS, HardwareAcceleration.AUTOMATIC)
            }
        }
        quickToolsOpen = false
    }
    val songs = rememberLibrarySongs(state, query, sort, descending)
    BackHandler(enabled = collection != null || query.isNotEmpty()) {
        if (collection != null) collection = null else query = ""
    }
    LibraryLayoutFrame(layout, modifier, sidebar = {
        HomeNavigationRail(headerTools, highlightedQuickActionIds,
            expanded = layout.sidebarWidthDp >= 160f,
            onHome = { tab = LibraryTab.Songs; collection = null; query = ""; onHome() },
            onQuickTools = { quickToolsOpen = true },
            onSettings = { onOpenSettings(); onSettingsSheetVisible(true) }, onAnc = openAnc)
    }, player = { showPanel -> playerContent(showPanel, tab.isVideo) }) {
        val fixedChrome = Modifier.fillMaxWidth().zIndex(1f).background(StonePalette.Background)
        if (layout.sidebar) Box(fixedChrome) {
            LandscapeLibraryHeading(tab, songs.count { !it.isVideo }, state.scanning,
                onFolder, { tab = LibraryTab.Folders; collection = null }, onSort = { sheet = "sort" })
        } else Box(fixedChrome) {
            LibraryHeader(onSettings = { onOpenSettings(); onSettingsSheetVisible(true) },
                quickActions = headerTools, activeQuickActionIds = highlightedQuickActionIds,
                onQuickTools = { quickToolsOpen = true }, onAnc = openAnc, compact = searchCollapsed && query.isEmpty())
        }
        // Search sits under the header and folds away while scrolling down, back on scrolling up.
        AnimatedVisibility(!searchCollapsed || query.isNotEmpty(), fixedChrome,
            enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            LibrarySearch(query) { query = it }
        }
        Box(fixedChrome) { LibraryTabs(tab, landscape = layout.sidebar) { tab = it; collection = null } }
        if (state.scanning || state.loadingMotor) Box(fixedChrome) { SegmentBar(null, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), height = 4.dp) }
        if (state.failed) Row(fixedChrome.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.scan_failed), Modifier.weight(1f),
                color = MaterialTheme.colorScheme.error)
            if (onRetryScan != null) TextButton(onClick = onRetryScan, enabled = !state.scanning) {
                Text(stringResource(R.string.state_retry), color = StonePalette.Yellow)
            }
        } else if (state.unreadableFolders.isNotEmpty()) Box(fixedChrome.clickable(onClick = onFolder)) {
            // Dice qué carpeta falla y cómo arreglarlo; el resto de la biblioteca sí se actualizó.
            Text(stringResource(R.string.scan_folder_unreadable,
                state.unreadableFolders.joinToString(", ") { com.zirakusa.stone.nativeapp.feature.motor.folderLabel(it) }),
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.error)
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().zIndex(0f).nestedScroll(collapseSearch)) {
        // "Cambio de pestaña": the new tab slides in a little from its side while the old one fades.
        AnimatedContent(tab, transitionSpec = {
            val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInHorizontally(tween(TAB_MS)) { direction * it / 10 } + fadeIn(tween(TAB_MS))) togetherWith
                fadeOut(tween(TAB_MS / 2))
        }, label = "library-tab") { shownTab ->
        contentState.SaveableStateProvider("${shownTab.name}:${collection.orEmpty()}") {
        LibraryContent(state, songs, shownTab, collection, { collection = it }, query.isNotEmpty(),
            canPlay, currentId, onPlay, onFolder, Modifier.fillMaxSize(), playlistActions,
            onRemoveFromPlaylist, onDelete, onAudioOnly, onOpenFolders = {
                tab = LibraryTab.Folders
                collection = null
            }, compact = layout.sidebar, onSort = { sheet = "sort" },
            onVideoOptions = onVideoOptions,
            videoLibraryLayout = videoLibraryLayout,
            onVideoLibraryLayoutChange = onVideoLibraryLayoutChange,
            onSetPlaylistCover = onSetPlaylistCover,
            onRestorePlaylistCover = onRestorePlaylistCover,
            selectionActions = selectionActions)
        }
        }
        }
    }
    LibrarySheets(sheet,
        sort, descending, { sort = it; sheet = null }, { descending = !descending },
        { sheet = null }, state.deletedSongs, onRestoreDeleted, onDeletePermanently, onMarkPurged,
        hidden = state.hiddenSongs, showHidden = onShowHidden)
    if (settingsSheetVisible) SettingsPanel(theme, onThemeChange, language, onLanguageChange,
        settingsStore, settingsPage, onSettingsPage, { onSettingsSheetVisible(false) },
        { sheet = it }, playbackViewModel, landscapeLayoutMode = landscapeLayoutMode,
        onLandscapeLayoutChange = onLandscapeLayoutChange, videoScale = videoScale,
        onVideoScaleChange = onVideoScaleChange,
        onVideoControlChange = onVideoControlChange,
        immersiveEnabled = immersiveEnabled,
        onImmersiveEnabledChange = onImmersiveEnabledChange,
        shakeToReport = shakeToReport,
        onShakeToReportChange = onShakeToReportChange)
    if (quickToolsOpen) QuickToolsSheet(headerTools, highlightedQuickActionIds, dispatchQuickAction,
        onTogether = { quickToolsOpen = false; com.zirakusa.stone.nativeapp.playback.together.Together.sheet = true }) {
        quickToolsOpen = false
    }
}

private const val TAB_MS = 200

/**
 * Folds the search bar while the list moves down and brings it back when it moves up (or is pulled
 * at the top). Only real scrolling counts, so a short list never hides it.
 */
@Composable private fun rememberCollapseOnScroll(onCollapse: (Boolean) -> Unit): NestedScrollConnection {
    val update by rememberUpdatedState(onCollapse)
    return remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                when {
                    consumed.y < -6f -> update(true)
                    consumed.y > 6f || available.y > 6f -> update(false)
                }
                return Offset.Zero
            }
        }
    }
}
