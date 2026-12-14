package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.feature.library.LibraryScreen
import com.zirakusa.stone.nativeapp.feature.library.LibraryState
import com.zirakusa.stone.nativeapp.ui.components.StoneErrorState
import com.zirakusa.stone.nativeapp.ui.components.StoneFieldError
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Estados y errores»: silhouette while loading, empty with its action, errors with a way out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoneStatesScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test fun whileTheLibraryLoadsItShowsItsSilhouetteInsteadOfEmpty() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(loading = true), true, {}, { _, _ -> }, Modifier.fillMaxSize())
        } } }
        compose.onNodeWithText(text(R.string.no_songs)).assertDoesNotExist()
        compose.onNodeWithContentDescription(text(R.string.state_loading)).assertExists()
    }

    @Test fun anEmptyLibrarySaysWhatToDoAndOpensTheFolderPicker() {
        var folderRequests = 0
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(), true, { folderRequests++ }, { _, _ -> }, Modifier.fillMaxSize())
        } } }
        compose.onNodeWithText(text(R.string.state_songs_message)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.state_songs_action)).performClick()
        assertEquals(1, folderRequests)
    }

    @Test fun aFailedUpdateOffersRetry() {
        var retries = 0
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            LibraryScreen(LibraryState(failed = true), true, {}, { _, _ -> }, Modifier.fillMaxSize(),
                onRetryScan = { retries++ })
        } } }
        compose.onNodeWithText(text(R.string.scan_failed)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.state_retry)).performClick()
        assertEquals(1, retries)
    }

    @Test fun anErrorAlwaysHasAWayBackAndRetryWhenItHelps() {
        var back = 0
        var retry = 0
        compose.setContent { StoneTheme { StoneErrorState(onBack = { back++ }, onRetry = { retry++ }) } }
        compose.onNodeWithText(text(R.string.state_error_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.state_back)).performClick()
        compose.onNodeWithText(text(R.string.state_retry)).performClick()
        assertEquals(1, back)
        assertEquals(1, retry)
    }

    @Test fun aFieldErrorShowsOnlyWhileThereIsOne() {
        var message by mutableStateOf<String?>(null)
        compose.setContent { StoneTheme { StoneFieldError(message) } }
        val required = text(R.string.state_playlist_name_required)
        compose.onNodeWithText(required).assertDoesNotExist()
        message = required
        compose.waitForIdle()
        compose.onNodeWithText(required).assertIsDisplayed()
    }
}
