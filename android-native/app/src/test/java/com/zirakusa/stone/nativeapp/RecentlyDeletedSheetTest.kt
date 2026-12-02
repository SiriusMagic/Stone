package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.components.RecentlyDeletedSheet
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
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
class RecentlyDeletedSheetTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private val song = Song("file:///sdcard/Music/20261123_233543.m4a", "20261123_233543", "Stone", "", "Music",
        192_000, 4_718_592, 1)

    private val trash = mutableStateOf(listOf(song))
    private val requests = mutableListOf<Pair<List<Song>, (List<Song>) -> Unit>>()

    private fun show() = compose.setContent { StoneTheme {
        RecentlyDeletedSheet(trash.value, {}, { songs, done -> requests += songs to done }, {})
    } }

    private fun confirmDeleteOfTheRow() {
        compose.onNodeWithContentDescription(text(R.string.delete_forever)).performClick()
        compose.onNodeWithText(text(R.string.delete_forever_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.delete_forever)).performClick()
    }

    @Test fun aDeletionInProgressCannotBeConfirmedTwice() {
        show()
        compose.onNodeWithText("3:12", substring = true).assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screenshots/stone-trash.png")
        confirmDeleteOfTheRow()
        // Still in the list (the file is not gone yet), but busy: no second delete, no "Vaciar".
        compose.onNodeWithText(song.title).assertIsDisplayed()
        compose.onNodeWithTag("trash-busy").assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.delete_forever)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.empty_trash)).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.trash_empty)).assertDoesNotExist()
        // The file is gone: only now the trash reads empty, with no dialog left behind.
        trash.value = emptyList()
        requests.single().second(emptyList())
        compose.onNodeWithText(text(R.string.trash_empty)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.delete_forever_title)).assertDoesNotExist()
        assertEquals(1, requests.size)
    }

    @Test fun aConfirmationWhoseSongLeftTheTrashClosesByItself() {
        show()
        compose.onNodeWithContentDescription(text(R.string.delete_forever)).performClick()
        compose.onNodeWithText(text(R.string.delete_forever_title)).assertIsDisplayed()
        trash.value = emptyList()
        compose.onNodeWithText(text(R.string.delete_forever_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.trash_empty)).assertIsDisplayed()
    }

    @Test fun aFileThatCouldNotBeDeletedStaysInTheTrash() {
        show()
        confirmDeleteOfTheRow()
        requests.single().second(listOf(song))
        compose.onNodeWithTag("trash-busy").assertDoesNotExist()
        compose.onNodeWithText(song.title).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.delete_forever)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.trash_empty)).assertDoesNotExist()
    }
}
