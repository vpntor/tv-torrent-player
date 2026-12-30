package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.series.EpisodeWatchProgress

object PlaybackCheckpoint {
    const val INTERVAL_MS = 5_000L

    fun due(nowMs: Long, lastSavedAtMs: Long, positionMs: Long): Boolean {
        if (positionMs <= 0L) return false
        if (lastSavedAtMs <= 0L) return true
        return nowMs - lastSavedAtMs >= INTERVAL_MS
    }

    fun retrySeekMs(intentResumeMs: Long, checkpointMs: Long): Long {
        val checkpoint = checkpointMs.coerceAtLeast(0L)
        if (checkpoint > 0L) return checkpoint
        return intentResumeMs.coerceAtLeast(0L)
    }

    fun positionToKeep(previousMs: Long, incomingMs: Long, acceptRewind: Boolean): Long {
        val previous = previousMs.coerceAtLeast(0L)
        val incoming = incomingMs.coerceAtLeast(0L)
        if (incoming == 0L && previous > 0L) return previous
        if (acceptRewind) return incoming
        if (incoming + EpisodeWatchProgress.WATCHED_REMAINING_MS < previous) return previous
        return incoming
    }

    fun positionAfterRestart(): Long = 0L

    const val RESTART_LANDED_MS = 1_500L

    fun stillAtRestart(seekLanded: Boolean, liveMs: Long?): Boolean {
        if (!seekLanded) return true
        if (liveMs == null) return true
        return liveMs <= RESTART_LANDED_MS
    }

    fun durationToKeep(previousMs: Long?, incomingMs: Long?): Long? {
        val previous = previousMs?.takeIf { it > 0L }
        val incoming = incomingMs?.takeIf { it > 0L }
        if (incoming == null) return previous
        if (previous == null) return incoming
        return maxOf(previous, incoming)
    }
}
