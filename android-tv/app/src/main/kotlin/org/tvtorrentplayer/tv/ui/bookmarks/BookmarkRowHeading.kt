package org.tvtorrentplayer.tv.ui.bookmarks

object BookmarkRowHeading {

    fun line(seeders: Int, formatted: String): String {
        if (seeders < 0) return ""
        if (formatted.isBlank()) return ""
        return formatted
    }
}
