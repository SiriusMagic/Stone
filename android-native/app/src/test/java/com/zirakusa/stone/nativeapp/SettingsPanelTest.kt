package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.zirakusa.stone.nativeapp.feature.settings.SettingsPanel
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ajustes: dragging down only scrolls; Android's back gesture is the way out. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class SettingsPanelTest {
    @get:Rule val compose = createComposeRule()
    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test fun swipingDownDoesNotCloseAndBackGoesUpThenCloses() {
        var closes = 0
        val page = mutableStateOf<String?>(null)
        compose.setContent { StoneTheme {
            SettingsPanel("dark", {}, "es", {}, null, page.value, { page.value = it }, { closes++ }, {}, null)
        } }
        compose.onAllNodesWithText(text(R.string.settings))[0].performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertEquals(0, closes)
        compose.onAllNodesWithText(text(R.string.settings))[0].assertIsDisplayed()
        // A sub-page: back returns to the menu, then back closes Ajustes.
        page.value = "custom"
        compose.onAllNodesWithText(text(R.string.personalization_title))[0].assertIsDisplayed()
        Espresso.pressBack()
        compose.waitForIdle()
        assertNull(page.value)
        assertEquals(0, closes)
        Espresso.pressBack()
        compose.waitForIdle()
        assertEquals(1, closes)
    }
}
