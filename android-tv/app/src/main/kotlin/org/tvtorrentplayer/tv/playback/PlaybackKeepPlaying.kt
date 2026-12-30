package org.tvtorrentplayer.tv.playback

object PlaybackPieceOrder {
    const val RANK_FILE_EDGE = 3
    const val RANK_REST_OF_WINDOW = 2

    const val EDGE_DEADLINE_MS = 2_000

    fun readDeadlineMs(picture: Boolean, start: Long, length: Long): Int =
        if (picture || (start > 0L && length in 1..PlaybackTuning.STREAM_EDGE_BYTES)) 0 else EDGE_DEADLINE_MS

    fun rankAhead(piecesAhead: Int): Int = when {
        piecesAhead <= 0 -> 7
        piecesAhead == 1 -> 6
        piecesAhead <= 4 -> 5
        else -> 4
    }

    fun openingDeadlineMs(piece: Int, header: Int, index: Int, center: Int): Int? = when (piece) {
        header, center -> 0
        index -> 50
        else -> null
    }

    fun deadlineMs(piecesAhead: Int, atFileEdge: Boolean): Int? = when {
        piecesAhead in 0..8 -> piecesAhead * 100
        atFileEdge -> EDGE_DEADLINE_MS
        else -> null
    }
}

object PlaybackProgress {
    fun waitingForPeers(peers: Int, advancing: Boolean, finished: Boolean, paused: Boolean, ended: Boolean) =
        peers == 0 && !advancing && !finished && !paused && !ended

    fun isPlayingThrough(
        positionAdvanced: Boolean,
        readyAndPlaying: Boolean,
        bufferAheadMs: Long,
        peers: Int,
    ): Boolean {
        if (peers > 0 && !positionAdvanced) return false
        if (!positionAdvanced) return false
        return readyAndPlaying &&
            bufferAheadMs >= PlaybackTuning.REBUFFER_THRESHOLD_SECONDS * 1000L
    }
}
