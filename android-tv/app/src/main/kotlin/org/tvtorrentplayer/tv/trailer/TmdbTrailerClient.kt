package org.tvtorrentplayer.tv.trailer

import java.net.URLEncoder

class TmdbTrailerClient(
    private val fetch: (String) -> String,
) {

    fun youtubeKey(apiKey: String, target: TrailerTarget, uiLanguage: String): String? {
        val key = apiKey.trim()
        if (key.isEmpty()) return null
        val hit = when (target) {
            is TrailerTarget.Imdb -> TmdbTrailerParse.find(get(findUrl(target.id, key)))
            is TrailerTarget.TitleYear -> search(target, key)
        } ?: return null
        val clips = TmdbTrailerParse.videos(get(videosUrl(hit, key)))
        return TrailerPick.youtubeKey(clips, uiLanguage)
    }

    private fun search(target: TrailerTarget.TitleYear, apiKey: String): TmdbHit? {
        val movie = TmdbTrailerParse.search(
            get(searchUrl("movie", target, apiKey)),
            target.title,
            target.year,
            "movie",
        )
        val show = TmdbTrailerParse.search(
            get(searchUrl("tv", target, apiKey)),
            target.title,
            target.year,
            "tv",
        )
        return when {
            movie != null && show != null -> null
            else -> movie ?: show
        }
    }

    private fun get(url: String): String = runCatching { fetch(url) }.getOrDefault("")

    private fun findUrl(imdbId: String, apiKey: String): String =
        "$BASE/find/${encode(imdbId)}?external_source=imdb_id&api_key=${encode(apiKey)}"

    private fun videosUrl(hit: TmdbHit, apiKey: String): String =
        "$BASE/${hit.kind}/${hit.id}/videos?api_key=${encode(apiKey)}"

    private fun searchUrl(kind: String, target: TrailerTarget.TitleYear, apiKey: String): String {
        val yearParam = if (kind == "tv") "first_air_date_year" else "year"
        return "$BASE/search/$kind?query=${encode(target.title)}&$yearParam=${target.year}&language=ru-RU&api_key=${encode(apiKey)}"
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    companion object {
        private const val BASE = "https://api.themoviedb.org/3"
    }
}
