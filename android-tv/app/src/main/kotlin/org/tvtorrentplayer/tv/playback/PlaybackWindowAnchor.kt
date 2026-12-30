package org.tvtorrentplayer.tv.playback

object PlaybackWindowAnchor {

    const val RESTART_READ_GATE_BYTES = 2L * 1024 * 1024

    fun byteAfterRestartGate(requested: Long, gateBytes: Long): Long {
        val byte = requested.coerceAtLeast(0L)
        if (gateBytes >= 0L && byte > gateBytes) return 0L
        return byte
    }

    fun reserveFrom(mediaReadByte: Long, playbackByte: Long, fileSize: Long): Long =
        (if (mediaReadByte > 0L) mediaReadByte else playbackByte).coerceIn(0L, fileSize.coerceAtLeast(0L))

    fun holdOrFollowRead(
        playbackByte: Long,
        mediaReadByte: Long,
        aheadBytes: Long,
        keepBehindBytes: Long,
    ): Long {
        val anchor = playbackByte.coerceAtLeast(0L)
        val span = aheadBytes.coerceAtLeast(1L)
        val cushion = minOf(span / 4, keepBehindBytes.coerceAtLeast(0L))
        val step = minOf(64L * 1024 * 1024, span / 3)
        if (mediaReadByte - anchor < step) return anchor
        return maxOf(anchor, mediaReadByte - cushion)
    }

    fun afterSeek(
        playbackByte: Long,
        timeEstimate: Long,
        durationKnown: Boolean,
    ): Long {
        if (durationKnown && timeEstimate > 0L) return timeEstimate
        return playbackByte.coerceAtLeast(0L)
    }
}
