package org.tvtorrentplayer.tv.playback

object StreamChunks {
    const val MAX_CHUNK = 256 * 1024

    fun verifiedChunk(remaining: Long, pieceLength: Int, offsetInPiece: Int): Int {
        require(pieceLength > 0 && offsetInPiece in 0 until pieceLength)
        return minOf(nextChunkSize(remaining), pieceLength - offsetInPiece)
    }

    fun nextChunkSize(remaining: Long): Int {
        if (remaining <= 0L) return 0
        return minOf(MAX_CHUNK.toLong(), remaining).toInt()
    }
}
