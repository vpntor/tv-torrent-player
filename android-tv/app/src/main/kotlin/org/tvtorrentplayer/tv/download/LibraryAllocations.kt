package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.playback.TorrentFileSelector
import java.io.File

internal data class LibraryKey(val hash: String, val savePath: String)

internal val LibraryEntry.key get() = LibraryKey(infoHash.lowercase(), savePath)
internal val LibraryEntry.root: File? get() = File(savePath).parentFile?.parentFile?.parentFile

internal fun List<LibraryEntry>.forHash(hash: String) = filter { it.infoHash.equals(hash, true) }

internal fun List<LibraryEntry>.savedIndexes(hash: String): Set<Int> =
    forHash(hash).flatMapTo(mutableSetOf()) { entry -> entry.files.map { it.index } }

internal fun List<LibraryEntry>.forPlayback(hash: String, index: Int): LibraryEntry? {
    val items = forHash(hash).filterNot { it.deletionPending }
    if (index >= 0) return items.firstOrNull { entry -> entry.files.any { it.index == index } }
    return items.mapNotNull { entry -> entry.selected(index)?.let { entry to it.sizeBytes } }
        .maxByOrNull { it.second }?.first
}

internal fun LibraryEntry.selected(index: Int): LibraryFile? =
    if (index >= 0) files.find { it.index == index }
    else files.filter {
        TorrentFileSelector.isVideoPath(it.relativePath) && !TorrentFileSelector.isSamplePath(it.relativePath)
    }.maxByOrNull { it.sizeBytes }
