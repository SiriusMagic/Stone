package com.zirakusa.stone.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingsTest {
    @Test fun recorderFoldersAreRecordings() {
        assertTrue(Recordings.matches("Recordings/", "Nueva grabación.m4a"))
        assertTrue(Recordings.matches("MIUI/sound_recorder/call_rec/", "Ana (0991234567)_20261201.mp3"))
        assertTrue(Recordings.matches("primary:Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/202349", "audio.opus"))
        assertTrue(Recordings.matches("Music/Grabaciones/", "Clase de inglés.m4a"))
        assertTrue(Recordings.matches("Recordings/Call/", "Mamá.m4a"))
    }

    @Test fun recorderNamesAreRecordings() {
        assertTrue(Recordings.matches("Download/", "PTT-20261201-WA0003.opus"))
        assertTrue(Recordings.matches("Music/", "Recording_012.m4a"))
        assertTrue(Recordings.matches("Music/", "REC20261201_101500.wav"))
        assertTrue(Recordings.matches("", "Voice 003.m4a"))
        assertTrue(Recordings.matches("", "Grabación 7.m4a"))
    }

    @Test fun musicStaysMusic() {
        assertFalse(Recordings.matches("Music/Soda Stereo/", "De música ligera.mp3"))
        assertFalse(Recordings.matches("Download/", "AUD-20261201-WA0004.mp3"))   // a song sent by WhatsApp
        assertFalse(Recordings.matches("Music/Live Recordings 1999/", "Live in Paris.flac"))
        assertFalse(Recordings.matches("Music/", "Recuerdos.mp3"))
        assertFalse(Recordings.matches("Music/", "The Voice.mp3"))
        assertFalse(Recordings.matches("Music/", "Record Player.mp3"))
    }
}
