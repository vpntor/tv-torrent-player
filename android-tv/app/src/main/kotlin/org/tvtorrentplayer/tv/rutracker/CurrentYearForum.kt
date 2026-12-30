package org.tvtorrentplayer.tv.rutracker

import org.jsoup.Jsoup

object CurrentYearForum {

    data class Match(
        val forumId: String,

        val singleYear: Boolean,
    )

    fun titleFor(year: Int): String = "Фильмы $year"

    fun forumId(indexHtml: String, year: Int): String? = match(indexHtml, year)?.forumId

    fun match(indexHtml: String, year: Int): Match? {
        if (indexHtml.isBlank() || year !in 1900..2100) return null
        val doc = Jsoup.parse(indexHtml)
        var exactId: String? = null
        var bestRange: Pair<String, Int>? = null
        for (anchor in doc.select("a[href*=viewforum.php]")) {
            val title = anchor.text().trim()
            val id = forumIdFromHref(anchor.attr("href")) ?: continue
            if (title == titleFor(year)) {
                exactId = id
                break
            }
            val range = RANGE.matchEntire(title) ?: continue
            val start = range.groupValues[1].toInt()
            val end = range.groupValues[2].toInt()
            if (end < start || year !in start..end) continue
            val span = end - start
            if (bestRange == null || span < bestRange.second) {
                bestRange = id to span
            }
        }
        if (exactId != null) return Match(exactId, singleYear = true)
        val rangeId = bestRange?.first ?: return null
        return Match(rangeId, singleYear = false)
    }

    fun listingPath(forumId: String): String {
        require(forumId.all { it.isDigit() })
        return "tracker.php?f=$forumId&o=10&s=2"
    }

    fun listingPath(match: Match, year: Int): String {
        if (match.singleYear || year !in 1900..2100) return listingPath(match.forumId)
        return "tracker.php?f=${match.forumId}&nm=$year&o=10&s=2"
    }

    private fun forumIdFromHref(href: String): String? {
        val id = href.substringAfter("f=", "").substringBefore("&").trim()
        return id.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() } }
    }

    private val RANGE = Regex("""Фильмы (\d{4})-(\d{4})""")
}
