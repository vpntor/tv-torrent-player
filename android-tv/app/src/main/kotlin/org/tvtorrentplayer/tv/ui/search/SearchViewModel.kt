package org.tvtorrentplayer.tv.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.tvtorrentplayer.tv.auth.TvAuthPrompt
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.data.RecentSearchesRepository
import org.tvtorrentplayer.tv.data.SearchRepository
import org.tvtorrentplayer.tv.search.SearchUiState

class SearchViewModel(
    private val searchRepository: SearchRepository,
    private val recentSearchesRepository: RecentSearchesRepository,
) : ViewModel() {

    val uiState: StateFlow<SearchUiState> = searchRepository.uiState.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SearchUiState.Idle,
    )

    val recentQueries = recentSearchesRepository.recentQueries.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val authPrompts = searchRepository.authPrompts

    fun submitQuery(query: String) {
        viewModelScope.launch {
            searchRepository.runSearch(query)
        }
    }

    fun onQueryChange(prefix: String) {
        searchRepository.updateQuerySuggestions(prefix, recentQueries.value)
    }

    fun toggleLanguage(code: String) {
        viewModelScope.launch {
            searchRepository.toggleAudioLanguage(code)
        }
    }

    fun refilter() {
        viewModelScope.launch {
            searchRepository.refilterFromSettings()
        }
    }
}
