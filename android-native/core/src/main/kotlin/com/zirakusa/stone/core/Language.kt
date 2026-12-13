package com.zirakusa.stone.core

/**
 * The language of a song, from its tag: an ISO code (639-1 or 639-2/3) or a name in one of Stone's languages.
 * Pure: the tag is kept as written; [code] says which language it is, or null when it is unknown.
 */
object Language {
    private val names = mapOf(
        "en" to listOf("en", "eng", "english", "inglés", "ingles", "anglais", "englisch", "inglese", "inglês"),
        "es" to listOf("es", "spa", "esp", "spanish", "español", "espanol", "castellano"),
        "fr" to listOf("fr", "fra", "fre", "french", "français", "francais", "francés", "frances"),
        "de" to listOf("de", "deu", "ger", "german", "deutsch", "alemán", "aleman"),
        "it" to listOf("it", "ita", "italian", "italiano", "italien"),
        "pt" to listOf("pt", "por", "portuguese", "português", "portugues", "portugués"),
        "ja" to listOf("ja", "jpn", "japanese", "japonés", "japones"),
        "ko" to listOf("ko", "kor", "korean", "coreano"),
        "zh" to listOf("zh", "zho", "chi", "chinese", "chino"),
        "ru" to listOf("ru", "rus", "russian", "ruso"),
    )
    private val byName = names.flatMap { (code, values) -> values.map { it to code } }.toMap()

    /** The language code of [tag] (e.g. «eng», «Español» → «en», «es»), or null when it is empty or unknown. */
    fun code(tag: String): String? = byName[tag.trim().lowercase()]
}
