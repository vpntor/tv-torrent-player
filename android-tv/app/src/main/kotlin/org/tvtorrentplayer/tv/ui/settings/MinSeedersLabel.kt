package org.tvtorrentplayer.tv.ui.settings

object MinSeedersLabel {

    fun line(count: Int, formatted: String): String {
        if (count < 0) return ""
        if (formatted.isBlank()) return count.toString()
        return formatted
    }
}
