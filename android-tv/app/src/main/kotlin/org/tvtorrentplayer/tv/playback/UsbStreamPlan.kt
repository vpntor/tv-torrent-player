package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.download.TorrentParts
import java.io.File

internal data class UsbStreamPlan(val partBytes: Long, val windowAhead: Long = 0L) {
    companion object {
        fun create(
            selectedBytes: Long,
            availableBytes: Long,
            layout: Long?,
            v2: Boolean,
            pieceBytes: Int,
            totalBytes: Long,
        ): UsbStreamPlan {
            if (layout == null) throw UsbPlaybackFailure.UnsupportedLayout()
            if (StorageGuard.fitsUsb(selectedBytes, availableBytes)) return UsbStreamPlan(layout)

            if (v2 || pieceBytes <= 0 || selectedBytes <= 0L) throw UsbPlaybackFailure.InsufficientSpace()
            val part = TorrentParts.fatLayout(selectedBytes, totalBytes, false)
                ?.takeIf { it > 0L } ?: throw UsbPlaybackFailure.InsufficientSpace()
            val usable = availableBytes - StorageGuard.downloadReserve(availableBytes, removable = true)

            val overhead = 6 * part + 4L * pieceBytes + 2 * PlaybackTuning.STREAM_EDGE_BYTES
            val ahead = usable - overhead - PlaybackTuning.STREAM_KEEP_BEHIND_BYTES
            if (ahead < PlaybackTuning.STREAM_AHEAD_MIN_BYTES) throw UsbPlaybackFailure.InsufficientSpace()
            return UsbStreamPlan(part, ahead)
        }
    }
}

internal object UsbPartEviction {
    fun evict(
        root: File,
        slices: List<PlaybackChain.Slice>,
        partBytes: Long,
        pieceBytes: Int,
        wanted: IntArray,
        holes: MutableSet<Int>,
        beforeDelete: () -> Boolean,
    ): Int {
        require(partBytes > 0 && pieceBytes > 0)
        val protected = wanted.toHashSet()
        var removed = 0
        for (slice in slices) {

            val dir = File(root, "parts/${slice.index}")
            for (name in dir.list().orEmpty()) {
                val part = name.removeSuffix(".bin").toIntOrNull() ?: continue
                if (part < 0 || name != "$part.bin") continue
                val offset = part * partBytes
                if (offset !in 0 until slice.size) continue
                val first = (slice.torrentOffset + offset) / pieceBytes
                val last = (slice.torrentOffset + minOf(slice.size, offset + partBytes) - 1) / pieceBytes
                val pieces = first.toInt()..last.toInt()
                if (pieces.any { it in protected }) continue
                val file = File(dir, name)
                if (removed == 0 && !beforeDelete()) return 0
                val added = pieces.filter { holes.add(it) }
                if (file.delete()) {
                    removed++
                } else {
                    holes.removeAll(added.toSet())
                }
            }
        }
        return removed
    }
}
