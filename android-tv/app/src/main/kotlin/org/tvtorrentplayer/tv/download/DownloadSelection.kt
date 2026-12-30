package org.tvtorrentplayer.tv.download

import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.TorrentInfo

internal fun List<LibraryFile>.canExtendDuringPlayback(next: List<LibraryFile>): Boolean =
    isNotEmpty() && next.containsAll(this) && next.all { it.partBytes == first().partBytes } &&
        next.any(LibraryFile::partial) == any(LibraryFile::partial)

internal class DownloadSelection(
    val saved: List<LibraryFile>,
    val playing: Set<Int> = emptySet(),
    val subtitle: Int? = null,
) {
    val indexes = buildSet {
        addAll(playing)
        saved.forEach { add(it.index) }
        if (subtitle != null) add(subtitle)
    }
    private val background = saved.filterNot { it.index in playing }
    val hasBackground get() = background.isNotEmpty()

    fun priorities(info: TorrentInfo): Array<Priority> {
        if (!hasBackground) return Priority.array(Priority.IGNORE, info.numPieces())
        val storage = info.files()
        return priorities(info.numPieces(), info.pieceLength(), storage.numFiles(), storage::fileOffset, storage::fileSize)
    }

    internal fun priorities(
        count: Int,
        pieceLength: Int,
        fileCount: Int,
        offsetOf: (Int) -> Long,
        sizeOf: (Int) -> Long,
    ): Array<Priority> {
        val pieces = Priority.array(Priority.IGNORE, count)
        if (pieceLength <= 0) return pieces
        for (file in background) {
            if (file.index !in 0 until fileCount) continue
            val size = sizeOf(file.index)
            if (size <= 0L) continue
            val offset = offsetOf(file.index)
            if (file.storeBytes in 1 until size) {
                val wanted = PlaybackDownload.prefixPieces(offset, size, pieceLength, file.resumeByte, file.storeBytes)
                for (piece in wanted) {
                    if (piece in pieces.indices) pieces[piece] = Priority.NORMAL
                }
            } else {
                val first = (offset / pieceLength).toInt()
                val last = ((offset + size - 1) / pieceLength).toInt()
                pieces.fill(Priority.NORMAL, first, last + 1)
            }
        }
        return pieces
    }
}
