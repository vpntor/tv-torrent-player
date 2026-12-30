package org.tvtorrentplayer.tv.ui.details

object PlaysThisCodec {

    fun line(heading: String, codec: String): String {
        if (heading.isBlank()) return heading
        if (codec.isBlank()) return heading
        return "$heading · $codec"
    }
}
