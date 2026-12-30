package org.tvtorrentplayer.tv.ui.details

object PlaysThisLeechers {

    fun line(heading: String, leechers: String): String {
        if (heading.isBlank()) return heading
        if (leechers.isBlank()) return heading
        return "$heading · $leechers"
    }
}
