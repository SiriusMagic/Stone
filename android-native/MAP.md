# Mapa de código de Stone (Android)

Generado por `tools/update_map.py`. Lee este mapa, abre solo el archivo que necesitas y,
si es grande, busca con grep la función antes de leerlo entero.

## app/
- `MainActivity.kt` (135) Volume keys drive Stone's own overlay;

## app/automation/actions
- `AutomationHost.kt` (94) What the running app offers to automation.
- `MetadataBatch.kt` (127) One item of a batch:
- `MetadataEdits.kt` (250) Tag, lyrics and cover edits made by agents and from the screen.
- `StoneAction.kt` (85) How dangerous an action is;
- `StoneActions.kt` (193) Catalogue of Stone actions, grouped by domain:
- `StoneAgentActions.kt` (41) Tools that help agents help themselves:
- `StoneAutomation.kt` (156) A CRITICAL action waiting for the user's answer on screen.
- `StoneBulkActions.kt` (81) Many songs at once:
- `StoneCollectionActions.kt` (81) Added in 1.9.0:
- `StoneGuide.kt` (57) Discovery help for agents:
- `StoneJobs.kt` (127) Background batches for agents.
- `StoneLibraryEditActions.kt` (161) Bulk tools:
- `StoneLookActions.kt` (100) Appearance and settings actions:
- `StoneMediaActions.kt` (206) Queue, equalizer, video and library-view actions (added in 1.6.7).
- `StoneMetadataActions.kt` (157) Tags, lyrics and covers of songs and videos:
- `StoneSettingsActions.kt` (157) Favourites by id, playlist management, audio levels and the remaining Ajustes switches.
- `StoneSolutions.kt` (125) Dictionary of solutions for agents, like a skill they can look up:
- `StoneTogetherActions.kt` (66) «Escuchar juntos» para agentes.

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
- `HubIpc.kt` (174) Copy of Arka's `familia` › hub module, the same in every app of the family;
- `StoneMcp.kt` (108) Stone's tools for Arka (Gateway Hub):

## app/data/library
- `FieldRules.kt` (44) Pure rules (no Android) of the fields people type in Stone, so the error can show right under the field and the Guardar / Crear button stays off while
- `NotificationAlarmReceiver.kt` (21) Fires the scheduled summary / reminder, and restores the alarms after a reboot or update.

## app/data/library/artwork
- `ArtworkLoader.kt` (178) Only visible artwork is loaded.
- `CoverDownloader.kt` (78) Downloads a cover image from the internet (https only) and returns it as a JPEG of at most 1600 px, ready to embed in a file.

## app/data/library/convert
- `ConvertService.kt` (130) Mantiene viva una pasada de [Mmpt2Converter] aunque la persona salga de Stone o apague la pantalla:
- `Mmpt2Converter.kt` (338) Convierte la música de una carpeta de origen (SAF) a `.mmpt2`, y los videos a `.mmpt5`, en una carpeta de destino, espejando las subcarpetas.
- `Mmpt2Naming.kt` (62) Reglas puras del convertidor (sin Android):
- `Mmpt2Songs.kt` (183) Canciones `.mmpt2` de la carpeta de destino de Ajustes › Convertidor.
- `MotorLibrary.kt` (28) Dada una canción o un video (su `content://`), abre el archivo para el motor.
- `NewMusicRules.kt` (20) Reglas puras (sin Android) del aviso «Música nueva»:
- `SafDir.kt` (100) Una carpeta de un árbol SAF leída con **una** consulta:
- `SafeSwap.kt` (28) Puts a finished `part` file in place of `output` in a folder that can only delete and rename (a SAF folder), without ever losing both:

## app/data/library/lyrics
- `EmbeddedLyricsReader.kt` (38) La letra guardada dentro de una canción, como texto (LRC si tiene tiempos) o vacía:
- `LrcLibClient.kt` (66) Lyrics found online:
- `LyricsIndex.kt` (93) Which songs have lyrics, for the "LETRAS" badge, the "Con letras" list and sorting.
- `LyricsMatcher.kt` (61) What to search for a song:
- `LyricsOverrides.kt` (39) User-entered lyrics are durable data and intentionally live outside the disposable library cache.
- `LyricsTextCleaner.kt` (27) Cleans lyrics copied from a web page:

## app/data/library/notifications
- `NewFilesNotifier.kt` (97) "Notificación de nuevos archivos":
- `NewMusicOffer.kt` (107) «Música nueva»:
- `NotificationScheduler.kt` (51) Ajustes › Notificaciones:

## app/data/library/scan
- `DeviceMediaScanner.kt` (102) Runtime permission needed to read every song and video indexed by Android.
- `FolderScanner.kt` (89) Uses Stone's selected SAF folder;
- `ImportedLibraryStore.kt` (39) Legacy app-private media index kept so imports from older releases remain playable.
- `LibraryCache.kt` (77) Disposable index only;
- `LibraryFormats.kt` (40) Formatos que la biblioteca acepta (regla pura, sin Android):
- `LibraryRepository.kt` (172) [unreadable]:
- `MediaInfo.kt` (62) Ficha de un archivo corriente (MP3, M4A, FLAC, MP4…) leída con las API de Android:
- `MediaTech.kt` (40) Datos técnicos de un video corriente (códec, fps, canales…) con las mismas claves que la ficha de un `.mmpt5`.
- `NotMusic.kt` (16) Files other apps leave in Android's media index that are not music, such as their automatic backups ("AutoBackup_20261115_205503821", album "All data
- `SongJson.kt` (61) Stable representation shared by the library cache and legacy app-private media index.

## app/data/library/tags
- `AudioTagEditor.kt` (110) Idioma de la canción (etiqueta LANGUAGE:
- `EditJournal.kt` (80) What a tag, lyrics or cover edit replaced, so it can be undone.
- `ForeignTags.kt` (37) Etiquetas, portada y letra de MP3, M4A, FLAC, OGG, Opus, AAC y WAV:
- `MediaFileIo.kt` (190) Acceso a archivos para el editor de etiquetas:
- `SafeFileReplace.kt` (208) Replaces the bytes of a person's music file without ever leaving it broken (a tag edit or its undo):
- `TagSuggestions.kt` (34) A possible set of tags for a song, with how sure Stone is that it is the same song (0-1).
- `TitleCleaner.kt` (43) Leaves only the real song title in names copied from YouTube and similar sites:
- `VideoMetadata.kt` (234) Contenedor de un video de la biblioteca:

## app/data/library/user
- `LibraryUserStore.kt` (78) Manual order (drag in the list):
- `PlaylistCoverStore.kt` (72) Copies selected playlist artwork into app-private storage so it remains available later.
- `RenameTemplate.kt` (50) Values a rename template can use for one item.
- `SongActions.kt` (117) Shares several songs or videos in one chooser.
- `SongDispositionStore.kt` (32) Ids whose file was removed from the device;
- `SongFileDeleter.kt` (30) Removes the physical media file.
- `TwinInheritance.kt` (49) Cuando la biblioteca deja de enseñar un original porque ya está su conversión (`ConvertedTwins`), la conversión hereda una sola vez lo que la persona
- `UserDataMerge.kt` (145) Suma datos de la persona (listas, favoritas, contadores, ocultas, letras) a los que ya hay en Stone, sin quitar nada ni pisar lo escrito aquí.

## app/data/library/web
- `WebPacer.kt` (83) The service said "too many requests" (HTTP 429);

## app/data/persistence
- `CrashLog.kt` (43) Keeps the last crash on the phone ("Stone se detuvo"), so it can be read and sent from Ajustes › Diagnóstico.
- `LookImages.kt` (42) Private copies of images chosen in Personalizado (background, avatar, shortcut icon).
- `PlaybackDataStore.kt` (52) Optional extracted cover used to rebuild system media artwork after restart.
- `SafeDocumentWrite.kt` (65) Writes a finished copy into a document the person chose, which may already hold something (an older copy):
- `StoneBackup.kt` (122) Local copy of the person's data (Ajustes › Copia de seguridad):
- `StoneDatabase.kt` (99) Versioned source of truth for user-created Stone data.
- `StoneLanguages.kt` (98) Languages with a complete translation in res/values-xx (Spanish, res/values, is the default), named in their own language and in the order of Android'
- `StoneSettings.kt` (154) «Igualar el volumen» entre canciones.

## app/feature/library
- `LibraryOrdering.kt` (60) Ascending:
- `LibraryScreen.kt` (264) Folds the search bar while the list moves down and brings it back when it moves up (or is pulled at the top).
- `LibraryViewModel.kt` (295) Revisando la carpeta del convertidor (las `.mmpt2`):
- `LibraryViewState.kt` (17) Library order shared by the sort sheet and automation (MCP mode), so both stay in sync.
- `QuickActions.kt` (32) "Herramientas rápidas":

## app/feature/library/components
- `AlbumCard.kt` (57)
- `ArtistCard.kt` (54)
- `GenreCards.kt` (44) Card colours;
- `GenreSort.kt` (43) The orders of «Géneros»:
- `HiddenFilesSheet.kt` (70) Ajustes › Archivos ocultos:
- `HomeNavigationRail.kt` (75) Landscape rail, as clean as the portrait header:
- `LandscapeLibraryHeading.kt` (35)
- `LayoutSelector.kt` (68) Order of the single layout button:
- `LibraryContent.kt` (246) Callbacks used by long-press selection in the library lists.
- `LibraryEmptyState.kt` (28) Nothing in the library yet:
- `LibraryHeader.kt` (55) On top:
- `LibraryLayoutFrame.kt` (27) One content call site keeps the library alive when its surrounding layout changes.
- `LibrarySearch.kt` (44)
- `LibrarySelection.kt` (114) "N seleccionado" header with back and select-all, shown after a long press.
- `LibrarySheets.kt` (64)
- `LibrarySongRow.kt` (135) Songs sit straight on the background;
- `LibraryTabs.kt` (86) Videos holds every video;
- `PlaylistCards.kt` (93) Icon and tint in front of a smart playlist title.
- `PlaylistDetail.kt` (226) How the songs of one playlist are listed (the order they were added in is the default).
- `PlaylistEditor.kt` (174) What the playlist screens ask of the library (create returns the new id, or null when the name is blank).
- `PlaylistLibrary.kt` (149) How each automatic list fills up, for its empty state.
- `QuickToolsSheet.kt` (101) The header's wave button:
- `RecentlyDeletedSheet.kt` (172) Trash:
- `SelectionBadge.kt` (120) Medidas de un check de selección:
- `SelectionIcons.kt` (54) "Compartir":
- `SongGridCard.kt` (34) Song card of the "Grande" layout:
- `TrashCascade.kt` (220) Dónde está la papelera en pantalla.
- `TrashCascadeRules.kt` (50) Reglas puras de la animación de borrado:

## app/feature/library/video
- `VideoGridCard.kt` (208)
- `VideoLibraryContent.kt` (133)
- `VideoLibraryLayout.kt` (16) Presentation used by the portrait video library.
- `VideoSelection.kt` (54) Long-press selection for video grids/lists (Videos, Shorts, Movies).

## app/feature/motor
- `MotorSettings.kt` (116) Ajustes › Convertidor:

## app/feature/onboarding
- `OnboardingScreen.kt` (91) First launch, drawn over the app so the library underneath is already loading:

## app/feature/player
- `ActivityLookup.kt` (13) The Activity behind a Compose context (rotation, brightness, picture-in-picture).
- `CompactPlayerControls.kt` (89)
- `JetFlight.kt` (143) Time the jet takes to go round Play;
- `JetFlightPath.kt` (55) Route of the jet that leaves the previous or next button when it is tapped:
- `LandscapePlayerPanel.kt` (89)
- `LandscapeVinylPlayer.kt` (196) One full turn of the record moves the song this far (like scratching a real vinyl).
- `LibraryPlaybackPane.kt` (80)
- `MiniPlayer.kt` (149)
- `MiniPlayerOptionsPanel.kt` (70) Right-side options panel used only by the horizontal mini player.
- `PlayerArtwork.kt` (63) Cover in the portrait player, in the shape chosen in Ajustes › Personalizado:
- `PlayerBackdrop.kt` (65) Two colours of a cover:
- `PlayerBarIcons.kt` (58) The two icons of the player's bottom bar, drawn to match the reference:
- `PlayerProgress.kt` (110) Where the thumb is while it is dragged (ms), then null:
- `PlayerScreen.kt` (230) Horizontal swipe changes tracks;
- `PlayerTransport.kt` (90) Shuffle · previous · PLAY · next · repeat.
- `SongTint.kt` (32) Colour taken from the current song's artwork, used by the queue and option sheets.

## app/feature/player/lyrics
- `LyricPhrase.kt` (45) One phrase on a single line, left aligned (or centred, in the player's glass pill).
- `LyricsAutoSearch.kt` (77) "Buscar automáticamente":
- `LyricsClock.kt` (94) The song's lyrics:
- `LyricsFileSync.kt` (49) Copies saved lyrics into the song file itself (.mmpt2, MP3 USLT, FLAC and OGG LYRICS, M4A ©lyr), so they travel with the file when it is shared or ope
- `LyricsSearchBrowser.kt` (128) Search engines offered as chips;
- `LyricsSheet.kt` (260)
- `LyricsWebExtractor.kt` (60) Finds the lyrics on the page open in the lyrics browser.
- `PlayerLyricChip.kt` (86) Compact lyric window under the player controls:

## app/feature/player/sheets
- `PlayerSheetsHost.kt` (106) Shared by the full player and the home dock;
- `PlayerSheetsState.kt` (37) Item whose shared options menu is open;
- `PlayerToolsSheets.kt` (396) Song currently played as audio only;
- `QueueSheet.kt` (262) «Guardar la cola como lista»:
- `RecommendationsSheet.kt` (80) Songs to play after [current]:
- `SleepTimerSheet.kt` (134) Preset durations offered in the sheet (0 = off).

## app/feature/player/tags
- `AudioTagEditorSheet.kt` (179) "Editar etiquetas":
- `MediaWriteGate.kt` (52) Runs a write action on a media file, first asking Android for write consent when the file comes from the device-wide MediaStore index (Android 11+).
- `TagEditorParts.kt` (101) Full-screen editor frame:
- `TagSafetyHost.kt` (92) The same, without a screen:
- `TagSuggestDialog.kt` (91) Results of "Completar etiquetas":
- `VideoTagEditorSheet.kt` (163) "Editar información de video":

## app/feature/player/video
- `LandscapeVideoChrome.kt` (162) Which right-hand panel is open over the landscape video.
- `LandscapeVideoPreviewPanel.kt` (299) Video-specific preview used by the horizontal library layout.
- `PortraitVideoChrome.kt` (119) Portrait video controls:
- `StoneVideoView.kt` (122) Donde el motor pinta el video:
- `VideoControlPreferences.kt` (77) Secondary actions that can be shown below a video preview or player.
- `VideoControlRow.kt` (98) Renders the user-configurable secondary video actions in their saved order.
- `VideoGestures.kt` (221) Handles vertical brightness/volume adjustments and horizontal track changes.
- `VideoOptionsSheet.kt` (175) Video ⋮ menu.
- `VideoPlayers.kt` (82) Controls stay visible;
- `VideoPreferences.kt` (79) How the video is fitted inside its available bounds.
- `VideoSidePanels.kt` (146) ⋮ menu of the landscape video:
- `VideoTimeline.kt` (178) The frame under the thumb while the seek bar is dragged.

## app/feature/settings
- `AudioLevelSettings.kt` (115) The «in range» green of the loudness readings.
- `BackupHost.kt` (171) Who asked for a copy:
- `HubIpcSettings.kt` (99) Ajustes › «Conexión IPC con Gateway Hub»:
- `LegalScreens.kt` (59) Where "Calificarnos" sends people until Stone is on Google Play.
- `LibraryScanSettings.kt` (68) Whole-device scanning (MediaStore + permission) and automatic rescans on open.
- `NotificationSettings.kt` (109) Ajustes › Notificaciones, in one place:
- `ReorderButton.kt` (72) A tap moves once;
- `ScanFilterSettings.kt` (49) Ajustes › Escanear › «Ocultar audios cortos o pequeños» ([ScanFilter]):
- `SettingsMiscDetails.kt` (52)
- `SettingsParts.kt` (42)
- `SettingsPlaybackDetails.kt` (191)
- `SettingsScreens.kt` (264) Languages Stone ships complete translations for (names in their own language).
- `TransitionSettings.kt` (45) Reproducción sin pausas, Crossfade and Igualar el volumen switches;

## app/feature/settings/feedback
- `CrashReportCard.kt` (41) Ajustes › Diagnóstico:
- `FeedbackFormParts.kt` (117) Visual pieces of the feedback form;
- `FeedbackReport.kt` (167)
- `ReportScreenshot.kt` (58) Captures what the user is looking at when they ask to report a problem, so they don't have to take a screenshot and attach it from the gallery.

## app/feature/settings/look
- `LookArtworkShape.kt` (73) The three shapes offered;
- `LookBackgroundEditor.kt` (68) Background photo options:
- `LookColorChoice.kt` (79) Two choices instead of a row of presets:
- `LookColorEditor.kt` (61) Mixer for the free accent colour:
- `LookColorPalette.kt` (51) Touch palette:
- `LookPreview.kt` (69) Live preview at the top of Personalizado:
- `LookSettings.kt` (177) Ajustes › Temas y personalización:
- `LookSettingsParts.kt` (73) Small building blocks shared by the Personalizado screens.
- `ThemeExtras.kt` (58) Top of "Temas y personalización":

## app/feature/together
- `TogetherHost.kt` (94) Une la hoja de «Escuchar juntos» con [Together] y pide los permisos justo al empezar.
- `TogetherInside.kt` (144) Dentro del grupo, como anfitrión o como invitado.
- `TogetherSheet.kt` (110) Lo que se ve según dónde esté la persona.
- `TogetherSongPicker.kt` (47) La música de este teléfono, para poner una canción en la cola de todos.

## app/motor
- `MotorErrors.kt` (25) Los códigos de error del motor ([MotorNative]) dichos a la persona, en su idioma.
- `MotorNative.kt` (112) Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`).
- `TagsNative.kt` (16) Etiquetas de los archivos corrientes, escritas por el motor (`motor/src/etiquetar.rs`).
- `TogetherNative.kt` (40) Las reglas de «Escuchar juntos» (`motor/src/juntos`).

## app/playback
- `ExternalOpen.kt` (59) «Abrir con Stone» from another app (Luma, a file manager):
- `ShuffleShortcut.kt` (44) «Mezclar todo» in the launcher's long-press menu on Stone's icon:
- `StonePlaybackService.kt` (445) Sole owner of playback:
- `StoneWidgetProvider.kt` (136) Home-screen player (4×2):
- `StoneWidgetStripProvider.kt` (5) Home-screen player as a 4×1 strip (cover, title, previous / play / next / favourite);
- `WidgetLook.kt` (49) Colours and states of the home-screen widget, kept apart from RemoteViews so they can be tested.

## app/playback/audio
- `AndroidVolumeMapper.kt` (33) Conversion between Android's discrete STREAM_MUSIC levels and Stone's native 0..100% display.
- `AudioGenreAnalyzer.kt` (39) Género y duración de una canción, desde su ficha (la de un `.mmpt2`, el motor;
- `GenreEqualizer.kt` (48) Equalizer by genre:
- `PlaybackEqualizer.kt` (91) Read-only state used by the audio investigation;
- `PlaybackVolumeBoost.kt` (166) A percentage above 100 maps to a logarithmic gain;

## app/playback/control
- `PlaybackViewModel.kt` (686) [gain] is a software attenuation applied on top of Android's volume.
- `RequestedItemGuard.kt` (26) Keeps the song the user just tapped as the current one while the player loads the new list.
- `StoneEcoEngine.kt` (97) Lightweight playback policy.
- `SystemArtworkOverlay.kt` (108) Builds the artwork sent to Android's media controls without changing the artwork embedded in, or next to, the user's media file.
- `TrackTransitions.kt` (104) Song-to-song transitions on Stone's single player (no second decoder):

## app/playback/diagnostics
- `AudioDiagnostics.kt` (211) Read-only audio tracing used while investigating volume changes.

## app/playback/engine
- `StonePlayer.kt` (125) Una canción o un video de la cola:

## app/playback/motor
- `Loudness.kt` (57) What was measured of a song:
- `MotorEffects.kt` (53) Ecualizador y refuerzo de volumen para el motor.
- `MotorFocus.kt` (87) Lo que hace el reproductor de Stone por sí mismo:
- `MotorPlayer.kt` (533) El único reproductor de Stone:
- `MotorVideo.kt` (27) Lo que [MotorPlayer] necesita para el video:
- `PollPolicy.kt` (33) Cada cuántos milisegundos la app pregunta al motor su estado.

## app/playback/session
- `StoneMediaSession.kt` (163) La cara de Stone hacia el sistema, sin Media3:

## app/playback/together
- `Together.kt` (87) «Escuchar juntos»:
- `TogetherAir.kt` (119) Lo que llega de los otros teléfonos;
- `TogetherFiles.kt` (77) Las copias prestadas de «Escuchar juntos»:
- `TogetherPlayers.kt` (129) Lo que suena en el anfitrión.
- `TogetherService.kt` (85) Mantiene «Escuchar juntos» con la pantalla apagada:
- `TogetherSession.kt` (324) Un rato escuchando juntos, de principio a fin.
- `TogetherState.kt` (64) Dónde está la persona.

## app/ui
- `AutomationBridge.kt` (184) Registers the running UI as the automation host (so agents use the same view models as the buttons) and shows the confirmation dialog for actions that
- `StoneApp.kt` (524) Mini player button:

## app/ui/components
- `BurstHeart.kt` (133) Un corazoncito del estallido:
- `RtlMirror.kt` (16) Flips a direction icon (back arrow, chevron) in right-to-left languages (العربية, עברית, فارسی, اردو, پنجابی) for the icons that have no `Icons.AutoMi
- `SegmentBar.kt` (107) Reglas puras de la barra de segmentos (sin Compose), con pruebas.
- `SleepTimerIndicator.kt` (101) Shows the active sleep timer using the sun by day and the moon by night.
- `StoneArtwork.kt` (44) [seed] picks the placeholder's colours (usually the title), so each song keeps its own.
- `StoneAvatar.kt` (17) The chosen mascot (same as the home-screen icon), or the image the user picked in Personalizado.
- `StoneIcon.kt` (63) Stone's own icons, all from one family (Material Outlined:
- `StoneStates.kt` (234) What a screen is showing:

## app/ui/system
- `ImmersiveSystemBarsController.kt` (416) The single owner of system-bar visibility for Stone's Activity and Compose dialog windows.
- `ShakeDetector.kt` (53) Detects a deliberate shake from linear acceleration, not from the constant pull of gravity.
- `StoneConnectivity.kt` (58) Whether the phone has internet, for «Sin conexión» (copy of familia › Connectivity).
- `VolumeOverlay.kt` (110) Compact volume card.

## app/ui/theme
- `LauncherIcon.kt` (79) Stone's mascots.
- `StoneBackdrop.kt` (64) Theme backdrop:
- `StoneLook.kt` (154) Accent colour that replaces Stone's gold everywhere (lines, highlights, active icons).
- `StoneTheme.kt` (130) Depth by tone:

## core/
- `BackupRules.kt` (40) What a local copy (Ajustes › Copia de seguridad, `backup_*` tools) carries:
- `ConvertedTwins.kt` (58) Un original (`Canción.mp3`) y su versión convertida (`Canción.mmpt2`) son la misma canción:
- `EqualizerPresets.kt` (54) Stone's own equalizer presets (since 1.9.0), designed for its 10-band engine:
- `GenreOrder.kt` (37) The «Géneros» grid:
- `Hidden.kt` (24) What the library shows.
- `HomeLayout.kt` (39) Pure window policy:
- `HubSession.kt` (62) The signed IPC session with Arka.
- `Language.kt` (25) The language of a song, from its tag:
- `LyricTimeline.kt` (33) Where playback is inside the lyrics:
- `Lyrics.kt` (106) One word of an enhanced LRC line (`<mm:ss.xx>word`);
- `LyricsFile.kt` (31) A loose lyrics file (`.lrc` or `.txt`) the person picks with Android's file picker, read as text for the lyrics editor.
- `PlaylistMoves.kt` (21) Manual order of a playlist (drag in the list, or `playlist_reorder`).
- `Recordings.kt` (31) Voice recordings, call recordings and voice notes that Android indexes as audio:
- `RefreshPolicy.kt` (21) Event-triggered only.
- `ScanFilter.kt` (23) Ajustes › Escanear › «Ocultar audios cortos o pequeños»:
- `Song.kt` (34) Optional artwork extracted from a Stone package.
- `VoicePlay.kt` (82) What to play when an assistant asks:
