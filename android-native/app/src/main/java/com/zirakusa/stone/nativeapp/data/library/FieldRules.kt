package com.zirakusa.stone.nativeapp.data.library

/**
 * Pure rules (no Android) of the fields people type in Stone, so the error can show right under the field and the
 * Guardar / Crear button stays off while it is wrong.
 */
object FieldRules {
    enum class Problem { BLANK, BAD_DATE }

    /**
     * A playlist name: required. [touched] stays false until the person has typed in it, so a new, empty field does
     * not start in red.
     */
    fun playlistName(name: String, touched: Boolean = true): Problem? =
        if (touched && name.isBlank()) Problem.BLANK else null

    /**
     * A video's «Fecha»: empty, a year (AAAA), a month (AAAA-MM) or a day (AAAA-MM-DD) that exists, optionally followed
     * by a time ("2024-05-12T10:00:00Z", as files sometimes carry).
     */
    fun videoDate(text: String): Problem? {
        val value = text.trim()
        if (value.isEmpty()) return null
        val day = value.substringBefore('T')
        if (day.length != value.length && day.length != 10) return Problem.BAD_DATE
        val match = DATE.matchEntire(day) ?: return Problem.BAD_DATE
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].takeIf { it.isNotEmpty() }?.toInt() ?: return yearOk(year)
        if (month !in 1..12) return Problem.BAD_DATE
        val dayOfMonth = match.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: return yearOk(year)
        return if (dayOfMonth in 1..daysIn(year, month)) yearOk(year) else Problem.BAD_DATE
    }

    private val DATE = Regex("""(\d{4})(?:-(\d{2})(?:-(\d{2}))?)?""")

    private fun yearOk(year: Int): Problem? = if (year in 1000..2999) null else Problem.BAD_DATE

    private fun daysIn(year: Int, month: Int): Int = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}
