package org.tvtorrentplayer.tv.data.continuewatching

object ContinueWatchingProgress {
    fun line(clock: String?, percent: Int?): String? {
        if (clock.isNullOrBlank()) return null
        if (percent == null || percent !in 0..100) return clock
        return "$clock · $percent%"
    }
}
