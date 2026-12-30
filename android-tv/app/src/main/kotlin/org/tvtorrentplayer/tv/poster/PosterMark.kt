package org.tvtorrentplayer.tv.poster

import java.util.Locale

object PosterMark {

    private val YEAR_WORDS = setOf("год", "года", "году", "годом", "year")

    val backgrounds: IntArray = intArrayOf(
        0xFF1E3A5F.toInt(),
        0xFF3A2A4A.toInt(),
        0xFF1E4034.toInt(),
        0xFF4A3224.toInt(),
        0xFF2C3A48.toInt(),
        0xFF243044.toInt(),
        0xFF3A2430.toInt(),
        0xFF243830.toInt(),
    )

    fun letters(title: String): String {
        val name = title.substringBefore(" (").trim()
        if (name.isEmpty()) return ""
        val word = name.split(Regex("\\s+"))
            .map { part -> part.filter { it.isLetter() } }
            .firstOrNull { part ->
                part.isNotEmpty() && part.lowercase(Locale.forLanguageTag("ru")) !in YEAR_WORDS
            }
            ?: return ""
        return word.take(2).uppercase(Locale.forLanguageTag("ru"))
    }

    fun background(title: String): Int {
        val key = title.substringBefore(" (").trim().lowercase(Locale.forLanguageTag("ru"))
        if (key.isEmpty()) return backgrounds[0]
        val index = (key.hashCode() and Int.MAX_VALUE) % backgrounds.size
        return backgrounds[index]
    }
}
