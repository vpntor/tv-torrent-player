package org.tvtorrentplayer.tv.ui.home

object CwHeadingPercent {

    fun line(heading: String, percent: Int?): String {
        if (heading.isBlank()) return heading
        if (percent == null || percent !in 0..100) return heading
        return "$heading · $percent%"
    }
}
