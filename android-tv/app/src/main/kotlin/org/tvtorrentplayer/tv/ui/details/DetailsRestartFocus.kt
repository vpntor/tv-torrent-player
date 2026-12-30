package org.tvtorrentplayer.tv.ui.details

object DetailsRestartFocus {
    fun stealBackToPlay(restartFocused: Boolean, armedByRight: Boolean): Boolean =
        restartFocused && !armedByRight
}
