package org.tvtorrentplayer.tv.parse

import org.tvtorrentplayer.tv.search.SearchFilterPipeline

data class LlmFilmRow(
    val url: String,
    val filmKey: String,
    val titles: List<String> = emptyList(),
    val year: Int? = null,
    val confidence: Double = 0.0,
)

object ParseRefinement {
    private val imdb = Regex("""tt\d{7,8}""")
    private val yearKey = Regex("""\|(19|20)\d{2}(\||$)""")
    private val packKey = Regex("""\|(19|20)\d{2}\+(19|20)\d{2}(\||$)""")
    private val seasonRangeKey = Regex("""\|S\d{2}-S\d{2}$""")
    private const val MIN_CONFIDENCE = 0.6

    fun acceptKey(filmKey: String): Boolean {
        if (filmKey.isBlank()) return false
        if (filmKey.startsWith("ungrouped:")) return true
        if (imdb.containsMatchIn(filmKey)) return true
        if (yearKey.containsMatchIn(filmKey)) return true
        if (packKey.containsMatchIn(filmKey)) return true
        return seasonRangeKey.containsMatchIn(filmKey) && filmKey.substringBefore("|").isNotBlank()
    }

    internal fun apply(releases: List<SearchFilterPipeline.MutableRelease>, rows: List<LlmFilmRow>): Int {
        val byUrl = rows.associateBy { it.url }
        var changed = 0
        for (release in releases) {
            val row = byUrl[release.item.url] ?: continue
            if (row.confidence < MIN_CONFIDENCE) continue
            if (!acceptKey(row.filmKey)) continue
            if (release.filmKey != row.filmKey) {
                release.filmKey = row.filmKey
                changed++
            }
            if (row.titles.isNotEmpty()) release.parseTitles = row.titles
            if (row.year != null) release.parseYear = row.year
        }
        return changed
    }
}
