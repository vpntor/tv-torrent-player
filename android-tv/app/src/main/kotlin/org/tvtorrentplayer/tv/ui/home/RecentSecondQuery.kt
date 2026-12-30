package org.tvtorrentplayer.tv.ui.home

object RecentSecondQuery {

    fun line(heading: String, query: String): String {
        if (heading.isBlank()) return heading
        if (query.isBlank()) return heading
        return "$heading · $query"
    }
}
