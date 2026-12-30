package org.tvtorrentplayer.tv.playback

object FindAnotherQueryBuilder {
    fun build(cleanTitle: String?, displayTitle: String?, titleRaw: String?, year: Int?): String? {
        val title = when {
            !cleanTitle.isNullOrBlank() -> cleanTitle.trim()
            !displayTitle.isNullOrBlank() -> displayTitle.trim()
            !titleRaw.isNullOrBlank() -> titleRaw.trim()
            else -> return null
        }
        return if (year != null) "$title $year" else title
    }
}
