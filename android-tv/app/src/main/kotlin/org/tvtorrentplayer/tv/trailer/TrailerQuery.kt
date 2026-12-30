package org.tvtorrentplayer.tv.trailer

import java.util.Locale

sealed class TrailerTarget {
    data class Imdb(val id: String) : TrailerTarget()
    data class TitleYear(val title: String, val year: Int) : TrailerTarget()
}

object TrailerQuery {

    private val imdb = Regex("""tt\d{7,8}""", RegexOption.IGNORE_CASE)

    fun target(filmKey: String?, title: String, year: Int?): TrailerTarget? {
        val key = filmKey?.trim().orEmpty()
        val imdbId = imdb.find(key)?.value?.lowercase(Locale.ROOT)
        if (imdbId != null) return TrailerTarget.Imdb(imdbId)
        if (key.startsWith("ungrouped:")) return null
        val resolvedYear = year ?: yearFrom(key) ?: return null
        val name = title.trim().ifBlank { titleFrom(key) }
        if (name.isBlank()) return null
        return TrailerTarget.TitleYear(name, resolvedYear)
    }

    fun fold(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е').filter { it.isLetterOrDigit() }

    private fun yearFrom(filmKey: String): Int? {
        val token = filmKey.substringAfter('|', "").substringBefore('|')
        return token.toIntOrNull()?.takeIf { it in 1900..2100 }
    }

    private fun titleFrom(filmKey: String): String =
        filmKey.substringBefore('|').trim()
}
