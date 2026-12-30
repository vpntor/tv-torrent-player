package org.tvtorrentplayer.tv.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.tvtorrentplayer.tv.TvApplication

class SearchViewModelFactory(
    private val app: TvApplication,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(SearchViewModel::class.java)) {
            return SearchViewModel(app.searchRepository, app.recentSearchesRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel $modelClass")
    }
}
