package org.tvtorrentplayer.tv.search

object FilmGrouping {
    private val titleNoise = Regex(
        "(?i)\\b(WEB[- ]?DL|WEBRip|BluRay|BDRip|HDRip|DVDRip|HDTV|HDR|SDR|HEVC|x265|x264|" +
            "1080p|720p|2160p|4K|UHD|10bit|8bit|BDRip|Rip|DL)\\b",
    )
    private val punctuation = Regex("[^\\w\\s\\u0400-\\u04ff]", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("\\s+")

    fun normalizeTitleKey(fragment: String): String {
        var s = fragment.lowercase().trim().replace('ё', 'е')
        s = titleNoise.replace(s, " ")
        s = punctuation.replace(s, " ")
        s = whitespace.replace(s, " ").trim()
        if (s.isEmpty()) return "unknown"
        return if (s.length > 120) s.take(120) else s
    }

    fun normalizeGroupKey(cleanTitle: String, year: Int): String =
        "${normalizeTitleKey(cleanTitle)}|$year"

    fun isGroupedFilmKey(filmKey: String?): Boolean {
        if (filmKey.isNullOrBlank()) return false
        return !filmKey.startsWith("ungrouped:")
    }
}
