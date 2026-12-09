package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.HomeLayout
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.LibraryScreen
import com.zirakusa.stone.nativeapp.feature.library.LibraryState
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryLayout
import com.zirakusa.stone.nativeapp.feature.library.video.videoDisplayTitle
import com.zirakusa.stone.nativeapp.feature.player.MiniPlayer
import com.zirakusa.stone.nativeapp.feature.player.MiniPlayerOptionsPanel
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.playback.control.QueueEntry
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test fun emptyLibraryMatchesStoneAndOffersRealFolderActions() {
        var folderRequests = 0
        compose.setContent {
            StoneTheme { Surface(color = StonePalette.Background) { LibraryScreen(LibraryState(), true, { folderRequests++ }, { _, _ -> }, Modifier.fillMaxSize()) } }
        }
        compose.onNodeWithText(text(R.string.songs)).assertIsSelected()
        compose.onNodeWithContentDescription(text(R.string.search)).assertExists()
        compose.onNodeWithText(text(R.string.no_songs)).assertIsDisplayed()
        onView(isRoot()).captureRoboImage("build/screenshots/stone-home-empty.png")
        // "Agregar carpeta" and "Carpetas" share one folder button.
        compose.onNodeWithContentDescription(text(R.string.folders)).performClick()
        compose.onNodeWithText(text(R.string.choose_folder)).performClick()
        assertEquals(1, folderRequests)
    }

    /** «Géneros»: by name, or most / fewest songs first; «Desconocido» joins «Sin género», always last. */
    @Test fun genresSortByHowManySongsTheyHave() {
        fun song(n: Int, genre: String) = Song("content://fixture/$n", "Tema $n", "Stone", "Álbum", "Music", 180_000, 1, 1, genre = genre)
        val songs = listOf(song(1, "Rock"), song(2, "Salsa"), song(3, "Salsa"), song(4, "Salsa"), song(5, "Desconocido"),
            song(6, ""), song(7, "Unknown"), song(8, "Bachata"), song(9, "Bachata"))
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(songs, hasFolder = true), true, {}, { _, _ -> }, Modifier.fillMaxSize())
        } } }
        compose.onNodeWithText(text(R.string.genres)).performScrollTo().performClick()
        val none = text(R.string.genre_unknown)
        fun order() = listOf("Bachata", "Rock", "Salsa", none).sortedBy { name ->
            compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.let { it.top * 10_000 + it.left }
        }
        compose.onNodeWithText("Desconocido").assertDoesNotExist()
        assertEquals(listOf("Bachata", "Rock", "Salsa", none), order())
        compose.onNodeWithContentDescription(text(R.string.sort)).performClick()
        compose.onNodeWithText(text(R.string.genre_sort_most)).performClick()
        assertEquals(listOf("Salsa", "Bachata", "Rock", none), order())               // «Sin género» has 3 but stays last
        onView(isRoot()).captureRoboImage("build/screenshots/stone-genres-most.png")
        compose.onNodeWithContentDescription(text(R.string.sort)).performClick()
        compose.onNodeWithText(text(R.string.genre_sort_least)).performClick()
        assertEquals(listOf("Rock", "Bachata", "Salsa", none), order())
        compose.onNodeWithContentDescription(text(R.string.sort)).performClick()
        compose.onNodeWithText(text(R.string.genre_sort_name)).performClick()
        assertEquals(listOf("Bachata", "Rock", "Salsa", none), order())
    }

    @Test fun videosCanChooseAnotherFolderEvenWhenLibraryAlreadyHasOne() {
        var folderRequests = 0
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(hasFolder = true), true, { folderRequests++ }, { _, _ -> },
                Modifier.fillMaxSize())
        } } }
        compose.onNodeWithText(text(R.string.videos)).performClick()
        compose.onNodeWithContentDescription(text(R.string.choose_video_folder)).performClick()
        compose.onNodeWithText(text(R.string.choose_video_folder)).assertDoesNotExist()
        assertEquals(1, folderRequests)
    }

    @Test fun videoLibraryUsesTheThumbnailGridAndPlaysTheSelectedVideo() {
        val video = Song("content://fixture/video", "Spider-Man edit", "Stone", "Videos",
            "Videos", 240_000, 1, 1, isVideo = true)
        var queue = emptyList<Song>()
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(listOf(video), hasFolder = true), true, {},
                { _, tracks -> queue = tracks }, Modifier.fillMaxSize(), currentId = video.id)
        } } }
        compose.onNodeWithText(text(R.string.videos)).performClick()
        compose.onNodeWithText(video.title).assertIsDisplayed().performClick()
        assertEquals(listOf(video), queue)
    }

    @Test fun videoLibraryCanToggleBetweenPersistentGridAndCompactListLayouts() {
        val video = Song("content://fixture/video-layout.mp4", "Video layout", "Stone", "Videos",
            "Videos", 240_000, 1, 1, isVideo = true)
        val layout = mutableStateOf(VideoLibraryLayout.GRID)
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(listOf(video), hasFolder = true), true, {}, { _, _ -> },
                Modifier.fillMaxSize(), videoLibraryLayout = layout.value,
                onVideoLibraryLayoutChange = { layout.value = it })
        } } }
        compose.onNodeWithText(text(R.string.videos)).performClick()
        compose.onNodeWithTag("video-grid").assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.video_layout_list)).performClick()
        compose.onNodeWithTag("video-list").assertIsDisplayed()
        compose.onNodeWithTag("video-grid").assertDoesNotExist()
        assertEquals(VideoLibraryLayout.LIST, layout.value)
    }

    @Test fun videoTitleFallsBackToTheFileNameWhenMetadataTitleIsEmpty() {
        val video = Song("content://fixture/recorded-video.mp4", "", "", "", "Videos",
            240_000, 1, 1, isVideo = true)
        assertEquals("recorded-video", videoDisplayTitle(video))
    }

    @Test @Config(qualifiers = "es-rES-w1280dp-h720dp-land-xhdpi")
    fun horizontalVideoMenuReportsTheSelectedVideoForTheSidePanel() {
        val video = Song("content://fixture/side-video", "Selected video", "Stone", "Videos",
            "Videos", 240_000, 1, 1, isVideo = true)
        var menuVideo: Song? = null
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(listOf(video), hasFolder = true), true, {}, { _, _ -> },
                Modifier.fillMaxSize(), currentId = video.id,
                layout = HomeLayout(false, sidebarWidthDp = 64f, playerWidthDp = 300f),
                onVideoOptions = { menuVideo = it })
        } } }
        compose.onNodeWithText(text(R.string.videos)).performClick()
        compose.onNodeWithContentDescription(text(R.string.more_options)).performClick()
        assertEquals(video, menuVideo)
    }

    @Test fun videoOptionsPanelUsesTheSelectedVideoHeader() {
        val current = Song("content://fixture/current", "Current song", "Current artist", "Music",
            "Music", 24_000, 1, 1)
        val selected = Song("content://fixture/selected", "Selected video", "Video artist", "Videos",
            "Videos", 240_000, 1, 1, isVideo = true)
        val player = PlaybackState(ready = true, title = current.title, artist = current.artist,
            currentId = current.id)
        compose.setContent { StoneTheme {
            MiniPlayerOptionsPanel(player, selected, {}, onSelect = {})
        } }
        compose.onNodeWithText(selected.title).assertIsDisplayed()
        compose.onNodeWithText(selected.artist).assertIsDisplayed()
        compose.onNodeWithText(current.title).assertDoesNotExist()
    }

    @Test fun searchPreservesPlaybackQueueAndCanBeClosed() {
        val songs = listOf(Song("content://fixture/1", "After Dark", "Mr.Kitty", "Time", "Music", 1000, 1, 1),
            Song("content://fixture/2", "Courtesy Call", "Thousand Foot Krutch", "The End", "Music", 2000, 1, 1))
        var queue = emptyList<Song>()
        compose.setContent {
            StoneTheme { Surface(color = StonePalette.Background) { LibraryScreen(LibraryState(songs, hasFolder = true), true, {},
                { _, tracks -> queue = tracks }, Modifier.fillMaxSize()) } }
        }
        compose.onRoot().captureRoboImage("build/screenshots/stone-home-songs.png")
        // The search bar is fixed under the header; there is no magnifier to open it.
        compose.onNodeWithContentDescription(text(R.string.search_toggle)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.search)).performTextInput("Mr.Kitty")
        compose.onNodeWithText("Courtesy Call").assertDoesNotExist()
        compose.onNodeWithText("After Dark").performClick()
        assertEquals(listOf(songs.first()), queue)
        compose.onNodeWithContentDescription(text(R.string.clear_search)).performClick()
        compose.onNodeWithText("Courtesy Call").assertIsDisplayed()
    }

    @Test fun sortOffersMostPlayedAndLyrics() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(), true, {}, { _, _ -> }, Modifier.fillMaxSize())
        } } }
        compose.onNodeWithContentDescription(text(R.string.sort)).performClick()
        compose.onNodeWithText(text(R.string.sort_most_played)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.sort_lyrics)).assertExists()
    }

    @Test fun miniPlayerToggleDoesNotOpenPlayer() {
        var toggles = 0
        var opens = 0
        val song = Song("content://fixture/1", "After Dark", "Mr.Kitty", "Time", "Music", 1000, 1, 1)
        val player = PlaybackState(ready = true, title = song.title, artist = song.artist,
            queue = listOf(QueueEntry(song.id, song.title, song.artist)), index = 0, currentId = song.id)
        compose.setContent { StoneTheme {
            Scaffold(bottomBar = { MiniPlayer(player, { opens++ }, { toggles++ }) }) { insets ->
                LibraryScreen(LibraryState(listOf(song), hasFolder = true), true, {}, { _, _ -> },
                    Modifier.fillMaxSize().padding(insets), currentId = song.id)
            }
        } }
        compose.onRoot().captureRoboImage("build/screenshots/stone-home-miniplayer.png")
        compose.onNodeWithContentDescription(text(R.string.play)).performClick()
        assertEquals(1, toggles)
        assertEquals(0, opens)
        compose.onAllNodesWithText("After Dark")[1].performClick()
        assertEquals(1, opens)
    }

    @Test fun miniPlayerShowsThePlayModeButton() {
        val song = Song("content://fixture/options", "After Dark", "Mr.Kitty", "Time", "Music", 1000, 1, 1)
        val player = PlaybackState(ready = true, title = song.title, artist = song.artist,
            queue = listOf(QueueEntry(song.id, song.title, song.artist)), index = 0, currentId = song.id,
            repeat = com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.REPEAT_MODE_ONE)
        var taps = 0
        compose.setContent { StoneTheme { MiniPlayer(player, {}, {}, song = song, onPlayMode = { taps++ }) } }
        compose.onNodeWithContentDescription(text(R.string.play_mode_one)).assertIsDisplayed().performClick()
        assertEquals(1, taps)
        compose.onNodeWithContentDescription(text(R.string.more_options)).assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi")
    fun compactPhoneKeepsHeaderActionsAccessible() {
        var settingsRequests = 0
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(), true, {}, { _, _ -> }, Modifier.fillMaxSize(),
                onOpenSettings = { settingsRequests++ })
        } } }
        compose.onNodeWithContentDescription(text(R.string.settings)).assertIsDisplayed().performClick()
        assertEquals(1, settingsRequests)
    }

    @Test fun headerKeepsOnlyMascotToolsAndSettings() {
        val store = com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore(
            ApplicationProvider.getApplicationContext())
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(), true, {}, { _, _ -> }, Modifier.fillMaxSize(), settingsStore = store)
        } } }
        // Battery, balance, night… are no longer loose icons in the header.
        compose.onNodeWithContentDescription("Ahorro de batería").assertDoesNotExist()
        compose.onRoot().captureRoboImage("build/screenshots/stone-home-header.png")
        compose.onNodeWithContentDescription(text(R.string.quick_tools), substring = true).performClick()
        compose.onNodeWithText(text(R.string.quick_tools)).assertIsDisplayed()
        compose.onNodeWithText("Ahorro de batería").assertIsDisplayed()
        compose.onNodeWithText("Balanceado").assertIsDisplayed()
        // Sort moved next to the list, so the sheet does not repeat it.
        compose.onNodeWithText("Ordenar").assertDoesNotExist()
    }

    @Test fun oneButtonCyclesTheSongLayouts() {
        val look = com.zirakusa.stone.nativeapp.ui.theme.StoneLook
        look.chooseSongLayout("list")
        val songs = listOf(Song("content://fixture/1", "After Dark", "Mr.Kitty", "Time", "Music", 1000, 1, 1))
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(songs, hasFolder = true), true, {}, { _, _ -> }, Modifier.fillMaxSize())
        } } }
        compose.onNodeWithContentDescription(text(R.string.layout_compact_action)).performClick()
        assertEquals("compact", look.songLayout)
        compose.onNodeWithContentDescription(text(R.string.video_layout_grid)).performClick()
        assertEquals("grid", look.songLayout)
        compose.onNodeWithContentDescription(text(R.string.video_layout_list)).performClick()
        assertEquals("list", look.songLayout)
    }

    @Test fun miniPlayerNamesTheArtistInsteadOfTapToPlay() {
        val song = Song("content://fixture/1", "After Dark", "Mr.Kitty", "Time", "Music", 1000, 1, 1)
        val player = PlaybackState(ready = true, title = song.title, artist = song.artist,
            queue = listOf(QueueEntry(song.id, song.title, song.artist)), index = 0, currentId = song.id)
        compose.setContent { StoneTheme { MiniPlayer(player, {}, {}, song = song) } }
        compose.onNodeWithText("Mr.Kitty").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.tap_to_play)).assertDoesNotExist()
    }

    @Test fun coverlessSongsKeepTheirOwnPlaceholderColours() {
        val placeholder = com.zirakusa.stone.nativeapp.ui.components.placeholderColors("20261123_233543")
        assertEquals(placeholder, com.zirakusa.stone.nativeapp.ui.components.placeholderColors("20261123_233543"))
        org.junit.Assert.assertNotEquals(placeholder, com.zirakusa.stone.nativeapp.ui.components.placeholderColors("After Dark"))
    }
}
