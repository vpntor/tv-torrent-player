package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsSeries {

    fun line(title: String, seriesCount: Int): String {
        if (seriesCount <= 0) return title
        return "$title · $seriesCount"
    }
}
