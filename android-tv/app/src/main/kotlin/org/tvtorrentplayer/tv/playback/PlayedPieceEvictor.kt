package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import java.io.File
import java.io.FileDescriptor
import java.io.RandomAccessFile

object PlayedPieceEvictor {

    init {
        System.loadLibrary("punch")
    }

    fun evict(
        dataFile: File,
        pieces: IntArray,
        alreadyEvicted: MutableSet<Int>,
        fileOffsetInTorrent: Long,
        fileSize: Long,
        pieceLength: Int,
    ) {
        if (!dataFile.isFile) return
        for (piece in pieces) {
            if (!alreadyEvicted.add(piece)) continue
            val range = PlaybackWindow.fileRange(piece, fileOffsetInTorrent, fileSize, pieceLength) ?: continue
            val length = range.last - range.first + 1
            if (length <= 0) continue
            val errno = try {
                RandomAccessFile(dataFile, "rw").use { raf ->
                    punchHole(raf.fd, range.first, length)
                }
            } catch (e: Exception) {
                alreadyEvicted.remove(piece)
                diagnostic { Log.w(TAG, "Range release failed: ${e.javaClass.simpleName}") }
                return
            }
            if (errno != 0) {
                alreadyEvicted.remove(piece)
                diagnostic { Log.w(TAG, "punch hole errno=$errno at ${range.first}") }
                return
            }
        }
    }

    private external fun punchHole(fd: FileDescriptor, offset: Long, length: Long): Int

    private const val TAG = "PlayedPieceEvictor"
}
