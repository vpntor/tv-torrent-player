package org.tvtorrentplayer.tv.ui.settings

object AdvancedHeading {

    fun line(header: String, address: String): String {
        if (address.isBlank()) return header
        return "$header · $address"
    }
}
