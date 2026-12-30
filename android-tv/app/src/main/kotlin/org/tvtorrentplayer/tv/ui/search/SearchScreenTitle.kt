package org.tvtorrentplayer.tv.ui.search

object SearchScreenTitle {

    fun line(appName: String, resultsLine: String, query: String): String {
        if (query.isBlank()) return appName
        return resultsLine
    }
}
