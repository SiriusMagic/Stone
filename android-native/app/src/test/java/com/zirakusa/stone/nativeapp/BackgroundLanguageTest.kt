package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.data.persistence.words
import com.zirakusa.stone.nativeapp.motor.MotorErrors
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los avisos que nacen fuera de la pantalla salen en el idioma elegido en Stone, no en el del teléfono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class BackgroundLanguageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun choose(language: String) = StoneSettingsStore(context).setText("language", language)

    @Test fun noticesFollowTheLanguagePickedInStone() {
        choose("es")
        assertEquals("El archivo está dañado o no es de audio ni video.", MotorErrors.text(context.words, "damaged"))
        choose("fr")
        assertEquals("fr", context.words.configuration.locales[0].language)
        choose("en")
        assertEquals(context.resources.getString(R.string.play_error_damaged), MotorErrors.text(context.words, "damaged"))
    }
}
