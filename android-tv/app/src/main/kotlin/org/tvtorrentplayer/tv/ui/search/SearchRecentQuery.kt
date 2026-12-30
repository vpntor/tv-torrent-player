package org.tvtorrentplayer.tv.ui.search

object SearchRecentQuery {

    fun line(heading: String, query: String): String {
        if (query.isBlank()) return heading
        return "$heading · $query"
    }
}
