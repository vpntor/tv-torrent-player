package org.tvtorrentplayer.tv.ui.search

object SearchSecondTitle {

    fun line(heading: String, title: String): String {
        if (heading.isBlank()) return heading
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
