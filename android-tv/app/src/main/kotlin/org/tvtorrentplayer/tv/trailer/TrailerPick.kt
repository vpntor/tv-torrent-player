package org.tvtorrentplayer.tv.trailer

data class TrailerClip(
    val site: String,
    val type: String,
    val language: String,
    val youtubeKey: String,
    val official: Boolean,
)

object TrailerPick {

    fun requestedLanguage(raw: String): String {
        val primary = raw.lowercase().substringBefore('-').substringBefore('_')
        return when (primary) {
            "ru", "rus" -> "ru"
            "uk", "ukr" -> "uk"
            "en", "eng" -> "en"
            else -> if (primary.length == 2) primary else "en"
        }
    }

    fun youtubeKey(clips: List<TrailerClip>, targetLanguage: String): String? {
        val wanted = requestedLanguage(targetLanguage)
        return pick(clips, wanted) ?: if (wanted != "en") pick(clips, "en") else null
    }

    private fun pick(clips: List<TrailerClip>, language: String): String? =
        clips
            .asSequence()
            .filter { it.site.equals("YouTube", ignoreCase = true) }
            .filter { it.type.equals("Trailer", ignoreCase = true) }
            .filter { it.language.equals(language, ignoreCase = true) }
            .filter { it.youtubeKey.isNotBlank() }
            .sortedByDescending { it.official }
            .map { it.youtubeKey.trim() }
            .firstOrNull()
}
