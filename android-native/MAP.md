# Mapa de código de Stone (Android)

Generado por `tools/update_map.py`. Lee este mapa, abre solo el archivo que necesitas y,
si es grande, busca con grep la función antes de leerlo entero.

## app/
- `MainActivity.kt` (117) Volume keys drive Stone's own overlay;

## app/automation/actions
- `AutomationHost.kt` (71) What the running app offers to automation.
- `MetadataBatch.kt` (127) One item of a batch:
- `MetadataEdits.kt` (177) Tag, lyrics and cover edits made by agents.
- `StoneAction.kt` (85) How dangerous an action is;
- `StoneActions.kt` (179) Catalogue of Stone actions, grouped by domain:
- `StoneAgentActions.kt` (41) Tools that help agents help themselves:
- `StoneAutomation.kt` (156) A CRITICAL action waiting for the user's answer on screen.
- `StoneBulkActions.kt` (81) Many songs at once:
- `StoneGuide.kt` (55) Discovery help for agents:
- `StoneJobs.kt` (127) Background batches for agents.
- `StoneLibraryEditActions.kt` (161) Bulk tools:
- `StoneLookActions.kt` (100) Appearance and settings actions:
- `StoneMediaActions.kt` (218) Queue, equalizer, video and library-view actions (added in 1.6.7).
- `StoneMetadataActions.kt` (143) Tags, lyrics and covers of songs and videos:
- `StoneMotorActions.kt` (74) El motor Rust:
- `StoneSettingsActions.kt` (118) Favourites by id, playlist management, audio levels and the remaining Ajustes switches.
- `StoneSolutions.kt` (104) Dictionary of solutions for agents, like a skill they can look up:

## app/automation/activity
- `ActivityLog.kt` (74) Keeps the tool calls on the phone, so the last calls and their errors are still there after Stone is closed and an agent can read them with stone_acti

## app/automation/auth
- `AccessMode.kt` (17) What a caller may do (Arka has WRITE).
- `AuthContext.kt` (22) Who is making the request being executed:

## app/automation/gosbi
- `GosbiContract.kt` (19) Paths for the shared Gosbi folder of Stone.
- `GosbiWatcher.kt` (77) Watches Downloads/gosbi/stone/ for command.json written by the hub.
- `GosbiWriter.kt` (33) Writes the music library to Downloads/gosbi/stone/library.json atomically.

## app/automation/ipc
- `HubIpc.kt` (174) Copy of `familia` › hub (Inicio repo), the same in every app of the family;
- `StoneMcp.kt` (101) Stone's tools for Arka (Gateway Hub):

## app/data/library
- `NotificationAlarmReceiver.kt` (21) Fires the scheduled summary / reminder, and restores the alarms after a reboot or update.

## app/data/library/artwork
- `ArtworkLoader.kt` (180) Only visible artwork is loaded.
- `CoverDownloader.kt` (78) Downloads a cover image from the internet (https only) and returns it as a JPEG of at most 1600 px, ready to embed in a file.

## app/data/library/convert
- `ConversionService.kt` (167) Convierte la biblioteca en segundo plano, con una notificación de progreso, aunque la persona salga de Stone.
- `LibraryConverter.kt` (244) Progreso de la conversión, compartido por la pantalla de carga, Ajustes, la notificación y el MCP.
- `Mmpt2Converter.kt` (194) Reglas puras del convertidor (sin Android):
- `Mmpt2Songs.kt` (71) Canciones `.mmpt2` de la carpeta de destino de Ajustes › Convertidor.
- `MotorLibrary.kt` (75) Dada una canción (su `content://` original), abre lo que el motor debe reproducir:
- `MotorSongs.kt` (118) «Cargar música de la carpeta»:
- `SafFolder.kt` (70) Una carpeta elegida con el selector de Android.

## app/data/library/lyrics
- `EmbeddedLyricsReader.kt` (91) Lyrics embedded in the file:
- `LrcLibClient.kt` (66) Lyrics found online:
- `LyricsIndex.kt` (77) Which songs have lyrics, for the "LETRAS" badge, the "Con letras" list and sorting.
- `LyricsMatcher.kt` (61) What to search for a song:
- `LyricsOverrides.kt` (39) User-entered lyrics are durable data and intentionally live outside the disposable library cache.
- `LyricsTextCleaner.kt` (27) Cleans lyrics copied from a web page:

## app/data/library/notifications
- `NewFilesNotifier.kt` (96) "Notificación de nuevos archivos":
- `NotificationScheduler.kt` (51) Ajustes › Notificaciones:

## app/data/library/scan
- `DeviceMediaScanner.kt` (84) Runtime permission needed to read every song and video indexed by Android.
- `FolderScanner.kt` (77) Uses Stone's selected SAF folder;
- `ImportedLibraryStore.kt` (39) Legacy app-private media index kept so imports from older releases remain playable.
- `LanguageFiller.kt` (34) Adds the language to the songs Android's media index gives (it has no language column).
- `LibraryCache.kt` (64) Disposable index only;
- `LibraryRepository.kt` (137) Whole-device scanning is on and Android granted the media permission.
- `NotMusic.kt` (16) Files other apps leave in Android's media index that are not music, such as their automatic backups ("AutoBackup_20261115_205503821", album "All data
- `SongJson.kt` (59) Stable representation shared by the library cache and legacy app-private media index.

## app/data/library/tags
- `AudioMetadataReader.kt` (37) Port of Stone's metadata reader, without its React Native bridge.
- `AudioTagEditor.kt` (94) New front cover (JPEG/PNG bytes) or null to keep the current one.
- `AudioTagWriters.kt` (261) Pure tag builders (no I/O) so they can be unit tested.
- `EditJournal.kt` (73) What a tag, lyrics or cover edit replaced, so it can be undone.
- `LanguageTagReader.kt` (103) The language tag of a song, read from the start of its file:
- `MediaFileIo.kt` (175) Shared file access for the tag editors.
- `Mp4Atoms.kt` (196) Pure MP4 box logic for metadata editing.
- `Mp4MetadataWriter.kt` (177) Streams an MP4/M4V edit without loading the media into memory.
- `TagSuggestions.kt` (34) A possible set of tags for a song, with how sure Stone is that it is the same song (0-1).
- `TitleCleaner.kt` (43) Leaves only the real song title in names copied from YouTube and similar sites:
- `VideoMetadata.kt` (284) Comma separated keywords, stored as the MP4 `keyw` tag.

## app/data/library/user
- `LibraryUserStore.kt` (70) One database read, with no zero-count entries retained in the UI state.
- `PlaylistCoverStore.kt` (72) Copies selected playlist artwork into app-private storage so it remains available later.
- `RenameTemplate.kt` (50) Values a rename template can use for one item.
- `SongActions.kt` (124) Shares several songs or videos in one chooser.
- `SongDispositionStore.kt` (27) Ids whose file was removed from the device;
- `SongFileDeleter.kt` (30) Removes the physical media file.

## app/data/library/web
- `WebPacer.kt` (83) The service said "too many requests" (HTTP 429);

## app/data/persistence
- `CrashLog.kt` (43) Keeps the last crash on the phone ("Stone se detuvo"), so it can be read and sent from Ajustes › Diagnóstico.
- `LookImages.kt` (42) Private copies of images chosen in Personalizado (background, avatar, shortcut icon).
- `PlaybackDataStore.kt` (52) Optional extracted cover used to rebuild system media artwork after restart.
- `StoneDatabase.kt` (91) Versioned source of truth for user-created Stone data.
- `StoneSettings.kt` (148) Last custom duration chosen in the sleep timer (minutes).

## app/feature/library
- `LibraryOrdering.kt` (60) Ascending:
- `LibraryScreen.kt` (251) Folds the search bar while the list moves down and brings it back when it moves up (or is pulled at the top).
- `LibraryViewModel.kt` (199) Refreshes which songs have lyrics (background, cached per file).
- `LibraryViewState.kt` (17) Library order shared by the sort sheet and automation (MCP mode), so both stay in sync.
- `QuickActions.kt` (35) "Herramientas rápidas":

## app/feature/library/components
- `AlbumCard.kt` (57)
- `ArtistCard.kt` (54)
- `GenreCards.kt` (44) Card colours;
- `GenreSort.kt` (43) The orders of «Géneros»:
- `HomeNavigationRail.kt` (72) Landscape rail, as clean as the portrait header:
- `LandscapeLibraryHeading.kt` (35)
- `LayoutSelector.kt` (68) Order of the single layout button:
- `LibraryContent.kt` (246) Callbacks used by long-press selection in the library lists.
- `LibraryEmptyState.kt` (23)
- `LibraryHeader.kt` (55) Only three things on top:
- `LibraryLayoutFrame.kt` (27) One content call site keeps the library alive when its surrounding layout changes.
- `LibrarySearch.kt` (44)
- `LibrarySelection.kt` (87) "N seleccionado" header with back and select-all, shown after a long press.
- `LibrarySheets.kt` (59)
- `LibrarySongRow.kt` (83) Songs sit straight on the background;
- `LibraryTabs.kt` (86) Videos holds every video;
- `PlaylistCards.kt` (93) Icon and tint in front of a smart playlist title.
- `PlaylistLibrary.kt` (117)
- `QuickToolsSheet.kt` (78) The header's wave button:
- `RecentlyDeletedSheet.kt` (172) Trash:
- `SelectionBadge.kt` (50) Selection mark on a card:
- `SongGridCard.kt` (41) Song card of the "Grande" layout:

## app/feature/library/video
- `VideoGridCard.kt` (213)
- `VideoLibraryContent.kt` (129)
- `VideoLibraryLayout.kt` (16) Presentation used by the portrait video library.
- `VideoSelection.kt` (60) Long-press selection for video grids/lists (Videos, Shorts, Movies).

## app/feature/motor
- `MotorLoading.kt` (114) La pantalla de carga:
- `MotorSettings.kt` (102) Ajustes › Convertidor:
- `MotorStatusBar.kt` (149) Estado de la conversión ahora:

## app/feature/onboarding
- `OnboardingScreen.kt` (91) First launch, drawn over the app so the library underneath is already loading:

## app/feature/player
- `ActivityLookup.kt` (13) The Activity behind a Compose context (rotation, brightness, picture-in-picture).
- `CompactPlayerControls.kt` (88)
- `LandscapePlayerPanel.kt` (90)
- `LandscapeVinylPlayer.kt` (194) One full turn of the record moves the song this far (like scratching a real vinyl).
- `LibraryPlaybackPane.kt` (79)
- `MiniPlayer.kt` (149)
- `MiniPlayerOptionsPanel.kt` (70) Right-side options panel used only by the horizontal mini player.
- `PlayerArtwork.kt` (63) Cover in the portrait player, in the shape chosen in Ajustes › Personalizado:
- `PlayerBackdrop.kt` (65) Two colours of a cover:
- `PlayerProgress.kt` (107)
- `PlayerScreen.kt` (234) Horizontal swipe changes tracks;
- `PlayerTransport.kt` (78) Shuffle · previous · PLAY · next · repeat.
- `SongTint.kt` (32) Colour taken from the current song's artwork, used by the queue and option sheets.

## app/feature/player/lyrics
- `LyricPhrase.kt` (45) One phrase on a single line, left aligned (or centred, in the player's glass pill).
- `LyricsAutoSearch.kt` (67) "Buscar automáticamente":
- `LyricsClock.kt` (90) The song's lyrics:
- `LyricsFileSync.kt` (45) Copies saved lyrics into the song file itself (MP3 USLT, FLAC LYRICS, M4A ©lyr), so they travel with the file when it is shared or opened in another p
- `LyricsSearchBrowser.kt` (118) Search engines offered as chips;
- `LyricsSheet.kt` (227)
- `LyricsWebExtractor.kt` (60) Finds the lyrics on the page open in the lyrics browser.
- `PlayerLyricChip.kt` (88) Compact lyric window under the player controls:

## app/feature/player/sheets
- `PlayerSheetsHost.kt` (87) Shared by the full player and the home dock;
- `PlayerSheetsState.kt` (37) Item whose shared options menu is open;
- `PlayerToolsSheets.kt` (379) Song currently played as audio only;
- `QueueSheet.kt` (240) The library's small "LETRAS" badge, in front of the subtitle of songs that have lyrics.
- `RecommendationsSheet.kt` (80) Songs to play after [current]:
- `SleepTimerSheet.kt` (134) Preset durations offered in the sheet (0 = off).

## app/feature/player/tags
- `AudioTagEditorSheet.kt` (157) "Editar etiquetas":
- `MediaWriteGate.kt` (35) Runs a write action on a media file, first asking Android for write consent when the file comes from the device-wide MediaStore index (Android 11+).
- `TagEditorParts.kt` (97) Full-screen editor frame:
- `TagSuggestDialog.kt` (82) Results of "Completar etiquetas":
- `VideoTagEditorSheet.kt` (157) "Editar información de video":

## app/feature/player/video
- `LandscapeVideoChrome.kt` (159) Which right-hand panel is open over the landscape video.
- `LandscapeVideoPreviewPanel.kt` (307) Video-specific preview used by the horizontal library layout.
- `PortraitVideoChrome.kt` (118) Portrait video controls:
- `StoneVideoView.kt` (102) Donde el motor pinta el video:
- `VideoControlPreferences.kt` (77) Secondary actions that can be shown below a video preview or player.
- `VideoControlRow.kt` (98) Renders the user-configurable secondary video actions in their saved order.
- `VideoGestures.kt` (220) Handles vertical brightness/volume adjustments and horizontal track changes.
- `VideoOptionsSheet.kt` (125) Video ⋮ menu.
- `VideoPlayers.kt` (82) Controls stay visible;
- `VideoPreferences.kt` (64) How the video is fitted inside its available bounds.
- `VideoSidePanels.kt` (145) ⋮ menu of the landscape video:
- `VideoTimeline.kt` (140) A bounded, YouTube-like preview strip.

## app/feature/settings
- `AudioLevelSettings.kt` (115) The «in range» green of the loudness readings.
- `HubIpcSettings.kt` (99) Ajustes › «Conexión IPC con Gateway Hub» (FAMILIA.md §3):
- `LegalScreens.kt` (59) Where "Calificarnos" sends people until Stone is on Google Play.
- `LibraryScanSettings.kt` (62) Whole-device scanning (MediaStore + permission) and automatic rescans on open.
- `NotificationSettings.kt` (109) Ajustes › Notificaciones, in one place:
- `ReorderButton.kt` (72) A tap moves once;
- `SettingsMiscDetails.kt` (74)
- `SettingsParts.kt` (42)
- `SettingsPlaybackDetails.kt` (190)
- `SettingsScreens.kt` (263) Languages Stone ships complete translations for (names in their own language).
- `SystemDiagnosticsDetail.kt` (227)
- `TransitionSettings.kt` (40) Reproducción sin pausas and Crossfade switches;
- `VideoControlSettings.kt` (80)

## app/feature/settings/feedback
- `CrashReportCard.kt` (41) Ajustes › Diagnóstico:
- `FeedbackFormParts.kt` (117) Visual pieces of the feedback form;
- `FeedbackReport.kt` (166)
- `ReportScreenshot.kt` (58) Captures what the user is looking at when they ask to report a problem, so they don't have to take a screenshot and attach it from the gallery.

## app/feature/settings/look
- `LookArtworkShape.kt` (64) The three shapes offered;
- `LookBackgroundEditor.kt` (67) Background photo options:
- `LookColorEditor.kt` (58) Mixer for the free accent colour:
- `LookColorPalette.kt` (51) Touch palette:
- `LookPreview.kt` (69) Live preview at the top of Personalizado:
- `LookSettings.kt` (188) Ajustes › Temas y personalización:
- `LookSettingsParts.kt` (96) Small building blocks shared by the Personalizado screens.
- `ThemeExtras.kt` (58) Top of "Temas y personalización":

## app/motor
- `MotorNative.kt` (82) Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`).

## app/playback
- `ExternalOpen.kt` (59) «Abrir con Stone» from another app (Luma, a file manager):
- `StonePlaybackService.kt` (443) Sole owner of playback:
- `StoneWidgetProvider.kt` (131) Home-screen player (4×2):
- `WidgetLook.kt` (49) Colours and states of the home-screen widget, kept apart from RemoteViews so they can be tested.

## app/playback/audio
- `AndroidVolumeMapper.kt` (33) Conversion between Android's discrete STREAM_MUSIC levels and Stone's native 0..100% display.
- `AudioGenreAnalyzer.kt` (49) On-demand metadata classifier.
- `GenreEqualizer.kt` (45) Equalizer by genre:
- `PlaybackEqualizer.kt` (91) Read-only state used by the audio investigation;
- `PlaybackVolumeBoost.kt` (166) A percentage above 100 maps to a logarithmic gain;

## app/playback/control
- `PlaybackViewModel.kt` (657) [gain] is a software attenuation applied on top of Android's volume.
- `RequestedItemGuard.kt` (26) Keeps the song the user just tapped as the current one while the player loads the new list.
- `StoneEcoEngine.kt` (97) Lightweight playback policy.
- `SystemArtworkOverlay.kt` (108) Builds the artwork sent to Android's media controls without changing the artwork embedded in, or next to, the user's media file.
- `TrackTransitions.kt` (104) Song-to-song transitions on Stone's single player (no second decoder):

## app/playback/diagnostics
- `AudioDiagnostics.kt` (211) Read-only audio tracing used while investigating volume changes.
- `DiagnosticsReportExporter.kt` (33)
- `PerformanceDiagnostics.kt` (88) /proc exposes this count without allocating a stack trace for every thread.

## app/playback/engine
- `StonePlayer.kt` (121) Una canción o un video de la cola:

## app/playback/motor
- `MotorEffects.kt` (33) Ecualizador y refuerzo de volumen para el motor.
- `MotorFocus.kt` (87) Lo que hace el reproductor de Stone por sí mismo:
- `MotorPlayer.kt` (472) El único reproductor de Stone:
- `MotorVideo.kt` (37) Lo que [MotorPlayer] necesita para el video (fase 3):
- `PollPolicy.kt` (33) Cada cuántos milisegundos la app pregunta al motor su estado.

## app/playback/session
- `StoneMediaSession.kt` (162) La cara de Stone hacia el sistema, sin Media3:

## app/ui
- `AutomationBridge.kt` (166) Registers the running UI as the automation host (so agents use the same view models as the buttons) and shows the confirmation dialog for actions that
- `StoneApp.kt` (510) Mini player button:

## app/ui/components
- `SleepTimerIndicator.kt` (101) Shows the active sleep timer using the sun by day and the moon by night.
- `StoneArtwork.kt` (44) [seed] picks the placeholder's colours (usually the title), so each song keeps its own.
- `StoneAvatar.kt` (17) The chosen mascot (same as the home-screen icon), or the image the user picked in Personalizado.
- `StoneIcon.kt` (63) Stone's own icons, all from one family (Material Outlined:

## app/ui/system
- `ImmersiveSystemBarsController.kt` (416) The single owner of system-bar visibility for Stone's Activity and Compose dialog windows.
- `ShakeDetector.kt` (53) Detects a deliberate shake from linear acceleration, not from the constant pull of gravity.
- `VolumeOverlay.kt` (110) Compact volume card.

## app/ui/theme
- `LauncherIcon.kt` (73) Stone's mascots.
- `StoneBackdrop.kt` (64) Theme backdrop:
- `StoneLook.kt` (140) Accent colour that replaces Stone's gold everywhere (lines, highlights, active icons).
- `StoneTheme.kt` (107) Depth by tone:

## core/
- `GenreOrder.kt` (37) The «Géneros» grid:
- `HomeLayout.kt` (39) Pure window policy:
- `HubSession.kt` (62) The signed IPC session with Arka (FAMILIA.md §3).
- `Language.kt` (25) The language of a song, from its tag:
- `LyricTimeline.kt` (33) Where playback is inside the lyrics:
- `Lyrics.kt` (106) One word of an enhanced LRC line (`<mm:ss.xx>word`);
- `MotorSkips.kt` (17) Seguro contra cierres en bucle:
- `MotorSpace.kt` (23) Cuánto ocupará la biblioteca convertida al motor (`.mpt4`), para avisar antes de empezar.
- `MotorStatus.kt` (40) Qué decirle a la persona sobre la conversión al motor, para que siempre sepa si de verdad avanza, si está en pausa o si algo falló.
- `MotorSync.kt` (20) Cuándo hace falta volver a pasar la biblioteca por el motor.
- `RefreshPolicy.kt` (21) Event-triggered only.
- `Song.kt` (32) Optional artwork extracted from a Stone package.
- `VoicePlay.kt` (82) What to play when an assistant asks:
