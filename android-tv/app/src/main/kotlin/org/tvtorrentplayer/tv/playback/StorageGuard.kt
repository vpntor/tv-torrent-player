package org.tvtorrentplayer.tv.playback

import android.content.Context
import org.tvtorrentplayer.tv.download.DeviceVolumes
import org.tvtorrentplayer.tv.download.SaveTarget
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.search.ReleaseMember
import java.io.File

object StorageGuard {

    fun playbackDirectory(root: File): File = File(root, "torrent-play")

    internal fun playbackRoot(context: Context): File {
        val app = context.applicationContext as TvApplication
        val choice = app.storageChoice
        val localWindow = choice != "home_node" ||
            streamBudgetBytes(app.localLibrary.unreserved(context.filesDir)) >=
                PlaybackTuning.STREAM_KEEP_BEHIND_BYTES + (256L shl 20)
        val destination = DeviceVolumes.destination(context, choice, playback = true, tvWindowFits = localWindow)
        if (destination.target == SaveTarget.USB) {
            return destination.root?.takeIf(DeviceVolumes::writable) ?: throw UsbPlaybackFailure.Unavailable()
        }
        return context.filesDir
    }

    fun reserveBytes(availableBytes: Long): Long =
        minOf(PlaybackTuning.RESERVE_GIB_BYTES, (availableBytes / 2).coerceAtLeast(0L))

    fun downloadReserve(availableBytes: Long, removable: Boolean): Long =
        if (removable) (availableBytes / 100).coerceIn(64L shl 20, 512L shl 20)
        else maxOf(reserveBytes(availableBytes), 384L shl 20)

    fun fitsUsb(bytes: Long, available: Long) =
        bytes > 0 && bytes <= available - downloadReserve(available, removable = true)

    fun streamBudgetBytes(availableBytes: Long): Long =
        (availableBytes - reserveBytes(availableBytes)).coerceAtLeast(0L)

    fun keepsWholeFile(fileSize: Long, availableBytes: Long): Boolean {
        if (fileSize <= 0L) return false
        return fileSize <= streamBudgetBytes(availableBytes)
    }

    fun aheadBytes(fileSize: Long, availableBytes: Long): Long {
        if (fileSize <= 0L) return 0L
        if (keepsWholeFile(fileSize, availableBytes)) return fileSize
        val room = (streamBudgetBytes(availableBytes) - PlaybackTuning.STREAM_KEEP_BEHIND_BYTES)
            .coerceAtLeast(0L)
        return room.coerceAtMost(fileSize)
    }

    fun estimateSizeBytes(member: ReleaseMember): Long? {
        member.sizeBytes?.let { if (it > 0) return it }
        member.record?.fileSizeGb?.let { gb ->
            if (gb > 0) return (gb * 1_024 * 1_024 * 1_024).toLong()
        }
        return null
    }

    fun isTooLargeForTv(sizeBytes: Long, availableBytes: Long): Boolean {
        if (sizeBytes <= 0L) return false
        if (keepsWholeFile(sizeBytes, availableBytes)) return false
        return aheadBytes(sizeBytes, availableBytes) < PlaybackTuning.STREAM_AHEAD_MIN_BYTES
    }
}

internal sealed class UsbPlaybackFailure : java.io.IOException() {
    class Unavailable : UsbPlaybackFailure()
    class InsufficientSpace : UsbPlaybackFailure()
    class UnsupportedLayout : UsbPlaybackFailure()
}
