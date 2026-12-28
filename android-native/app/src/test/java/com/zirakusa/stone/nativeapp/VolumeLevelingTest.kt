package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.feature.settings.TransitionSettings
import com.zirakusa.stone.nativeapp.playback.motor.Loudness
import com.zirakusa.stone.nativeapp.playback.motor.LoudnessStore
import com.zirakusa.stone.nativeapp.playback.motor.MotorEffects
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Igualar el volumen»: el ajuste y lo medido. Cómo suena se prueba en Rust (`volumen.rs`, `player.rs`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w400dp-h500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VolumeLevelingTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After fun off() { MotorEffects.leveling = false; StoneSettingsStore(context).setBoolean("volumeLeveling", false) }

    @Test fun theSwitchStartsOffAndIsAppliedAndSaved() {
        val store = StoneSettingsStore(context)
        assertFalse(store.read().volumeLeveling)
        compose.setContent { Column { TransitionSettings(store) } }
        compose.onNodeWithText("Igualar el volumen").assertExists()
        compose.onAllNodes(isToggleable())[2].performClick()
        compose.waitForIdle()
        assertTrue(MotorEffects.leveling); assertTrue(StoneSettingsStore(context).read().volumeLeveling)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volume-leveling.png")
    }

    @Test fun whatWasMeasuredIsKeptWithoutTheSongName() {
        val store = LoudnessStore(context); val uri = "content://media/external/audio/media/Mi canción secreta de Ana"
        assertNull(store.known(uri))
        store.keep(uri, Loudness(-9.5f, 0.98f))
        assertEquals(Loudness(-9.5f, 0.98f), LoudnessStore(context).known(uri))
        assertNull(store.known("$uri 2"))
        val saved = context.getSharedPreferences("loudness", Context.MODE_PRIVATE).all.toString()
        assertFalse(saved, "Ana" in saved || "secreta" in saved)
        listOf(null, "", "x", "1", "NaN,1", "1,2,3").forEach { assertNull(it, Loudness.parse(it)) }
        store.release()
    }
}
