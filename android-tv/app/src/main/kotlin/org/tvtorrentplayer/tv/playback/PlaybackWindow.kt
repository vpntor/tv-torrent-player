package org.tvtorrentplayer.tv.playback

object PlaybackWindow {

    fun fitAhead(ahead: Long, pieceLength: Int, edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES): Long {
        val edgesAndRounding = 2 * edgeBytes + 4L * pieceLength
        return (ahead - edgesAndRounding).coerceAtLeast(minOf(ahead, PlaybackTuning.STREAM_AHEAD_MIN_BYTES))
    }

    fun wantedPieces(
        playByteInFile: Long,
        fileOffsetInTorrent: Long,
        fileSize: Long,
        pieceLength: Int,
        aheadBytes: Long = PlaybackTuning.STREAM_AHEAD_BYTES,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES,
    ): IntArray {
        if (pieceLength <= 0 || fileSize <= 0) return IntArray(0)
        val first = (fileOffsetInTorrent / pieceLength).toInt()
        val last = ((fileOffsetInTorrent + fileSize - 1) / pieceLength).toInt()
        val play = playByteInFile.coerceIn(0L, fileSize - 1)
        val windowStart = (play - keepBehindBytes).coerceAtLeast(0L)
        val windowEnd = (play + aheadBytes).coerceAtMost(fileSize - 1)
        val out = ArrayList<Int>()
        for (piece in first..last) {
            val range = fileRange(piece, fileOffsetInTorrent, fileSize, pieceLength) ?: continue
            if (overlapsEdge(range, fileSize, edgeBytes) || overlaps(range, windowStart, windowEnd)) {
                out.add(piece)
            }
        }
        return out.toIntArray()
    }

    fun piecesToDrop(
        playByteInFile: Long,
        fileOffsetInTorrent: Long,
        fileSize: Long,
        pieceLength: Int,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES,
    ): IntArray {
        if (pieceLength <= 0 || fileSize <= 0) return IntArray(0)
        val first = (fileOffsetInTorrent / pieceLength).toInt()
        val last = ((fileOffsetInTorrent + fileSize - 1) / pieceLength).toInt()
        val play = playByteInFile.coerceIn(0L, fileSize - 1)
        val dropBefore = (play - keepBehindBytes).coerceAtLeast(0L)
        val out = ArrayList<Int>()
        for (piece in first..last) {
            val range = fileRange(piece, fileOffsetInTorrent, fileSize, pieceLength) ?: continue
            if (range.last < dropBefore && !overlapsEdge(range, fileSize, edgeBytes)) {
                out.add(piece)
            }
        }
        return out.toIntArray()
    }

    fun fileRange(
        piece: Int,
        fileOffsetInTorrent: Long,
        fileSize: Long,
        pieceLength: Int,
    ): LongRange? {
        val absStart = piece.toLong() * pieceLength
        val absEnd = absStart + pieceLength
        val fileStart = fileOffsetInTorrent
        val fileEnd = fileOffsetInTorrent + fileSize
        val overlapStart = maxOf(absStart, fileStart)
        val overlapEnd = minOf(absEnd, fileEnd)
        if (overlapEnd <= overlapStart) return null
        return (overlapStart - fileStart) until (overlapEnd - fileStart)
    }

    private fun overlapsEdge(range: LongRange, fileSize: Long, edgeBytes: Long): Boolean {
        if (edgeBytes <= 0) return false
        val start = range.first
        val endExclusive = range.last + 1
        return start < edgeBytes || endExclusive > fileSize - edgeBytes
    }

    private fun overlaps(range: LongRange, start: Long, endInclusive: Long): Boolean {
        val endExclusive = range.last + 1
        return endExclusive > start && range.first <= endInclusive
    }
}
