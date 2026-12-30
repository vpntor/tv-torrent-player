package org.tvtorrentplayer.tv.data

import org.tvtorrentplayer.tv.search.SearchTile

sealed class FilmSearchResult {
    data class Success(val tile: SearchTile) : FilmSearchResult()
    data object NodeDown : FilmSearchResult()
    data object NothingFound : FilmSearchResult()
    data class UpstreamError(val code: String, val retryable: Boolean) : FilmSearchResult()
}
