package org.tvtorrentplayer.tv.poster

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

object TopicPoster {

    fun imageUrl(html: String): String? = firstPost(html)?.let { candidates(it).firstOrNull() }

    internal fun firstPost(html: String): Element? {
        if (html.isBlank()) return null
        val doc = Jsoup.parse(html)
        val post = doc.selectFirst("tbody[id^=post_] .post_body")
            ?: doc.selectFirst(".post_body")
            ?: return null
        post.select(".sp-wrap").remove()
        return post
    }

    internal fun candidates(post: Element): List<String> {
        val nodes = post.select("var.postImg, img.postImg")
        return nodes.asSequence()
            .sortedByDescending { it.hasClass("img-right") && it.hasClass("postImgAligned") }
            .mapNotNull { node ->
                val width = node.attr("width").toIntOrNull()
                val height = node.attr("height").toIntOrNull()
                if ((width != null && width < 96) || (height != null && height < 96)) return@mapNotNull null
                absoluteHttp(node.attr("title")) ?: absoluteHttp(node.attr("data-src")) ?: absoluteHttp(node.attr("src"))
            }
            .distinct()
            .take(4)
            .toList()
    }

    private fun absoluteHttp(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val absolute = when {
            trimmed.startsWith("https://") || trimmed.startsWith("http://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> return null
        }
        val lower = absolute.lowercase()
        if (
            lower.contains("smilies") ||
            lower.contains("/smiles/") ||
            lower.contains("/forum/images/")
        ) {
            return null
        }
        return absolute
    }
}
