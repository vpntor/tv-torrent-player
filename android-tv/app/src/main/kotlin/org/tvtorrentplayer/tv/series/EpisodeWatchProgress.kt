package org.tvtorrentplayer.tv.series

data class EpisodeSlot(
    val fileIndex: Int,
    val season: Int?,
    val episode: Int,
)

data class WatchPoint(
    val positionMs: Long,
    val durationMs: Long?,
    val updatedAtMs: Long = 0L,
    val playbackByte: Long? = null,
    val fileSizeBytes: Long? = null,
)

data class EpisodeStart(
    val fileIndex: Int,
    val positionMs: Long,
)

enum class EpisodeWatchMark {
    UNWATCHED,
    PARTIAL,
    WATCHED,
}

data class EpisodeProgressUi(
    val mark: EpisodeWatchMark,
    val barPermille: Int,
    val showCheck: Boolean,
)

object EpisodeRowProgress {
    const val BAR_MAX = 1000

    const val UNKNOWN_DURATION_PERMILLE = 80

    fun ui(point: WatchPoint?): EpisodeProgressUi {
        val mark = mark(point)
        return EpisodeProgressUi(
            mark = mark,
            barPermille = barPermille(point, mark),
            showCheck = mark == EpisodeWatchMark.WATCHED,
        )
    }

    fun mark(point: WatchPoint?): EpisodeWatchMark {
        if (point == null || point.positionMs <= 0L) return EpisodeWatchMark.UNWATCHED
        if (EpisodeWatchProgress.isWatched(
                point.positionMs,
                point.durationMs,
                point.playbackByte,
                point.fileSizeBytes,
            )
        ) {
            return EpisodeWatchMark.WATCHED
        }
        return EpisodeWatchMark.PARTIAL
    }

    private fun barPermille(point: WatchPoint?, mark: EpisodeWatchMark): Int {
        return when (mark) {
            EpisodeWatchMark.UNWATCHED -> 0
            EpisodeWatchMark.WATCHED -> BAR_MAX
            EpisodeWatchMark.PARTIAL -> {
                val saved = point ?: return 0
                val duration = saved.durationMs
                if (duration == null || duration <= 0L) return UNKNOWN_DURATION_PERMILLE
                val fraction = (saved.positionMs.coerceAtLeast(0L) * BAR_MAX) / duration
                fraction.toInt().coerceIn(1, BAR_MAX - 1)
            }
        }
    }
}

object EpisodeWatchProgress {
    const val WATCHED_REMAINING_MS = 15_000L

    private const val FILE_TAIL_SLACK_MS = 60_000L

    fun isWatched(
        positionMs: Long,
        durationMs: Long?,
        playbackByte: Long? = null,
        fileSizeBytes: Long? = null,
    ): Boolean {
        if (durationMs == null || durationMs <= 0L) return false
        if (durationMs <= WATCHED_REMAINING_MS) return false
        if (positionMs - durationMs > WATCHED_REMAINING_MS) return false
        val remaining = durationMs - positionMs
        if (remaining > WATCHED_REMAINING_MS) return false
        if (unreadTailMs(positionMs, playbackByte, fileSizeBytes) > FILE_TAIL_SLACK_MS) return false
        return true
    }

    private fun unreadTailMs(positionMs: Long, playbackByte: Long?, fileSizeBytes: Long?): Double {
        if (positionMs <= 0L || playbackByte == null || fileSizeBytes == null) return 0.0
        if (playbackByte <= 0L || fileSizeBytes <= playbackByte) return 0.0
        return (fileSizeBytes - playbackByte).toDouble() * positionMs.toDouble() / playbackByte.toDouble()
    }

    private fun watched(point: WatchPoint): Boolean = isWatched(
        point.positionMs,
        point.durationMs,
        point.playbackByte,
        point.fileSizeBytes,
    )

    fun nextStart(order: List<EpisodeSlot>, points: Map<Int, WatchPoint>): EpisodeStart? {
        if (order.isEmpty()) return null
        val anchor = order.maxWithOrNull(compareBy { points[it.fileIndex]?.updatedAtMs ?: Long.MIN_VALUE })
        val anchorPoint = anchor?.let { points[it.fileIndex] }
        if (anchor == null || anchorPoint == null || anchorPoint.updatedAtMs <= 0L) {
            return EpisodeStart(order.first().fileIndex, 0L)
        }
        if (!watched(anchorPoint)) {
            return EpisodeStart(anchor.fileIndex, anchorPoint.positionMs.coerceAtLeast(0L))
        }
        val after = order.dropWhile { it.fileIndex != anchor.fileIndex }.drop(1)
        val next = (after + order.takeWhile { it.fileIndex != anchor.fileIndex })
            .firstOrNull { slot ->
                val point = points[slot.fileIndex]
                point == null || !watched(point)
            }
        if (next == null) return EpisodeStart(order.first().fileIndex, 0L)
        val saved = points[next.fileIndex]
        val resume = if (saved != null && !watched(saved)) {
            saved.positionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        return EpisodeStart(next.fileIndex, resume)
    }
}
