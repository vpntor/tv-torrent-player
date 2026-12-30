package org.tvtorrentplayer.tv.ui.home

object CwTitlePercent {

    fun line(title: String, percent: Int?): String {
        if (percent == null || percent !in 0..100) return title
        return "$title · $percent%"
    }
}
