package org.tvtorrentplayer.tv.ui.details

object EpisodeListFocus {

    const val ABOVE = -1

    enum class Column {
        Play,
        PlayAgain,
        Download,
        Delete,
        SeasonDownload,
    }

    enum class Key {
        Up,
        Down,
        Left,
        Right,
    }

    data class Place(
        val episodeIndex: Int,
        val column: Column,
    )

    fun above(): Place = Place(ABOVE, Column.Play)

    fun after(
        place: Place,
        episodeCount: Int,
        playAgain: Boolean,
        key: Key,
        seasonDownloadAbove: Boolean = false,
    ): Place? {
        val count = episodeCount.coerceAtLeast(0)
        if (place.episodeIndex < 0) {
            return when (key) {
                Key.Down -> if (count > 0) Place(0, Column.Play) else place
                Key.Up, Key.Left, Key.Right -> place
            }
        }
        val index = place.episodeIndex
        return when (key) {
            Key.Down -> when (place.column) {
                Column.SeasonDownload -> Place(index, Column.Play)
                Column.Play, Column.PlayAgain, Column.Download, Column.Delete ->
                    if (index >= count - 1) null else Place(index + 1, Column.Play)
            }
            Key.Up -> when {
                place.column == Column.SeasonDownload ->
                    if (index <= 0) above() else Place(index - 1, Column.Play)
                (place.column == Column.Download || place.column == Column.Delete) && seasonDownloadAbove ->
                    Place(index, Column.SeasonDownload)
                index <= 0 -> above()
                else -> Place(index - 1, Column.Play)
            }
            Key.Left -> when (place.column) {
                Column.Play -> null
                Column.PlayAgain, Column.Download, Column.Delete, Column.SeasonDownload ->
                    Place(index, Column.Play)
            }
            Key.Right -> when (place.column) {
                Column.Play -> Place(index, if (playAgain) Column.PlayAgain else Column.Download)
                Column.PlayAgain -> Place(index, Column.Download)
                Column.Download -> Place(index, Column.Delete)
                Column.Delete, Column.SeasonDownload -> place
            }
        }
    }
}
