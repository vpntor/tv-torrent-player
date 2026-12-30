package org.tvtorrentplayer.tv.ui.details

object PlayableHeading {

    fun line(playsThis: String, playable: Int): String? {
        if (playable <= 0) return null
        return "$playsThis · $playable"
    }
}
