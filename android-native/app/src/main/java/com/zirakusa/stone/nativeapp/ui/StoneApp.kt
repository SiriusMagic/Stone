package com.zirakusa.stone.nativeapp.ui

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import com.zirakusa.stone.nativeapp.ui.theme.stoneBackdrop
import android.app.Activity
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.core.LandscapeLayoutMode
import com.zirakusa.stone.core.homeLayout
import com.zirakusa.stone.nativeapp.feature.library.*
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryLayout
import com.zirakusa.stone.nativeapp.feature.settings.feedback.FeedbackKind
import com.zirakusa.stone.nativeapp.feature.settings.feedback.FeedbackReportSheet
import com.zirakusa.stone.nativeapp.feature.player.*
import com.zirakusa.stone.nativeapp.feature.player.lyrics.*
import com.zirakusa.stone.nativeapp.feature.player.sheets.*
import com.zirakusa.stone.nativeapp.feature.player.tags.*
import com.zirakusa.stone.nativeapp.feature.player.video.*
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.playback.StonePlaybackService
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.data.library.artwork.ArtworkLoader
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import kotlinx.coroutines.delay
import com.zirakusa.stone.nativeapp.ui.system.LocalImmersiveSystemBarsController
import com.zirakusa.stone.nativeapp.ui.system.ShakeDetector
import com.zirakusa.stone.nativeapp.ui.system.VolumeOverlay

@Composable fun StoneApp(library: LibraryViewModel = viewModel(), playback: PlaybackViewModel = viewModel(),
    windowOrientation: Int = Configuration.ORIENTATION_UNDEFINED) {
    val context = LocalContext.current
    val systemBarsController = (context as? MainActivity)?.immersiveSystemBars
    val settingsStore = remember(context) { StoneSettingsStore(context.applicationContext) }
    LaunchedEffect(context) { ArtworkLoader.configure(context.applicationContext) }
    val initialSettings = remember(settingsStore) {
        com.zirakusa.stone.nativeapp.ui.theme.StoneLook.load(settingsStore)
        com.zirakusa.stone.nativeapp.playback.control.AudioLevels.load(settingsStore)
        com.zirakusa.stone.nativeapp.automation.ipc.HubIpc.load(context.applicationContext)
        com.zirakusa.stone.nativeapp.automation.activity.ActivityLog.attachOnce(settingsStore)
        com.zirakusa.stone.nativeapp.ui.theme.LauncherIcon.load(context)
        settingsStore.read()
    }
    var theme by rememberSaveable { mutableStateOf(initialSettings.theme) }
    var language by rememberSaveable { mutableStateOf(initialSettings.language) }
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsVisible by rememberSaveable { mutableStateOf(false) }
    var landscapeMode by rememberSaveable { mutableStateOf(com.zirakusa.stone.core.LandscapeLayoutMode.ALWAYS) }
    var videoScale by rememberSaveable { mutableStateOf(VideoScale.fromKey(initialSettings.videoScale)) }
    var videoLibraryLayout by rememberSaveable {
        mutableStateOf(VideoLibraryLayout.fromKey(initialSettings.videoLibraryLayout))
    }
    var immersiveEnabled by rememberSaveable { mutableStateOf(initialSettings.immersiveEnabled) }
    var shakeToReport by rememberSaveable { mutableStateOf(initialSettings.shakeToReport) }
    var shakeReportVisible by rememberSaveable { mutableStateOf(false) }
    var reportScreenshot by rememberSaveable { mutableStateOf<String?>(null) }
    var videoControlRevision by remember { mutableIntStateOf(0) }
    val videoControls = remember(settingsStore, videoControlRevision) {
        VideoControlSettings.from(settingsStore)
    }
    val configurationLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val libraryScreens = rememberSaveableStateHolder()
    val playerSheets = rememberPlayerSheetsState()
    val state by library.state.collectAsStateWithLifecycle()
    val player by playback.state.collectAsStateWithLifecycle()
    AutomationBridge(playback, library, state, player, theme, language,
        onTheme = { theme = it; settingsStore.setTheme(it) },
        onLanguage = { language = it; settingsStore.setLanguage(it); (context as? Activity)?.recreate() },
        videoScale = videoScale.key,
        onVideoScale = { videoScale = VideoScale.fromKey(it); settingsStore.setVideoScale(videoScale.key) })
    val volumeUi by StonePlaybackService.volumeUi.collectAsStateWithLifecycle()
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    // Set by the mini player so the full player grows out of its cover (see zoomFromMiniCover).
    var zoomFromMini by remember { mutableStateOf(false) }
    var recommendationsOpen by rememberSaveable { mutableStateOf(false) }
    var audioOnlyId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastVideoPreviewId by rememberSaveable { mutableStateOf(settingsStore.lastVideoPreviewId()) }
    var artistDestination by rememberSaveable { mutableStateOf<String?>(null) }
    var lastRecordedId by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(player.favorite, player.currentId) { library.syncFavorites() }
    LaunchedEffect(player.currentId, state.songs) {
        if (player.currentId.isNotEmpty() && player.currentId != lastRecordedId) {
            state.songs.find { it.id == player.currentId }?.let { library.recordPlay(it); lastRecordedId = it.id }
        }
    }
    val playSong: (com.zirakusa.stone.core.Song, List<com.zirakusa.stone.core.Song>) -> Unit = { song, songs ->
        audioOnlyId = null
        if (song.isVideo) {
            lastVideoPreviewId = song.id
            settingsStore.setLastVideoPreviewId(song.id)
        }
        playback.play(song, songs)
    }
    // «Abrir con Stone» from another app: play it at once in the full player, even if it is not in the library.
    var externalSong by remember { mutableStateOf<com.zirakusa.stone.core.Song?>(null) }
    val opened = com.zirakusa.stone.nativeapp.playback.ExternalOpen.pending
    LaunchedEffect(opened) {
        opened?.let { song ->
            externalSong = song; playSong(song, listOf(song)); playerOpen = true
            com.zirakusa.stone.nativeapp.playback.ExternalOpen.consume()
        }
    }
    // An assistant's order (FAMILIA.md §10): play once the library is there, also when Stone was closed.
    val asked = com.zirakusa.stone.nativeapp.playback.ExternalOpen.request
    LaunchedEffect(asked, state.songs.size) {
        val request = asked ?: return@LaunchedEffect
        if (state.songs.isEmpty()) return@LaunchedEffect
        val list = when (request) {
            is com.zirakusa.stone.nativeapp.playback.ExternalOpen.Request.Search ->
                com.zirakusa.stone.core.VoicePlay.search(state.songs, request.query, System.currentTimeMillis())
                    .ifEmpty { com.zirakusa.stone.core.VoicePlay.shuffled(state.songs, System.currentTimeMillis()) }
            com.zirakusa.stone.nativeapp.playback.ExternalOpen.Request.Daily ->
                com.zirakusa.stone.core.VoicePlay.daily(state.songs, state.playCounts, state.favoriteIds, java.time.LocalDate.now())
        }
        com.zirakusa.stone.nativeapp.playback.ExternalOpen.consumeRequest()
        list.firstOrNull()?.let { playSong(it, list) }
    }
    SideEffect { com.zirakusa.stone.nativeapp.feature.player.sheets.AudioOnlySelection.id = audioOnlyId }
    val currentSong = (state.songs.find { it.id == player.currentId } ?: externalSong?.takeIf { it.id == player.currentId })?.let { song ->
        if (song.id == audioOnlyId && song.isVideo) song.copy(isVideo = false) else song
    }
    val videoPreviewSong = currentSong?.takeIf { it.isVideo }
        ?: state.songs.find { it.id == lastVideoPreviewId && it.isVideo }
    val videoSongs = remember(state.songs) { state.songs.filter { it.isVideo } }
    val closeMiniOptions = {
        playerSheets.optionsVisible = false
        playerSheets.optionsSidePanel = false
        playerSheets.optionsSong = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        it?.let(library::selectFolder)
    }
    // First launch shows the welcome (language, then permissions) over the app, so the
    // library underneath loads and scans as soon as media access is granted.
    // Earlier versions asked for media access directly: those users skip the welcome.
    var onboardingDone by rememberSaveable {
        mutableStateOf(settingsStore.onboardingDone() || settingsStore.mediaPermissionAsked())
    }
    // Motor (obligatorio): elegir carpeta de destino y convertir la música. Lo nuevo se convierte solo al abrir.
    val motorState by com.zirakusa.stone.nativeapp.data.library.convert.LibraryConverter.state.collectAsStateWithLifecycle()
    var motorFolder by remember { mutableStateOf(settingsStore.motorFolder()) }
    var motorPendingFolder by rememberSaveable { mutableStateOf("") }
    var motorQuality by rememberSaveable { mutableIntStateOf(settingsStore.motorQuality()) }
    var motorWatching by rememberSaveable { mutableStateOf(false) }
    /** La persona cerró la barra de estado del motor para esta fase; vuelve a salir cuando la fase cambia. */
    var motorBarHiddenFor by remember { mutableStateOf<com.zirakusa.stone.nativeapp.data.library.convert.ConversionState.Phase?>(null) }
    val motorPicker = com.zirakusa.stone.nativeapp.feature.motor.rememberMotorFolderPicker(context, null) { motorPendingFolder = it }
    LaunchedEffect(motorFolder, state.songs) {
        if (com.zirakusa.stone.nativeapp.motor.MotorNative.available && !motorState.running &&
            com.zirakusa.stone.core.MotorSync.shouldConvert(motorFolder, state.songs, settingsStore.motorSignature()))
            com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.start(context, state.songs)
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, library) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) library.onForeground()
            if (event == Lifecycle.Event.ON_STOP) { library.onBackground(); playback.persist() }
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) library.onForeground()
        onDispose { owner.lifecycle.removeObserver(observer); library.onBackground(); playback.persist() }
    }
    DisposableEffect(owner, shakeToReport) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val detector = if (shakeToReport && sensor != null) ShakeDetector(onShake = {
            // Capture first, then open the sheet, so the screenshot shows the problem.
            if (!shakeReportVisible) com.zirakusa.stone.nativeapp.feature.settings.feedback.ReportScreenshot
                .capture(context) { uri -> reportScreenshot = uri?.toString(); shakeReportVisible = true }
        }) else null
        fun register() {
            if (detector != null && sensor != null) {
                sensorManager.registerListener(detector, sensor, SensorManager.SENSOR_DELAY_UI)
            }
        }
        fun unregister() {
            if (detector != null) sensorManager?.unregisterListener(detector)
        }
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(lifecycleObserver)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) register()
        onDispose {
            owner.lifecycle.removeObserver(lifecycleObserver)
            unregister()
        }
    }
    StoneTheme(theme) {
    CompositionLocalProvider(LocalImmersiveSystemBarsController provides systemBarsController) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // BoxWithConstraints is the source of truth for split-screen/freeform
    // windows. The explicit Activity value covers devices that handle rotation
    // through configChanges and do not refresh LocalConfiguration immediately.
    val landscape = maxWidth > maxHeight || windowOrientation == Configuration.ORIENTATION_LANDSCAPE ||
        (windowOrientation == Configuration.ORIENTATION_UNDEFINED && configurationLandscape)
    val layout = homeLayout(maxWidth.value, landscape, playerOpen, currentSong?.isVideo == true,
        landscapeMode)
    // One global setting controls the Activity, library, players, settings and
    // every registered Compose window. It must not depend on the current tab
    // or player layout.
    val immersiveRequest = immersiveEnabled
    LaunchedEffect(systemBarsController, immersiveRequest) {
        systemBarsController?.setImmersiveEnabled(immersiveRequest)
    }
    val systemBarsVisible = systemBarsController?.systemBarsVisible == true
    val imeVisible = systemBarsController?.imeVisible == true
    val useSystemInsets = !immersiveRequest || systemBarsVisible || imeVisible
    val appContentModifier = Modifier.fillMaxSize().then(
        if (useSystemInsets) Modifier.windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        else Modifier
    )
    val backgroundImage by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,
        com.zirakusa.stone.nativeapp.ui.theme.StoneLook.backgroundImage) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.zirakusa.stone.nativeapp.data.persistence.LookImages.load(
                com.zirakusa.stone.nativeapp.ui.theme.StoneLook.backgroundImage, 1600)?.asImageBitmap()
        }
    }
    Box(Modifier.fillMaxSize().stoneBackdrop(backgroundImage).then(appContentModifier)) {
    var miniPlayerHeightPx by remember { mutableIntStateOf(0) }
    val miniPlayerHeight = with(LocalDensity.current) { miniPlayerHeightPx.toDp() }
    LaunchedEffect(landscape, layout.fullPlayer, playerSheets.optionsSidePanel) {
        if (layout.fullPlayer || (!landscape && playerSheets.optionsSidePanel)) closeMiniOptions()
    }
    Scaffold(containerColor = Color.Transparent, contentColor = Color.White, contentWindowInsets = if (useSystemInsets)
        WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical)
        else WindowInsets(0, 0, 0, 0)) { padding ->
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(padding)
            .padding(bottom = if (layout.showMiniPlayer) miniPlayerHeight else 0.dp)) {
            if (player.failed) PlaybackErrorBanner(
                player.error.ifEmpty { stringResource(if (player.ready) R.string.playback_failed
                    else R.string.playback_connect_failed) }, playback::dismissError)
            if (layout.fullPlayer) PlayerScreen(player, currentSong, playback,
                { playerOpen = false }, library::delete, { library.refresh() },
                state.playlists, library::createPlaylist, library::addToPlaylist,
                Modifier.weight(1f).zoomFromMiniCover(zoomFromMini) { zoomFromMini = false },
                onArtist = {
                    artistDestination = player.artist
                    playerOpen = false
                }, onRecommendations = { recommendationsOpen = true }, onAudioOnly = { song ->
                    audioOnlyId = song.id
                    playback.play(song.copy(isVideo = false), state.songs)
                    playerOpen = true
                }, sheets = playerSheets, videoScale = videoScale,
                videoControls = videoControls,
                onVideoScaleChange = {
                    videoScale = it
                    settingsStore.setVideoScale(it.key)
                })
            else libraryScreens.SaveableStateProvider("library") {
            LibraryScreen(state, player.ready, { picker.launch(null) },
                playSong, Modifier.weight(1f), player.currentId, library::createPlaylist,
                library::removeFromPlaylist, library::restoreDeleted,
                onDeletePermanently = library::deletePermanently,
                onMarkPurged = library::markPurged,
                selectionActions = remember(library, playback) {
                    com.zirakusa.stone.nativeapp.feature.library.components.LibrarySelectionActions(
                        library::addToPlaylist, playback::playNext, { library.refresh() })
                },
                onAudioOnly = { song ->
                    audioOnlyId = song.id
                    playback.play(song.copy(isVideo = false), state.songs)
                    playerOpen = true
                },
                onVideoOptions = { selected ->
                    playerSheets.optionsSong = selected
                    playerSheets.optionsSidePanel = landscape && !layout.fullPlayer
                    playerSheets.optionsVisible = true
                },
                onSetPlaylistCover = library::setPlaylistCoverFromUri,
                onRestorePlaylistCover = library::restorePlaylistCover,
                shakeToReport = shakeToReport,
                onShakeToReportChange = {
                    shakeToReport = it
                    settingsStore.setShakeToReport(it)
                },
                onOpenSettings = { settingsPage = null }, theme = theme,
                onThemeChange = { theme = it; settingsStore.setTheme(it); (context as? Activity)?.recreate() }, language = language,
                onLanguageChange = { language = it; settingsStore.setLanguage(it); (context as? Activity)?.recreate() },
                settingsStore = settingsStore, settingsPage = settingsPage,
                onSettingsPage = { settingsPage = it }, playbackViewModel = playback,
                settingsSheetVisible = settingsVisible, onSettingsSheetVisible = {
                    settingsVisible = it
                    if (!it) settingsPage = null
                }, artistDestination = artistDestination,
                onArtistDestinationConsumed = { artistDestination = null },
                onDelete = { song -> playback.remove(song.id); library.delete(song) },
                layout = layout, landscapeLayoutMode = landscapeMode,
                onLandscapeLayoutChange = {
                    settingsStore.setLandscapeLayoutMode(it)
                    landscapeMode = it
                    settingsVisible = false
                    settingsPage = null
                },
                videoScale = videoScale,
                onVideoScaleChange = {
                    videoScale = it
                    settingsStore.setVideoScale(it.key)
                },
                onVideoControlChange = { videoControlRevision++ },
                videoLibraryLayout = videoLibraryLayout,
                onVideoLibraryLayoutChange = {
                    videoLibraryLayout = it
                    settingsStore.setVideoLibraryLayout(it.key)
                },
                immersiveEnabled = immersiveEnabled,
                onImmersiveEnabledChange = {
                    immersiveEnabled = it
                    settingsStore.setImmersiveEnabled(it)
                },
                onHome = { playerOpen = false },
                playerContent = { showPanel, videoTab ->
                    LibraryPlaybackPane(showPanel, player, currentSong, playback, playerSheets,
                        onOpen = if (landscapeMode == LandscapeLayoutMode.LIBRARY_ONLY ||
                            videoTab || currentSong?.isVideo == true)
                            ({ playerOpen = true }) else null,
                        state.playlists, library::createPlaylist, library::addToPlaylist, library::delete,
                        onMetadataChanged = { library.refresh() },
                        optionsAsSidePanel = landscape && !layout.fullPlayer,
                        videoTab = videoTab,
                        videoPreviewSong = videoPreviewSong,
                        videoControls = videoControls,
                        onSelectVideo = { selected -> playSong(selected, videoSongs) },
                        onAudioOnly = { song ->
                            audioOnlyId = song.id
                            playback.play(song.copy(isVideo = false), state.songs)
                            playerOpen = true
                        },
                        videoScale = videoScale,
                        onVideoScaleChange = {
                            videoScale = it
                            settingsStore.setVideoScale(it.key)
                        })
                })
            }
        }
        if (recommendationsOpen) {
            val tint = com.zirakusa.stone.nativeapp.feature.player.rememberSongTint(currentSong)
            val picks = remember(currentSong?.id, state.songs.size, player.queue.size) {
                com.zirakusa.stone.nativeapp.feature.player.sheets.recommendations(state.songs, currentSong,
                    player.queue.mapTo(HashSet()) { it.id }, state.playCounts, state.favoriteIds)
            }
            com.zirakusa.stone.nativeapp.feature.player.sheets.RecommendationsSheet(picks, tint,
                onPlay = { song -> playback.play(song, picks); recommendationsOpen = false },
                onPlayNext = { song -> playback.playNext(listOf(song)) },
                onClose = { recommendationsOpen = false })
        }
        if (layout.showMiniPlayer) {
            val miniContainerModifier = Modifier.fillMaxSize().then(
                if (immersiveRequest) Modifier else Modifier.navigationBarsPadding()
            )
            Box(miniContainerModifier) {
                MiniPlayer(
                    state = player,
                    open = { zoomFromMini = true; playerOpen = true },
                    toggle = playback::toggle,
                    song = currentSong,
                    previous = playback::previous,
                    next = playback::next,
                    onPlayMode = { cyclePlayMode(context, player, playback) },
                    onSwipeUp = { recommendationsOpen = true },
                    progress = { playback.progress().let { (position, duration) ->
                        if (duration > 0) position.toFloat() / duration else 0f } },
                    modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged {
                        miniPlayerHeightPx = it.height
                    }
                )
            }
        }
        if (shakeReportVisible) FeedbackReportSheet(
            initialKind = FeedbackKind.BUG,
            screenLabel = if (layout.fullPlayer) "Reproductor" else "Biblioteca",
            initialAttachments = listOfNotNull(reportScreenshot?.let(android.net.Uri::parse)),
            close = { shakeReportVisible = false; reportScreenshot = null }
        )
        }
    }
    if (landscape && !layout.fullPlayer && playerSheets.optionsVisible &&
        playerSheets.optionsSidePanel) {
        val optionsTarget = playerSheets.optionsSong ?: currentSong
        MiniPlayerOptionsPanel(
            state = player,
            song = optionsTarget,
            onClose = closeMiniOptions,
            minWidth = maxOf(300f, layout.playerWidthDp + 16f).dp,
            onSelect = { selected ->
                val target = playerSheets.optionsSong ?: currentSong
                closeMiniOptions()
                selectPlayerTool(context, playerSheets, selected, target, playback)
            },
            extraActions = buildList {
                if (optionsTarget?.isVideo == true) add(PlayerOptionExtra(Icons.Default.Headphones, R.string.audio_only) {
                    val target = playerSheets.optionsSong ?: currentSong
                    closeMiniOptions()
                    target?.let { video ->
                        audioOnlyId = video.id
                        playback.play(video.copy(isVideo = false), state.songs)
                        playerOpen = true
                    }
                })
                add(PlayerOptionExtra(Icons.Default.QueueMusic, R.string.queue) {
                    closeMiniOptions()
                    playerSheets.queueVisible = true
                })
                add(PlayerOptionExtra(Icons.Default.Tune, R.string.settings_playback) {
                    closeMiniOptions()
                    settingsPage = "playback"
                    settingsVisible = true
                })
                add(PlayerOptionExtra(Icons.Default.Settings, R.string.settings) {
                    closeMiniOptions()
                    settingsPage = null
                    settingsVisible = true
                })
            },
            immersive = immersiveRequest
        )
    }
        androidx.compose.animation.AnimatedVisibility(volumeUi.visible,
            Modifier.align(Alignment.TopCenter).padding(top = 38.dp),
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(150)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(150)) { -it / 2 },
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(150)) +
                androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(150)) { -it }) {
            LaunchedEffect(volumeUi.revision) {
                delay(1800)
                StonePlaybackService.hideVolumeOverlay(volumeUi.revision)
            }
            VolumeOverlay(volumeUi, onDismiss = { StonePlaybackService.hideVolumeOverlay(volumeUi.revision) })
        }
        // Conversión al motor siempre visible fuera de su pantalla: barra de progreso, pausa o error con su motivo.
        val motorKind = com.zirakusa.stone.nativeapp.feature.motor.rememberMotorKind(motorState)
        if (onboardingDone && motorFolder.isNotEmpty() && !motorWatching && motorBarHiddenFor != motorState.phase)
            com.zirakusa.stone.nativeapp.feature.motor.MotorStatusCard(motorState, motorKind,
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
                onOpen = {
                    if (motorState.running) motorWatching = true
                    else { settingsPage = "motor"; settingsVisible = true }
                },
                onPause = { com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.pause(context) },
                onRetry = { motorBarHiddenFor = null; com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.start(context, state.songs) },
                onHide = { motorBarHiddenFor = motorState.phase })
        if (!onboardingDone) com.zirakusa.stone.nativeapp.feature.onboarding.OnboardingScreen(language,
            onLanguage = { language = it; settingsStore.setLanguage(it); (context as? Activity)?.recreate() }) {
            settingsStore.setLanguage(language)
            settingsStore.setMediaPermissionAsked()
            settingsStore.setOnboardingDone()
            onboardingDone = true
        }
        else if (com.zirakusa.stone.nativeapp.motor.MotorNative.available && (motorFolder.isEmpty() || motorWatching))
            com.zirakusa.stone.nativeapp.feature.motor.MotorScreen(motorPendingFolder.ifEmpty { motorFolder }, motorQuality,
                remember(state.songs) { state.songs.sumOf { if (it.isVideo) 0L else it.durationMs } }, motorState,
                onPickFolder = { motorPicker.launch(null) },
                onQuality = { motorQuality = it },
                onStart = {
                    // «Empezar» arranca de verdad: sin depender de la firma guardada (una pasada vacía no la deja).
                    val chosen = motorPendingFolder.ifEmpty { motorFolder }
                    settingsStore.setMotorFolder(chosen)
                    settingsStore.setMotorQuality(motorQuality)
                    settingsStore.setMotorSignature("")
                    motorWatching = true
                    motorFolder = chosen
                    com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.start(context, state.songs)
                },
                onHide = { motorWatching = false })
    } } } }
}

/** Mini player button: repeat all → repeat one → shuffle all, with a short notice of the new mode. */
private fun cyclePlayMode(context: android.content.Context, state: com.zirakusa.stone.nativeapp.playback.control.PlaybackState,
    playback: com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel) {
    val label = when {
        state.shuffle -> { playback.setShuffle(false); playback.setRepeat(com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.REPEAT_MODE_ALL); R.string.play_mode_all }
        state.repeat == com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.REPEAT_MODE_ONE -> {
            playback.setRepeat(com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.REPEAT_MODE_ALL); playback.setShuffle(true); R.string.play_mode_shuffle
        }
        else -> { playback.setShuffle(false); playback.setRepeat(com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.REPEAT_MODE_ONE); R.string.play_mode_one }
    }
    android.widget.Toast.makeText(context, label, android.widget.Toast.LENGTH_SHORT).show()
}

/**
 * "Zoom desde el icono": the full player grows out of the mini player's cover (bottom left) in a
 * quarter of a second. Only the opening animates; closing is immediate, so Android's back gesture
 * and its own preview are never fighting an animation.
 */
@Composable private fun Modifier.zoomFromMiniCover(active: Boolean, done: () -> Unit): Modifier {
    val progress = remember { androidx.compose.animation.core.Animatable(if (active) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) progress.animateTo(1f, androidx.compose.animation.core.tween(240,
            easing = androidx.compose.animation.core.FastOutSlowInEasing))
        done()
    }
    return graphicsLayer {
        val t = progress.value
        scaleX = .82f + .18f * t; scaleY = .82f + .18f * t
        alpha = (t * 1.6f).coerceAtMost(1f)
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.12f, .96f)
    }
}

/** Aviso rojo de reproducción: dice el motivo real y se cierra con ×. */
@Composable
private fun PlaybackErrorBanner(message: String, onDismiss: () -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(message, Modifier.weight(1f), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        androidx.compose.material3.IconButton(onClick = onDismiss) {
            androidx.compose.material3.Icon(Icons.Filled.Close,
                stringResource(R.string.close), tint = MaterialTheme.colorScheme.error)
        }
    }
}
