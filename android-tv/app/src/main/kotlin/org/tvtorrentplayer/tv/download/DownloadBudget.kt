package org.tvtorrentplayer.tv.download

object DownloadBudget {

    fun merge(existing: List<LibraryFile>, requested: List<LibraryFile>): List<LibraryFile> {
        val result = existing.associateByTo(linkedMapOf()) { it.index }
        for (file in requested) {
            val old = result[file.index]
            if (old == null || (old.storeBytes != 0L && (file.storeBytes == 0L || file.storeBytes > old.storeBytes))) {
                result[file.index] = file
            }
        }
        return result.values.toList()
    }

    fun outstanding(size: Long, budget: Long, allocated: Long): Long =
        ((if (budget in 1 until size) budget else size) - allocated.coerceAtLeast(0L)).coerceAtLeast(0L)

    fun verifiedFile(expected: Long, length: Long, verified: Long): Boolean =
        LocalPlaybackPick.isComplete(length, expected) && verified >= expected
}
