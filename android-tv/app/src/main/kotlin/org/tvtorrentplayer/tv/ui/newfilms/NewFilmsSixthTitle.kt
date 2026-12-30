package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsSixthTitle {

    fun line(heading: String, title: String): String {
        if (heading.isBlank()) return heading
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
