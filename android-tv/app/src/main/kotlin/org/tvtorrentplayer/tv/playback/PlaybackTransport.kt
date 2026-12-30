package org.tvtorrentplayer.tv.playback

object PlaybackTransport {
    const val HIDE_AFTER_RESUME_MS = 2_500L

    fun formatClock(positionMs: Long): String {
        val totalSeconds = positionMs.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    fun clockText(positionMs: Long, durationMs: Long): String {
        val position = formatClock(positionMs)
        if (durationMs <= 0L) return position
        return "$position / ${formatClock(durationMs)}"
    }

    fun progressPermille(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        val clamped = positionMs.coerceIn(0L, durationMs)
        return ((clamped * 1000L) / durationMs).toInt()
    }

    data class FilmClock(val positionMs: Long, val durationMs: Long)

    fun filmClock(
        fileSizes: List<Long>,
        windowIndex: Int,
        windowPositionMs: Long,
        windowDurationMs: Long,
    ): FilmClock {
        val position = windowPositionMs.coerceAtLeast(0L)
        val windowDuration = windowDurationMs.coerceAtLeast(0L)
        if (fileSizes.size <= 1 || windowDuration <= 0L) {
            return FilmClock(position, windowDuration)
        }
        val index = windowIndex.coerceIn(0, fileSizes.lastIndex)
        val windowBytes = fileSizes[index]
        if (windowBytes <= 0L) return FilmClock(position, windowDuration)
        var before = 0L
        var total = 0L
        for (i in fileSizes.indices) {
            val bytes = fileSizes[i].coerceAtLeast(0L)
            val duration = if (bytes == 0L) 0L else windowDuration * bytes / windowBytes
            if (i < index) before += duration
            total += duration
        }
        if (total <= 0L) return FilmClock(position, windowDuration)
        val titlePosition = (before + position.coerceAtMost(windowDuration)).coerceIn(0L, total)
        return FilmClock(titlePosition, total)
    }

    fun rateKilobytesPerSec(bytesPerSec: Long): Double =
        bytesPerSec.coerceAtLeast(0L) / 1024.0

    fun visible(playbackReady: Boolean, paused: Boolean, elapsedSinceResumeMs: Long?): Boolean {
        if (!playbackReady) return false
        if (paused) return true
        val since = elapsedSinceResumeMs ?: return false
        return since in 0 until HIDE_AFTER_RESUME_MS
    }
}
