package org.tvtorrentplayer.tv.ui.home

object HomeShelfOrder {

    private const val CARDS_PER_ROW = 3

    sealed class Row {
        data object StartHere : Row()
        data class ContinueWatching(val fromIndex: Int, val count: Int) : Row()
        data object Popular : Row()
        data object RecentSearches : Row()
    }

    fun rows(
        continueWatchingCount: Int,
        hasPopular: Boolean,
        hasRecent: Boolean,
        hasStartHere: Boolean,
    ): List<Row> {
        val count = continueWatchingCount.coerceAtLeast(0)
        return buildList {
            if (hasStartHere) add(Row.StartHere)
            if (count > 0) {
                add(
                    Row.ContinueWatching(
                        fromIndex = 0,
                        count = minOf(CARDS_PER_ROW, count),
                    ),
                )
            }
            if (hasPopular) add(Row.Popular)
            var fromIndex = CARDS_PER_ROW
            while (fromIndex < count) {
                val rowCount = minOf(CARDS_PER_ROW, count - fromIndex)
                add(Row.ContinueWatching(fromIndex = fromIndex, count = rowCount))
                fromIndex += rowCount
            }
            if (hasRecent) add(Row.RecentSearches)
        }
    }
}
