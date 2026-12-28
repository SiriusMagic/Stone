package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Surface
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.together.TogetherContent
import com.zirakusa.stone.nativeapp.feature.together.TogetherSongPicker
import com.zirakusa.stone.nativeapp.playback.together.*
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TogetherSheetTest {
    @get:Rule val compose = createComposeRule()
    private fun text(id: Int, vararg a: Any): String = ApplicationProvider.getApplicationContext<Context>().getString(id, *a)

    private var screen by mutableStateOf(TogetherScreen())
    private val began = mutableListOf<TogetherPhase>()
    private var picks = 0
    private fun show() { compose.mainClock.autoAdvance = false; compose.setContent { StoneTheme { Surface(color = StonePalette.Surface) {
        Box(Modifier.background(StonePalette.Surface).padding(top = 20.dp)) { TogetherContent(screen, { began += it }) { picks++ } } } } } }
    private fun shot(name: String) { compose.mainClock.advanceTimeBy(500); compose.onRoot().captureRoboImage("build/screenshots/stone-juntos-$name.png") }

    private val songs = listOf(TogetherSong("a", "Luz de luna", "Los Andes", 200_000, 0, here = true),
        TogetherSong("b", "Camino al mar", "Marea", 180_000, 1), TogetherSong("c", "Despierta", "Alba", 0, 0))
    private val phones = listOf(TogetherPhone(0, "Infinix Note 30 Pro"), TogetherPhone(1, "Tecno de Luis"), TogetherPhone(2, "Samsung A22"))

    @Test fun choosingWhoPlays() {
        show()
        shot("inicio")
        compose.onNodeWithText(text(R.string.together_host)).performClick()
        compose.onNodeWithText(text(R.string.together_join)).performClick()
        assertEquals(listOf(TogetherPhase.HOST, TogetherPhase.SEARCHING), began)
    }

    @Test fun theHostComparesTheCode() {
        screen = TogetherScreen(TogetherPhase.HOST, TogetherGroup(true, 0, playing = true, key = "a", positionMs = 80_000, phones = phones.take(2), songs = songs),
            requests = listOf(TogetherRequest("x", "Samsung A22", "48213")))
        show()
        shot("anfitrion")
        compose.onNodeWithText("48213").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.together_code_host, "Samsung A22")).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.together_let_in)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.together_added_by, "Tecno de Luis"), substring = true).assertExists()
        compose.onNodeWithText(text(R.string.together_allow)).assertExists()
        compose.onNodeWithText(text(R.string.together_add)).assertDoesNotExist()
    }

    @Test fun theGuestSeesWhatPlaysAndCanAdd() {
        screen = TogetherScreen(TogetherPhase.INSIDE, TogetherGroup(false, 2, playing = true, key = "a", positionMs = 50_000, copying = "b",
            phones = phones, songs = songs))
        show()
        shot("invitado")
        compose.onNodeWithText(text(R.string.together_copying), substring = true).assertExists()
        compose.onNodeWithText(text(R.string.together_add)).performClick()
        assertEquals(1, picks)
        screen = screen.copy(paused = true, group = screen.group.copy(open = false, songs = songs.map { it.copy(mute = it.key == "a") }))
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText(text(R.string.together_resume_here)).assertExists()
        compose.onNodeWithText(text(R.string.together_add)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.together_cannot_play), substring = true).assertExists()
    }

    @Test fun searchingAndEnteringSayWhatIsHappening() {
        screen = TogetherScreen(TogetherPhase.SEARCHING, found = listOf(TogetherFound("1", "Infinix Note 30 Pro")))
        show()
        shot("buscando")
        compose.onNodeWithText("Infinix Note 30 Pro").assertIsDisplayed()
        screen = TogetherScreen(TogetherPhase.JOINING, requests = listOf(TogetherRequest("1", "Infinix", "48213")), hostName = "Infinix Note 30 Pro")
        shot("codigo")
        compose.onNodeWithText("48213").assertIsDisplayed()
        TogetherProblem.entries.forEach { screen = TogetherScreen(problem = it); compose.mainClock.advanceTimeBy(50); compose.onNodeWithText(text(R.string.together)).assertIsDisplayed() }
    }

    @Test fun thePickerSearchesAndLeavesVideosOut() {
        val list = listOf(Song("content://1", "Luz", "Ana", "", "", 1, 1, 0), Song("content://2", "Mar", "Beto", "", "", 1, 1, 0),
            Song("content://3", "Clip", "Ana", "", "", 1, 1, 0, isVideo = true))
        val picked = mutableListOf<Song>()
        compose.setContent { StoneTheme { TogetherSongPicker(list, { picked += it }) {} } }
        compose.onNodeWithText("Clip").assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.search)).performTextInput("beto")
        compose.onNodeWithText("Luz").assertDoesNotExist()
        compose.onNodeWithText("Mar").performClick()
        assertEquals("content://2", picked.single().uri)
    }
}
