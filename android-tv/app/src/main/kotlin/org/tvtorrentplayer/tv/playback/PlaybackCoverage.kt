package org.tvtorrentplayer.tv.playback

data class PlaybackCoverage(
    val size: Long,
    val verified: Long,
    val readCursor: Long,
    val contiguous: Long,
) {

    val permille: Int get() = PlaybackTransport.progressPermille(verified, size)
    val complete: Boolean get() = size > 0L && verified == size
    val toEnd: Boolean get() = contiguous == size - readCursor

    fun aheadMs(clock: PlaybackTransport.FilmClock, queuedMs: Long): Long? {
        if (clock.durationMs <= 0L) return null
        val left = (clock.durationMs - clock.positionMs).coerceAtLeast(0L)
        if (toEnd) return left
        if (readCursor == 0L && clock.positionMs > 0L) return null
        val queued = if (readCursor > 0L) queuedMs.coerceIn(0L, left) else 0L
        return queued + ((left - queued).toDouble() * contiguous / (size - readCursor)).toLong()
    }

    companion object {

        inline fun measure(
            slices: List<PlaybackChain.Slice>,
            pieceLength: Int,
            cursor: Long,
            hasPiece: (Int) -> Boolean,
        ): PlaybackCoverage? {
            val size = PlaybackChain.logicalSize(slices)
            if (size <= 0L || pieceLength <= 0) return null
            val start = cursor.coerceIn(0L, size)
            var end = start
            var verified = 0L
            for (slice in slices) {
                var offset = 0L
                while (offset < slice.size) {
                    val absolute = slice.torrentOffset + offset
                    val length = minOf(slice.size - offset, pieceLength - absolute % pieceLength)
                    if (hasPiece((absolute / pieceLength).toInt())) {
                        verified += length
                        val logical = slice.logicalStart + offset
                        if (end >= logical && end < logical + length) end = logical + length
                    }
                    offset += length
                }
            }
            return PlaybackCoverage(size, verified, start, end - start)
        }
    }
}
