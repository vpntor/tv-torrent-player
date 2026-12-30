package org.tvtorrentplayer.tv.ui.home

object RecentFirstQuery {

    fun line(heading: String, query: String): String {
        if (query.isBlank()) return heading
        return "$heading · $query"
    }
}
