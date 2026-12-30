package org.tvtorrentplayer.tv.ui.settings

object HomeNodeCardLabel {

    fun line(title: String, address: String): String {
        if (address.isBlank()) return title
        return "$title · $address"
    }
}
