package org.tvtorrentplayer.tv.ui.search

object SeriesReleaseBadge {

    fun line(countText: String, seriesMark: String): String {
        if (seriesMark.isBlank()) return countText
        return "$countText · $seriesMark"
    }
}
