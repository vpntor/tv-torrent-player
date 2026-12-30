package org.tvtorrentplayer.tv.playback

object DvdTitleChain {
    private val VOB = Regex("""(?i)(?:^|[\\/])VTS_(\d+)_(\d+)\.VOB$""")

    fun expand(selected: SelectedTorrentFile, all: List<SelectedTorrentFile>): List<SelectedTorrentFile> {
        val title = titleNumber(selected.path) ?: return listOf(selected)
        val parts = all.mapNotNull { file ->
            val match = VOB.find(file.path.replace('\\', '/')) ?: return@mapNotNull null
            if (match.groupValues[1] != title) return@mapNotNull null
            val part = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            if (part < 1) return@mapNotNull null
            part to file
        }.sortedBy { it.first }
        if (parts.none { it.second.index == selected.index }) return listOf(selected)
        return parts.map { it.second }
    }

    private fun titleNumber(path: String): String? {
        val match = VOB.find(path.replace('\\', '/')) ?: return null
        val part = match.groupValues[2].toIntOrNull() ?: return null
        if (part < 1) return null
        return match.groupValues[1]
    }
}

object PlaybackChain {
    data class Slice(
        val index: Int,
        val path: String,
        val size: Long,
        val logicalStart: Long,
        val torrentOffset: Long,
    )

    data class Location(val slice: Slice, val offsetInFile: Long)

    fun build(files: List<SelectedTorrentFile>, torrentOffset: (Int) -> Long): List<Slice> {
        var cursor = 0L
        return files.map { file ->
            val slice = Slice(
                index = file.index,
                path = file.path,
                size = file.size.coerceAtLeast(0L),
                logicalStart = cursor,
                torrentOffset = torrentOffset(file.index),
            )
            cursor += file.size.coerceAtLeast(0L)
            slice
        }
    }

    fun logicalSize(slices: List<Slice>): Long = slices.sumOf { it.size }

    fun resumePositionMs(chainSize: Int, savedPositionMs: Long): Long =
        if (chainSize > 1) 0L else savedPositionMs.coerceAtLeast(0L)

    fun playbackPaths(sliceCount: Int): List<String> {
        if (sliceCount <= 1) return listOf("/stream")
        return List(sliceCount) { index -> "/file/$index" }
    }

    fun locate(slices: List<Slice>, logicalByte: Long): Location? {
        val usable = slices.filter { it.size > 0L }
        if (usable.isEmpty()) return null
        val size = logicalSize(usable)
        val byte = logicalByte.coerceIn(0L, size - 1)
        for (slice in usable) {
            val end = slice.logicalStart + slice.size
            if (byte < end) {
                val offset = (byte - slice.logicalStart).coerceIn(0L, slice.size - 1)
                return Location(slice, offset)
            }
        }
        val last = usable.last()
        return Location(last, last.size - 1)
    }

    fun wantedPieces(
        logicalPlay: Long,
        slices: List<Slice>,
        pieceLength: Int,
        aheadBytes: Long = PlaybackTuning.STREAM_AHEAD_BYTES,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES,
    ): IntArray {
        if (slices.isEmpty() || pieceLength <= 0) return IntArray(0)
        val size = logicalSize(slices)
        if (size <= 0L) return IntArray(0)
        val play = logicalPlay.coerceIn(0L, size - 1)
        val winStart = (play - keepBehindBytes).coerceAtLeast(0L)
        val winEnd = (play + aheadBytes).coerceAtMost(size - 1)
        val out = LinkedHashSet<Int>()
        for ((i, slice) in slices.withIndex()) {
            if (slice.size <= 0L) continue
            val fileEnd = slice.logicalStart + slice.size
            val overlapStart = maxOf(winStart, slice.logicalStart)
            val overlapEndExclusive = minOf(winEnd + 1, fileEnd)
            if (overlapEndExclusive > overlapStart) {
                addRange(
                    out,
                    slice,
                    overlapStart - slice.logicalStart,
                    overlapEndExclusive - slice.logicalStart - 1,
                    pieceLength,
                )
            }
            if (edgeBytes > 0L && i == 0) {
                addRange(out, slice, 0L, minOf(edgeBytes, slice.size) - 1, pieceLength)
            }
            if (edgeBytes > 0L && i == slices.lastIndex) {
                val tail = (slice.size - edgeBytes).coerceAtLeast(0L)
                addRange(out, slice, tail, slice.size - 1, pieceLength)
            }
        }
        return out.toIntArray()
    }

    fun nextFileLeadPieces(
        logicalPlay: Long,
        slices: List<Slice>,
        pieceLength: Int,
        aheadBytes: Long,
        leadPieces: Int = 4,
    ): IntArray {
        if (leadPieces <= 0 || pieceLength <= 0 || aheadBytes <= 0L) return IntArray(0)
        val here = locate(slices, logicalPlay) ?: return IntArray(0)
        val next = slices.dropWhile { it.index != here.slice.index }.drop(1).firstOrNull { it.size > 0L }
            ?: return IntArray(0)
        val distance = next.logicalStart - logicalPlay
        if (distance > aheadBytes) return IntArray(0)
        val out = LinkedHashSet<Int>()
        addRange(out, next, 0L, next.size - 1, pieceLength)
        return out.take(leadPieces).toIntArray()
    }

    fun nextFileTailPieces(
        logicalPlay: Long,
        slices: List<Slice>,
        pieceLength: Int,
        aheadBytes: Long,
        edgeBytes: Long,
    ): IntArray {
        if (pieceLength <= 0 || aheadBytes <= 0L || edgeBytes <= 0L) return IntArray(0)
        val here = locate(slices, logicalPlay) ?: return IntArray(0)
        val next = slices.dropWhile { it.index != here.slice.index }.drop(1).firstOrNull { it.size > 0L }
            ?: return IntArray(0)
        if (next.logicalStart - logicalPlay > aheadBytes) return IntArray(0)
        val out = LinkedHashSet<Int>()
        val tail = (next.size - edgeBytes).coerceAtLeast(0L)
        addRange(out, next, tail, next.size - 1, pieceLength)
        return out.toIntArray()
    }

    fun piecesToDrop(
        logicalPlay: Long,
        slices: List<Slice>,
        pieceLength: Int,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES,
    ): IntArray {
        if (slices.isEmpty() || pieceLength <= 0) return IntArray(0)
        val size = logicalSize(slices)
        if (size <= 0L) return IntArray(0)
        val play = logicalPlay.coerceIn(0L, size - 1)
        val dropBefore = (play - keepBehindBytes).coerceAtLeast(0L)
        val candidates = LinkedHashSet<Int>()
        for ((i, slice) in slices.withIndex()) {
            if (slice.size <= 0L) continue
            val first = (slice.torrentOffset / pieceLength).toInt()
            val last = ((slice.torrentOffset + slice.size - 1) / pieceLength).toInt()
            for (piece in first..last) {
                val range = PlaybackWindow.fileRange(piece, slice.torrentOffset, slice.size, pieceLength) ?: continue
                val logicalLast = slice.logicalStart + range.last
                if (logicalLast >= dropBefore) continue
                if (isProtectedEdge(i, slices.lastIndex, range, slice.size, edgeBytes)) continue
                candidates.add(piece)
            }
        }
        return candidates.filter { piece ->
            slices.withIndex().none { (i, slice) ->
                val range = PlaybackWindow.fileRange(piece, slice.torrentOffset, slice.size, pieceLength)
                    ?: return@none false
                val logicalLast = slice.logicalStart + range.last
                logicalLast >= dropBefore || isProtectedEdge(i, slices.lastIndex, range, slice.size, edgeBytes)
            }
        }.toIntArray()
    }

    fun outsideWindow(slices: List<Slice>, pieceLength: Int, wanted: IntArray): IntArray {
        if (pieceLength <= 0 || wanted.isEmpty()) return intArrayOf()
        val keep = wanted.toHashSet()
        val drop = linkedSetOf<Int>()
        for (slice in slices) {
            if (slice.size <= 0L) continue
            val first = (slice.torrentOffset / pieceLength).toInt()
            val last = ((slice.torrentOffset + slice.size - 1) / pieceLength).toInt()
            for (piece in first..last) if (piece !in keep) drop.add(piece)
        }
        return drop.toIntArray()
    }

    fun isEdgePiece(
        piece: Int,
        slices: List<Slice>,
        pieceLength: Int,
        edgeBytes: Long,
    ): Boolean {
        if (edgeBytes <= 0L || pieceLength <= 0) return false
        for ((i, slice) in slices.withIndex()) {
            if (i != 0 && i != slices.lastIndex) continue
            val range = PlaybackWindow.fileRange(piece, slice.torrentOffset, slice.size, pieceLength) ?: continue
            if (isProtectedEdge(i, slices.lastIndex, range, slice.size, edgeBytes)) return true
        }
        return false
    }

    private fun isProtectedEdge(
        index: Int,
        lastIndex: Int,
        range: LongRange,
        fileSize: Long,
        edgeBytes: Long,
    ): Boolean {
        if (edgeBytes <= 0L) return false
        val start = range.first
        val endExclusive = range.last + 1
        if (index == 0 && start < edgeBytes) return true
        if (index == lastIndex && endExclusive > fileSize - edgeBytes) return true
        return false
    }

    private fun addRange(
        out: MutableSet<Int>,
        slice: Slice,
        startInFile: Long,
        endInFileInclusive: Long,
        pieceLength: Int,
    ) {
        if (slice.size <= 0L || endInFileInclusive < startInFile) return
        val start = startInFile.coerceIn(0L, slice.size - 1)
        val end = endInFileInclusive.coerceIn(0L, slice.size - 1)
        val first = ((slice.torrentOffset + start) / pieceLength).toInt()
        val last = ((slice.torrentOffset + end) / pieceLength).toInt()
        for (piece in first..last) out.add(piece)
    }
}
