package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.search.ReleaseMember

object PlaybackByteOffset {
    fun estimateByteOffset(
        positionMs: Long,
        fileSize: Long,
        member: ReleaseMember,
    ): Long {
        val durationMin = member.record?.durationMinutes
        if (durationMin != null && durationMin > 0 && fileSize > 0) {
            val fraction = positionMs.toDouble() / (durationMin * 60_000.0)
            return (fileSize * fraction).toLong()
        }
        val sizeBytes = member.sizeBytes
            ?: member.record?.fileSizeGb?.let { (it * 1_024 * 1_024 * 1_024).toLong() }
        if (durationMin != null && durationMin > 0 && sizeBytes != null && sizeBytes > 0) {
            val fraction = positionMs.toDouble() / (durationMin * 60_000.0)
            return (sizeBytes * fraction).toLong()
        }

        return 0L
    }

    fun durationKnown(member: ReleaseMember): Boolean {
        val durationMin = member.record?.durationMinutes
        return durationMin != null && durationMin > 0
    }

    fun byteAtPlayerTime(positionMs: Long, durationMs: Long, fileSize: Long): Long {
        if (fileSize <= 0L || durationMs <= 0L || positionMs <= 0L) return 0L
        val pos = positionMs.coerceAtMost(durationMs)
        return (fileSize * pos / durationMs).coerceIn(0L, fileSize - 1)
    }

    fun windowByteForSeek(
        positionMs: Long,
        playerDurationMs: Long,
        fileSize: Long,
        currentWindowByte: Long,
    ): Long {
        val current = currentWindowByte.coerceAtLeast(0L)
        if (positionMs <= 0L) {
            return if (playerDurationMs > 0L) 0L else current
        }
        val mapped = byteAtPlayerTime(positionMs, playerDurationMs, fileSize)
        return if (mapped > 0L) mapped else current
    }

    fun resumeWindowByte(
        positionMs: Long,
        fileSize: Long,
        member: ReleaseMember,
        savedPlaybackByte: Long,
    ): Long {
        val estimated = estimateByteOffset(positionMs, fileSize, member)
        if (estimated > 0L) return estimated
        if (positionMs > 0L && savedPlaybackByte > 0L) {

            return (savedPlaybackByte - PlaybackTuning.STREAM_KEEP_BEHIND_BYTES).coerceAtLeast(0L)
        }
        return 0L
    }
}
