package com.zirakusa.stone.core

import java.text.Normalizer

/**
 * Voice recordings, call recordings and voice notes that Android indexes as audio: they are not music, so the library
 * hides them on its own (like other players do). A file counts as one when a folder on its path is a recorder's folder
 * («Recordings», «Call», «WhatsApp Voice Notes», «Grabaciones»…) or its name is a recorder's («PTT-20261201-WA0003»,
 * «Recording_012», «REC20261201_101500»). Android 12+ also marks them itself (IS_RECORDING), which the scanner reads.
 * A file hidden by mistake can be shown again from Ajustes › Archivos ocultos. Pure.
 */
object Recordings {
    private val folders = setOf(
        "recordings", "recording", "recorder", "recorders", "soundrecorder", "soundrecordings", "voicerecorder",
        "voicerecordings", "audiorecorder", "audiorecordings", "call", "calls", "callrecordings", "callrecording",
        "callrecorder", "callrec", "voicenotes", "voicememos", "whatsappvoicenotes", "whatsappbusinessvoicenotes",
        "grabaciones", "grabacion", "grabadora", "grabadoradevoz", "notasdevoz", "grabacionesdellamadas", "llamadas",
    )
    private val names = Regex(
        "^(?:ptt-\\d{8}-wa\\d+|rec[ _-]?\\d{6,}.*|(?:voice|audio|sound|call)?[ _-]?record(?:ing)?[ _-]?\\d+.*" +
            "|(?:voice|nota de voz|memo|grabacion|grabación)[ _-]?\\d+.*|call[ _-]?rec.*|llamada[ _-].*\\d{6,}.*)$",
        RegexOption.IGNORE_CASE)

    /** [path]: the file's folders («Music/Recordings/» or «primary:WhatsApp/Media/WhatsApp Voice Notes/202349»). */
    fun matches(path: String, name: String): Boolean =
        path.split('/', ':', '\\').any { key(it) in folders } || names.matches(name.substringBeforeLast('.').trim())

    private fun key(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").filter { it.isLetterOrDigit() }
}
