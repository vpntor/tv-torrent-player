package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkRowFilm {

    fun line(peers: String, title: String): String {
        if (title.isBlank()) return peers
        return "$peers · $title"
    }
}
