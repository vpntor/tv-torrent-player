package org.tvtorrentplayer.tv.trailer

import java.util.concurrent.ConcurrentHashMap

class TrailerCache {
    private val values = ConcurrentHashMap<String, String>()

    fun key(target: TrailerTarget, language: String): String {
        val code = TrailerPick.requestedLanguage(language)
        val identity = when (target) {
            is TrailerTarget.Imdb -> target.id
            is TrailerTarget.TitleYear -> TrailerQuery.fold(target.title) + "|" + target.year
        }
        return "$identity|$code"
    }

    fun read(key: String): String? = values[key]

    fun save(key: String, youtubeKey: String?) {
        values[key] = youtubeKey?.trim().orEmpty()
    }
}
