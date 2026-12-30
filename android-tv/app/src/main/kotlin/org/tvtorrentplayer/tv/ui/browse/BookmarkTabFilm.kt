package org.tvtorrentplayer.tv.ui.browse

object BookmarkTabFilm {

    fun line(heading: String, title: String): String {
        if (title.isBlank()) return heading
        return "$heading · $title"
    }
}
