package com.zirakusa.stone.nativeapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.nativeapp.feature.settings.feedback.FeedbackDetail
import com.zirakusa.stone.nativeapp.feature.library.components.LayoutSelector
import com.zirakusa.stone.nativeapp.feature.settings.look.MascotPicker
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryLayout
import com.zirakusa.stone.nativeapp.feature.onboarding.OnboardingScreen
import com.zirakusa.stone.nativeapp.ui.theme.LauncherIcon
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Screenshots of the welcome, feedback form, mascot picker and icon-only layout switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WelcomeAndFeedbackScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomeLanguageStep() {
        compose.setContent { StoneTheme { OnboardingScreen("es", onLanguage = {}, onFinished = {}) } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-welcome-language.png")
    }

    @Test fun volumeOverlayAndLegalText() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 24.dp)) {
                com.zirakusa.stone.nativeapp.ui.system.VolumeOverlay(
                    com.zirakusa.stone.nativeapp.playback.StonePlaybackService.VolumeUiState(20, 1, true, 150))
                Column(Modifier.padding(24.dp)) {
                    com.zirakusa.stone.nativeapp.feature.settings.LegalDocument("privacy")
                }
            }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-volume-legal.png")
    }

    @Test fun feedbackForm() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) { FeedbackDetail(true) {} }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-feedback.png")
    }

    @Test fun mascotPickerAndLayoutSwitch() {
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            Column(Modifier.padding(24.dp)) {
                LayoutSelector(VideoLibraryLayout.COMPACT, {})
                MascotPicker(LauncherIcon.PANDA) {}
            }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-mascots-layout.png")
    }

    /** Temas y personalización: live preview, three tabs, and "Girar al reproducir" under Redonda. */
    @Test fun personalizationHasPreviewTabsAndSpinSwitch() {
        val look = com.zirakusa.stone.nativeapp.ui.theme.StoneLook
        fun text(id: Int) = androidx.test.core.app.ApplicationProvider
            .getApplicationContext<android.content.Context>().getString(id)
        look.artworkShape = "square"
        compose.setContent { StoneTheme { Surface(color = StonePalette.Surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                com.zirakusa.stone.nativeapp.feature.settings.look.LookSettings(null, "dark") {}
            }
        } } }
        onView(isRoot()).captureRoboImage("build/screenshots/stone-personalization.png")
        compose.onNodeWithTag("look-preview").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.theme_amoled)).assertExists()
        compose.onNodeWithText(text(R.string.look_tab_player)).performClick()
        compose.onNodeWithText(text(R.string.artwork_spin)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.artwork_round)).performClick()
        org.junit.Assert.assertEquals("round_spin", look.artworkShape)
        compose.onNodeWithText(text(R.string.artwork_spin)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.look_tab_identity)).performClick()
        compose.onNodeWithText(text(R.string.custom_shortcut)).assertExists()
        look.artworkShape = "square"
    }
}
