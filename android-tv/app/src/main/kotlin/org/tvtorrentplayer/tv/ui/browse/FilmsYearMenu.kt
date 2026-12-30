package org.tvtorrentplayer.tv.ui.browse

import java.time.LocalDate

object FilmsYearMenu {

    data class Years(val current: Int, val previous: Int)

    fun years(year: Int): Years = Years(current = year, previous = year - 1)

    fun years(date: LocalDate): Years = years(date.year)

    fun label(filmsWord: String, year: Int): String {
        if (year <= 0) return filmsWord
        return "$filmsWord $year"
    }
}
