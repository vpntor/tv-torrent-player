package org.tvtorrentplayer.tv.ui.settings

object MaxSizeLabel {

    fun line(gb: Int, upTo: String, unlimited: String): String {
        if (gb <= 0) return unlimited
        if (upTo.isBlank()) return unlimited
        return upTo
    }
}
