package org.tvtorrentplayer.tv.ui.details

import org.tvtorrentplayer.tv.playback.PlaybackCheckpoint
import org.tvtorrentplayer.tv.series.EpisodeProgressUi
import org.tvtorrentplayer.tv.series.EpisodeRowProgress
import org.tvtorrentplayer.tv.series.WatchPoint

object DetailsWatchUi {
    fun showRestart(positionMs: Long?): Boolean = (positionMs ?: 0L) > 0L

    fun bar(point: WatchPoint?): EpisodeProgressUi = EpisodeRowProgress.ui(point)

    fun filmResumeMs(positionMs: Long?, durationMs: Long?, fromStart: Boolean): Long {
        val position = resumeMs(positionMs, fromStart)
        return if (durationMs != null && durationMs > 0 && position >= durationMs - 1_000L &&
            position <= durationMs + 15_000L) 0L else position
    }

    fun resumeMs(positionMs: Long?, fromStart: Boolean): Long {
        if (fromStart) return PlaybackCheckpoint.positionAfterRestart()
        return positionMs?.coerceAtLeast(0L) ?: 0L
    }

    fun resumeByte(
        savedReleaseUrl: String?,
        playingReleaseUrl: String,
        playbackByte: Long?,
        resumeMs: Long,
    ): Long {
        if (resumeMs <= 0L) return 0L
        if (savedReleaseUrl.isNullOrBlank() || savedReleaseUrl != playingReleaseUrl) return 0L
        return playbackByte?.coerceAtLeast(0L) ?: 0L
    }

    fun ownResumeByte(playbackByte: Long?, resumeMs: Long): Long {
        if (resumeMs <= 0L) return 0L
        return playbackByte?.coerceAtLeast(0L) ?: 0L
    }
}
