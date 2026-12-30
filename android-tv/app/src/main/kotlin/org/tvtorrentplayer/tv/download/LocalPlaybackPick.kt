package org.tvtorrentplayer.tv.download

object LocalPlaybackPick {
    fun isComplete(bytesOnDisk: Long, expectedBytes: Long): Boolean =
        expectedBytes > 0L && bytesOnDisk >= expectedBytes

    fun choose(localPath: String?, complete: Boolean, streamUrl: String): String {
        if (complete && !localPath.isNullOrBlank()) return localPath
        return streamUrl
    }
}
