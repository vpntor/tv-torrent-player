package org.tvtorrentplayer.tv.search

data class NewFilmsPage(
    val cached: NewFilmsResult.Ready?,
    val needsNetwork: Boolean,
)

sealed class NewFilmsResult {
    data class Ready(
        val year: Int,
        val tiles: List<SearchTile>,
        val hiddenLargeReleases: Int,
        val fetchedAtMs: Long,
    ) : NewFilmsResult()

    data class Failed(val code: String) : NewFilmsResult()
    data class SectionMissing(val year: Int) : NewFilmsResult()
}
