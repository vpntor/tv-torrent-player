package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkRowPeers {

    fun line(seedersLine: String, withLeechers: String): String {
        if (withLeechers.isBlank()) return seedersLine
        return withLeechers
    }
}
