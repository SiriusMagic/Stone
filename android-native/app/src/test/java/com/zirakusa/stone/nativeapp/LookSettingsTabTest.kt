package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.feature.settings.look.LookSettings
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ajustes › Temas y personalización: changing the text size (which changes the density of the
 * whole app) must keep the open tab, not jump back to "Apariencia".
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class LookSettingsTabTest {
    @get:Rule val compose = createComposeRule()
    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private fun count(id: Int) = compose.onAllNodesWithText(text(id)).fetchSemanticsNodes().size
    @After fun resetScale() { StoneLook.fontScale = 1f }

    @Test fun changingTextSizeKeepsThePlayerTab() {
        compose.setContent { StoneTheme("dark") { LookSettings(null, "dark") {} } }
        compose.onAllNodesWithText(text(R.string.look_tab_player))[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("before: font=${count(R.string.custom_font_size)} theme=${count(R.string.settings_theme)}",
            count(R.string.custom_font_size) > 0)
        // What the text-size slider does on each step: the density of the whole app changes.
        compose.runOnIdle { StoneLook.fontScale = 1.2f }
        compose.waitForIdle()
        assertTrue("after 120%: font=${count(R.string.custom_font_size)} theme=${count(R.string.settings_theme)}",
            count(R.string.custom_font_size) > 0)
        compose.runOnIdle { StoneLook.fontScale = 1.4f }
        compose.waitForIdle()
        assertTrue("after 140%: font=${count(R.string.custom_font_size)} theme=${count(R.string.settings_theme)}",
            count(R.string.custom_font_size) > 0)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class SettingsPanelFontSizeTest {
    @get:Rule val compose = createComposeRule()
    private fun text(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)
    private fun count(id: Int) = compose.onAllNodesWithText(text(id)).fetchSemanticsNodes().size
    @After fun resetScale() { StoneLook.fontScale = 1f }

    @Test fun textSizeInsideSettingsKeepsThePlayerTab() {
        val page = androidx.compose.runtime.mutableStateOf<String?>("custom")
        compose.setContent { StoneTheme {
            com.zirakusa.stone.nativeapp.feature.settings.SettingsPanel("dark", {}, "es", {}, null, page.value,
                { page.value = it }, {}, {}, null)
        } }
        compose.waitForIdle()
        compose.onAllNodesWithText(text(R.string.look_tab_player))[0].performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("before: page=${page.value} font=${count(R.string.custom_font_size)}", count(R.string.custom_font_size) > 0)
        compose.runOnIdle { StoneLook.fontScale = 1.2f }
        compose.waitForIdle()
        assertTrue("after: page=${page.value} font=${count(R.string.custom_font_size)} theme=${count(R.string.settings_theme)}",
            count(R.string.custom_font_size) > 0)
    }
}
