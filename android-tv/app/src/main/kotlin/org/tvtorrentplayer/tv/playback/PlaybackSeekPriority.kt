package org.tvtorrentplayer.tv.playback

object PlaybackSeekPriority {
    const val PASSIVE_MOVE_BYTES = 8L * 1024 * 1024
    const val URGENT_LEAD = 8

    const val PICTURE_READ_SLACK_BYTES = 16L * 1024 * 1024

    const val SEEK_LOCK_SLACK_BYTES = 64L * 1024 * 1024

    fun shouldRetarget(playbackByte: Long, requestedByte: Long, explicitSeek: Boolean): Boolean {
        if (requestedByte == playbackByte) return false
        if (explicitSeek) return true
        return kotlin.math.abs(requestedByte - playbackByte) >= PASSIVE_MOVE_BYTES
    }

    fun requestedByte(byteOffset: Long, gateBytes: Long, explicitSeek: Boolean): Long {
        val byte = byteOffset.coerceAtLeast(0L)
        if (explicitSeek) return byte
        return PlaybackWindowAnchor.byteAfterRestartGate(byte, gateBytes)
    }

    fun urgentLead(pieceBytes: Int): Int =
        if (pieceBytes <= 0) URGENT_LEAD else ((32 shl 20) / pieceBytes).coerceIn(1, URGENT_LEAD)

    fun urgentPieces(center: Int, pieceCount: Int, lead: Int = URGENT_LEAD): IntArray {
        if (pieceCount <= 0 || center !in 0 until pieceCount) return IntArray(0)
        val last = minOf(pieceCount - 1, center + lead.coerceAtLeast(0))
        return (center..last).toList().toIntArray()
    }

    fun shouldFollowPictureRead(windowByte: Long, readByte: Long): Boolean {
        val window = windowByte.coerceAtLeast(0L)
        val read = readByte.coerceAtLeast(0L)
        if (read <= PlaybackTuning.STREAM_EDGE_BYTES && window > PlaybackTuning.STREAM_EDGE_BYTES) {
            return false
        }
        return kotlin.math.abs(read - window) >= 1L * 1024 * 1024
    }

    fun acceptRange(window: Long, read: Long, lock: Long, superseded: Boolean): Boolean {
        if (superseded) return false
        if (lock < 0L) return shouldFollowPictureRead(window, read)
        return lock <= PlaybackTuning.STREAM_EDGE_BYTES || read > PlaybackTuning.STREAM_EDGE_BYTES
    }

    fun urgentRead(
        logicalByte: Long,
        windowByte: Long,
        readCursor: Long,
        lock: Long,
        superseded: Boolean,
    ): Boolean {
        if (superseded || !readMatchesSeek(logicalByte, lock)) return false
        return mayDeadlinePiece(logicalByte, windowByte, true) ||
            (lock < 0L && readCursor > 0L && logicalByte == readCursor)
    }

    fun windowWhileSeeking(
        playbackByte: Long,
        mediaReadByte: Long,
        aheadBytes: Long,
        keepBehindBytes: Long,
        seekLockByte: Long,
    ): Long {
        if (seekLockByte >= 0L) return playbackByte.coerceAtLeast(0L)
        return PlaybackWindowAnchor.holdOrFollowRead(
            playbackByte,
            mediaReadByte,
            aheadBytes,
            keepBehindBytes,
        )
    }

    fun readMatchesSeek(readByte: Long, seekLockByte: Long, slackBytes: Long = SEEK_LOCK_SLACK_BYTES): Boolean {
        if (seekLockByte < 0L) return true
        return kotlin.math.abs(readByte - seekLockByte) <= slackBytes
    }

    fun mayDeadlinePiece(
        logicalByte: Long,
        windowByte: Long,
        followsPicture: Boolean,
        slackBytes: Long = PICTURE_READ_SLACK_BYTES,
    ): Boolean {
        if (!followsPicture) return true
        val slack = slackBytes.coerceAtLeast(0L)
        if (kotlin.math.abs(logicalByte - windowByte) <= slack) return true
        return windowByte <= 0L && logicalByte <= slack
    }
}
