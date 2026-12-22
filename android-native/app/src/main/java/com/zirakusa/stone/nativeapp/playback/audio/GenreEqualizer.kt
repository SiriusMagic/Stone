package com.zirakusa.stone.nativeapp.playback.audio

import com.zirakusa.stone.core.EqualizerPresets

/**
 * Equalizer by genre: maps the genre tag of a file ("Electronic", "Hard Rock", "Reggaetón"…)
 * to one of Stone's presets. Pure so it can be tested; names match the equalizer's preset cards.
 */
object GenreEqualizer {
    data class Preset(val name: String, val values: List<Int>)

    private fun preset(key: String) = EqualizerPresets.byKey(key)!!.let { Preset(it.name, it.values) }
    private val electronic = preset("electronic")
    private val metal = preset("metal")
    private val rock = preset("rock")
    private val hiphop = preset("hiphop")
    private val rnb = preset("rnb")
    private val jazz = preset("jazz")
    private val classical = preset("classical")
    private val folk = preset("folk")
    private val latin = preset("latin")
    private val pop = preset("pop")
    private val dance = preset("dance")

    /** First matching rule wins, so "Dance Pop" is dance and "Pop Rock" is rock. */
    private val rules = listOf(
        listOf("metal", "metalcore", "grindcore") to metal,
        listOf("electr", "edm", "techno", "house", "trance", "dubstep", "drum", "bass music", "synth", "electro",
            "phonk", "lo-fi", "lofi", "chill", "ambient", "idm", "breakbeat", "garage") to electronic,
        listOf("hip", "rap", "trap", "drill", "grime") to hiphop,
        listOf("r&b", "rnb", "r and b", "soul", "funk", "neo soul") to rnb,
        listOf("rock", "punk", "grunge", "emo", "alternativ", "indie", "post-hardcore") to rock,
        listOf("reggaeton", "reggaetón", "latin", "latino", "salsa", "bachata", "cumbia", "merengue", "urbano",
            "dembow", "tango", "bolero", "ranchera", "corrido", "regional mexican", "mpb", "samba", "bossa") to latin,
        listOf("jazz", "blues", "swing") to jazz,
        listOf("classic", "clásic", "orchestr", "orquest", "opera", "ópera", "baroque", "barroc", "soundtrack",
            "score", "instrumental") to classical,
        listOf("folk", "country", "acoustic", "acústic", "singer-songwriter", "cantautor") to folk,
        listOf("dance", "disco", "baile", "eurodance") to dance,
        listOf("pop", "k-pop", "kpop", "j-pop") to pop,
    )

    fun presetFor(genre: String?): Preset? {
        val value = genre?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return rules.firstOrNull { (words, _) -> words.any { it in value } }?.second
    }
}
