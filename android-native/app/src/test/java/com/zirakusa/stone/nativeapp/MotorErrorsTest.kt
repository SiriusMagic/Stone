package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.motor.MotorErrors
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lo que el teléfono no decodifica se dice claramente, con el nombre del formato. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es")
class MotorErrorsTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test fun codesBecomeSentences() {
        assertEquals("Este teléfono no trae decodificador para ALAC.", MotorErrors.text(resources, "codec:audio/alac"))
        assertEquals("El archivo está dañado o no es de audio ni video.", MotorErrors.text(resources, "damaged"))
        assertEquals(MotorErrors.text(resources, "damaged"), MotorErrors.text(resources, "unknown"))
        assertEquals("Es demasiado larga para convertirla.", MotorErrors.text(resources, "toolong"))
        assertEquals("otro error", MotorErrors.text(resources, "otro error"))
    }

    @Test fun codecNamesAreTheOnesPeopleKnow() {
        assertEquals("MS-WMA", MotorErrors.codecName("audio/x-ms-wma"))
        assertEquals("HEVC", MotorErrors.codecName("video/hevc"))
        assertEquals("?", MotorErrors.codecName(""))
    }
}
