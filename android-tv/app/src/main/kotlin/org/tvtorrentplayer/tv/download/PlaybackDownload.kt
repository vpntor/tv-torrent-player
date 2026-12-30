package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.playback.PlaybackTuning
import org.tvtorrentplayer.tv.playback.PlaybackWindow
import java.io.File

object PlaybackDownload {

    data class Allowance(
        val accepted: Boolean,

        val storeBytes: Long,

        val partial: Boolean,
    )

    data class PlannedFile(
        val index: Int,

        val storeBytes: Long,
        val resumeByte: Long,
    )

    data class BufferSlide(
        val dropBytes: Long,
        val keepFromByte: Long,
        val keepUntilByte: Long,
        val admitUntilByte: Long,
        val tailBytesWaiting: Long,
    )

    fun allowance(
        freeBytes: Long,
        reserveBytes: Long,
        fileSize: Long,
        minAheadBytes: Long = PlaybackTuning.STREAM_AHEAD_MIN_BYTES,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
    ): Allowance {
        if (fileSize <= 0L || freeBytes <= 0L) {
            return Allowance(accepted = false, storeBytes = 0L, partial = false)
        }
        val room = (freeBytes - reserveBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        if (room >= fileSize) {
            return Allowance(accepted = true, storeBytes = fileSize, partial = false)
        }
        val ahead = (room - keepBehindBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        if (ahead < minAheadBytes) {
            return Allowance(accepted = false, storeBytes = 0L, partial = false)
        }
        return Allowance(accepted = true, storeBytes = room, partial = true)
    }

    fun aheadBytes(
        storeBytes: Long,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
    ): Long = (storeBytes - keepBehindBytes.coerceAtLeast(0L)).coerceAtLeast(0L)

    fun planFiles(
        filesInOrder: List<Pair<Int, Long>>,
        budgetBytes: Long,
        resumeByte: Long,
    ): List<PlannedFile> {
        if (budgetBytes <= 0L || filesInOrder.isEmpty()) return emptyList()
        var left = budgetBytes
        val out = ArrayList<PlannedFile>(filesInOrder.size)
        val single = filesInOrder.size == 1
        for ((position, file) in filesInOrder.withIndex()) {
            if (left <= 0L) break
            val size = file.second.coerceAtLeast(0L)
            if (size <= left) {
                out += PlannedFile(file.first, storeBytes = 0L, resumeByte = 0L)
                left -= size
                continue
            }
            val start = if (single && position == 0 && resumeByte > 0L && resumeByte < size) {
                resumeByte
            } else {
                0L
            }
            out += PlannedFile(file.first, storeBytes = left, resumeByte = start)
            left = 0L
        }
        return out
    }

    fun prefixPieces(
        fileOffset: Long,
        fileSize: Long,
        pieceLength: Int,
        resumeByte: Long,
        storeBytes: Long,
        keepBehindBytes: Long = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES,
        edgeBytes: Long = PlaybackTuning.STREAM_EDGE_BYTES,
    ): IntArray {
        if (fileSize <= 0L || pieceLength <= 0 || storeBytes <= 0L) return IntArray(0)
        if (storeBytes >= fileSize && resumeByte <= 0L) {
            val first = (fileOffset / pieceLength).toInt()
            val last = ((fileOffset + fileSize - 1) / pieceLength).toInt()
            if (last < first) return IntArray(0)
            return (first..last).toList().toIntArray()
        }
        val play = resumeByte.coerceIn(0L, fileSize - 1)
        return PlaybackWindow.wantedPieces(
            playByteInFile = play,
            fileOffsetInTorrent = fileOffset,
            fileSize = fileSize,
            pieceLength = pieceLength,
            aheadBytes = PlaybackWindow.fitAhead(aheadBytes(storeBytes, keepBehindBytes), pieceLength, edgeBytes),
            keepBehindBytes = keepBehindBytes,
            edgeBytes = edgeBytes,
        )
    }

    fun slide(
        fileSize: Long,
        budgetBytes: Long,
        downloadedFromByte: Long,
        downloadedUntilByte: Long,
        playByte: Long,
        keepBehindBytes: Long,
    ): BufferSlide {
        val size = fileSize.coerceAtLeast(0L)
        val from = downloadedFromByte.coerceIn(0L, size)
        val until = downloadedUntilByte.coerceIn(from, size)
        val play = playByte.coerceAtLeast(0L)
        val dropUntil = (play - keepBehindBytes.coerceAtLeast(0L)).coerceIn(from, until)
        val kept = (until - dropUntil).coerceAtLeast(0L)
        val room = (budgetBytes.coerceAtLeast(0L) - kept).coerceAtLeast(0L)
        val admitUntil = (until + room).coerceAtMost(size)
        return BufferSlide(
            dropBytes = (dropUntil - from).coerceAtLeast(0L),
            keepFromByte = dropUntil,
            keepUntilByte = until,
            admitUntilByte = admitUntil,
            tailBytesWaiting = (size - admitUntil).coerceAtLeast(0L),
        )
    }

    fun deleteDataOnExit(userDownload: Boolean): Boolean = !userDownload

    fun piecePlanAfterAdd(savedFiles: Int): Boolean = savedFiles > 0

    fun useSavedDownloadDirectory(fileIsListed: Boolean): Boolean = fileIsListed

    fun uncataloguedFiles(saveDir: File, keptRelativePaths: Set<String>): List<File> {
        if (!saveDir.isDirectory) return emptyList()
        val kept = keptRelativePaths.mapNotNull { normalizeRelative(it) }.toSet()
        return saveDir.walkTopDown()
            .filter { it.isFile }
            .filter { file ->
                val rel = normalizeRelative(saveDir.toPath().relativize(file.toPath()).toString())
                rel == null || rel !in kept
            }
            .toList()
    }

    private fun normalizeRelative(path: String): String? {
        val normalized = path.replace('\\', '/').trim().trimStart('/')
        if (normalized.isBlank() || normalized.split('/').any { it == ".." }) return null
        return normalized
    }
}
