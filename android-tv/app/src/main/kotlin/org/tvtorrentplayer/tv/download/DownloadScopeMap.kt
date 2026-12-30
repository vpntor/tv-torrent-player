package org.tvtorrentplayer.tv.download

enum class DownloadScopeKind {
    ALL,
    SEASON,
    EPISODE,
}

object DownloadScopeMap {
    data class FileInRelease(
        val fileIndex: Int,
        val season: Int?,
    )

    fun indexes(
        kind: DownloadScopeKind,
        season: Int?,
        episodeFileIndex: Int?,
        episodes: List<FileInRelease>,
        releaseFileIndexes: List<Int>,
    ): List<Int> {
        val picked = when (kind) {
            DownloadScopeKind.ALL -> releaseFileIndexes.ifEmpty { episodes.map { it.fileIndex } }
            DownloadScopeKind.SEASON -> episodes.filter { it.season == season }.map { it.fileIndex }
            DownloadScopeKind.EPISODE -> listOfNotNull(episodeFileIndex)
        }
        return picked.distinct().sorted()
    }

    fun scopeName(kind: DownloadScopeKind): String = when (kind) {
        DownloadScopeKind.ALL -> "all"
        DownloadScopeKind.SEASON -> "season"
        DownloadScopeKind.EPISODE -> "episode"
    }
}
