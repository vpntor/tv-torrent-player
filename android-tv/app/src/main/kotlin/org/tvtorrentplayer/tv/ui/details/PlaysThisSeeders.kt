package org.tvtorrentplayer.tv.ui.details

object PlaysThisSeeders {

    fun line(heading: String, seeders: String): String {
        if (heading.isBlank()) return heading
        if (seeders.isBlank()) return heading
        return "$heading · $seeders"
    }
}
