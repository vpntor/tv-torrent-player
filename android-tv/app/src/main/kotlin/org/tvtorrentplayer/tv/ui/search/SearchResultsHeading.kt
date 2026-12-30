package org.tvtorrentplayer.tv.ui.search

object SearchResultsHeading {

    fun line(header: String, query: String, count: Int): String {
        val trimmed = query.trim()
        val base = if (trimmed.isEmpty()) header else "$header · $trimmed"
        if (count <= 0) return base
        return "$base · $count"
    }
}
