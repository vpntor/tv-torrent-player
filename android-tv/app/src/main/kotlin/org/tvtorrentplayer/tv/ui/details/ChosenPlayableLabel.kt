package org.tvtorrentplayer.tv.ui.details

object ChosenPlayableLabel {

    fun line(playsThis: String, size: String): String {
        if (size.isBlank()) return playsThis
        return "$playsThis · $size"
    }
}
