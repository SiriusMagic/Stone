package com.zirakusa.stone.nativeapp.data.library.convert

/** Reglas puras del convertidor (sin Android): qué archivos entran, cómo se llaman y cuáles se saltan. */
object Mmpt2Naming {
    /** Videos que el convertidor pasa a `.mmpt5`. Uno sin imagen sale como `.mmpt2`. */
    val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp", "3g2", "mkv", "webm")

    /** Lo que el convertidor acepta: lo decodifica Android, así que depende de los formatos que traiga el teléfono. */
    val SOURCE_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav") + VIDEO_EXTENSIONS

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isSource(name: String): Boolean = name.contains('.') && extensionOf(name) in SOURCE_EXTENSIONS

    fun isVideoSource(name: String): Boolean = name.contains('.') && extensionOf(name) in VIDEO_EXTENSIONS

    /** «Canción.mp3» → «Canción»: base del nombre de salida. No cambiar: decide qué ya está convertido. */
    fun titleOf(name: String): String = name.substringBeforeLast('.')

    /**
     * Título de reserva cuando el original no trae etiqueta de título: «_Let_s_raise__(MP3_320K).mp3» →
     * «Let s raise (MP3 320K)». Los guiones bajos de las descargas pasan a espacios.
     */
    fun displayTitleOf(name: String): String =
        titleOf(name).replace('_', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { titleOf(name) }

    /**
     * Una tarea por archivo de origen, en el mismo orden. [skip]: ya existe su salida, no se toca. Un video sale como
     * `.mmpt5` ([output]); si resulta no tener imagen, su sonido sale como [audioOutput] (`.mmpt2`), que se salta si
     * ya existe ([audioExists]).
     */
    data class Job(val source: String, val output: String, val skip: Boolean,
        val audioOutput: String = output, val audioExists: Boolean = skip) {
        val video: Boolean get() = output.endsWith(".mmpt5")
    }

    /**
     * Nombres de salida para los originales de una carpeta. Dos originales que comparten nombre («a.mp3» y
     * «a.m4a») no se pisan: el segundo sale como «a (2).mmpt2». Nunca se sobrescribe lo que ya existe en destino.
     */
    fun plan(sources: List<String>, existing: Set<String>): List<Job> {
        val claimed = HashSet<String>()
        fun claim(base: String, extension: String): String {
            var n = 1
            var output: String
            do {
                output = if (n == 1) "$base.$extension" else "$base ($n).$extension"
                n++
            } while (output in claimed)
            claimed += output
            return output
        }
        return sources.map { source ->
            val base = titleOf(source)
            val audio = claim(base, "mmpt2")
            if (!isVideoSource(source)) return@map Job(source, audio, skip = audio in existing)
            val video = claim(base, "mmpt5")
            Job(source, video, skip = video in existing, audioOutput = audio, audioExists = audio in existing)
        }
    }
}
