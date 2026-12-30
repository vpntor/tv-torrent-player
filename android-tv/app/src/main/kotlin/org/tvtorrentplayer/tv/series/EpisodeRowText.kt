package org.tvtorrentplayer.tv.series

object EpisodeRowText {
    fun title(season: Int?, episode: Int?, episodeEnd: Int?, path: String): String {
        if (season == null || episode == null) return fileName(path)
        val start = episodeLabel(episode)
        val range = if (episodeEnd != null && episodeEnd != episode) {
            "$start-${episodeLabel(episodeEnd)}"
        } else {
            start
        }
        return "S${season.toString().padStart(2, '0')}$range"
    }

    fun fileName(path: String): String {
        val cut = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
        return if (cut >= 0) path.substring(cut + 1) else path
    }

    private fun episodeLabel(episode: Int): String = "E${episode.toString().padStart(2, '0')}"
}
