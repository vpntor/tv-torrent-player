package org.tvtorrentplayer.tv.ui.search

object SearchRowActivation {

    fun suggestionQuery(text: String, rowId: Long, suggestRowId: Long): String? {
        if (rowId != suggestRowId) return null
        return text.trim().takeIf { it.isNotEmpty() }
    }

    fun syncFieldFromResults(applyingQuery: Boolean): Boolean = !applyingQuery

    fun shouldWriteResultsIntoField(
        resultsQuery: String,
        alreadyWrittenQuery: String?,
        applyingQuery: Boolean,
    ): Boolean {
        if (!syncFieldFromResults(applyingQuery)) return false
        if (resultsQuery.isBlank()) return false
        return resultsQuery != alreadyWrittenQuery
    }
}
