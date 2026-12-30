package org.tvtorrentplayer.tv.ui.search

import java.util.Locale

object SearchSuggestionRank {
    const val LIMIT = 8

    fun rank(query: String, recent: List<String>, limit: Int = LIMIT): List<String> {
        val stored = distinctInOrder(recent)
        if (limit <= 0) return emptyList()
        if (query.isBlank()) return stored.take(limit)

        val typed = query.trimStart()
        val typedKey = typed.lowercase(Locale.ROOT)
        val exactKey = typed.trim().lowercase(Locale.ROOT)
        val out = ArrayList<String>(minOf(limit, stored.size))
        val seen = HashSet<String>()

        fun offer(candidate: String) {
            if (out.size >= limit) return
            val text = candidate.trim()
            if (text.isEmpty()) return
            val key = text.lowercase(Locale.ROOT)
            if (key == exactKey) return
            if (!seen.add(key)) return
            out.add(text)
        }

        for (item in stored) {
            if (item.lowercase(Locale.ROOT).startsWith(typedKey)) offer(item)
        }

        val token = currentToken(typed)
        if (token.isNotEmpty()) {
            val tokenKey = token.lowercase(Locale.ROOT)
            val stem = typed.substring(0, typed.length - token.length)
            for (item in stored) {
                if (out.size >= limit) break
                if (words(item).any { it.lowercase(Locale.ROOT).startsWith(tokenKey) }) offer(item)
            }
            for (item in stored) {
                if (out.size >= limit) break
                val word = words(item).firstOrNull { word ->
                    val key = word.lowercase(Locale.ROOT)
                    key.startsWith(tokenKey) && key != tokenKey
                } ?: continue
                offer(stem + word)
            }
        }
        return out
    }

    private fun currentToken(typed: String): String {
        var index = typed.length
        while (index > 0 && !typed[index - 1].isWhitespace()) index--
        return typed.substring(index)
    }

    private fun words(query: String): List<String> = query.split(WHITESPACE)

    private fun distinctInOrder(recent: List<String>): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>(recent.size)
        for (raw in recent) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            if (seen.add(text.lowercase(Locale.ROOT))) out.add(text)
        }
        return out
    }

    private val WHITESPACE = Regex("\\s+")
}
