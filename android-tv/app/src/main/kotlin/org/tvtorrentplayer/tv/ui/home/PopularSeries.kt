package org.tvtorrentplayer.tv.ui.home

object PopularSeries {

    fun line(heading: String, seriesCount: Int): String {
        if (seriesCount <= 0) return heading
        return "$heading · $seriesCount"
    }
}
