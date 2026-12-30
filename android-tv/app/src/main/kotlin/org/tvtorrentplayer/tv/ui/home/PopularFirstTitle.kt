package org.tvtorrentplayer.tv.ui.home

object PopularFirstTitle {

    fun line(heading: String, title: String): String {
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
