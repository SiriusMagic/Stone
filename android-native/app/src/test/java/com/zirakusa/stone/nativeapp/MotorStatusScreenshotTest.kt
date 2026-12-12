package com.zirakusa.stone.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.core.MotorStatus.Kind
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionState
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionState.Phase
import com.zirakusa.stone.nativeapp.feature.motor.MotorProblems
import com.zirakusa.stone.nativeapp.feature.motor.MotorStatusCard
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The conversion always says whether it really advances, is paused, or failed (and why). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotorStatusScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun everyStateIsVisible() {
        val now = System.nanoTime() / 1_000_000
        val working = ConversionState(Phase.CONVERTING, done = 11, total = 340, title = "Bohemian Rhapsody",
            songProgress = .5f, updatedAt = now)
        val problems = ConversionState(Phase.FINISHED, done = 340, total = 340, failed = 2,
            problems = listOf(ConversionState.Problem("Canción rota", "no se pudo leer: el archivo está dañado"),
                ConversionState.Problem("Otra", "formato no reconocido")))
        compose.setContent { StoneTheme { Surface(color = StonePalette.Background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MotorStatusCard(working, Kind.WORKING, onPause = {}, onRetry = {}, onHide = {})
                MotorStatusCard(working.copy(updatedAt = now - 120_000), Kind.STALLED, onPause = {}, onRetry = {})
                MotorStatusCard(working.copy(phase = Phase.PAUSED), Kind.PAUSED, onPause = {}, onRetry = {})
                MotorStatusCard(working.copy(phase = Phase.FAILED, error = "sin permiso para la carpeta"), Kind.FAILED,
                    onPause = {}, onRetry = {})
                MotorStatusCard(problems, Kind.PROBLEMS, onPause = {}, onRetry = {}, onHide = {})
                MotorProblems(problems)
            }
        } } }
        compose.onAllNodesWithText("Convirtiendo 12 de 340 · 3 %").assertCountEquals(2)
        compose.onNodeWithText("Conversión en pausa").assertIsDisplayed()
        compose.onNodeWithText("Motivo: sin permiso para la carpeta").assertIsDisplayed()
        compose.onNodeWithText("Con problemas: 2").assertIsDisplayed()
        onView(isRoot()).captureRoboImage("build/screenshots/stone-motor-status.png")
    }
}
