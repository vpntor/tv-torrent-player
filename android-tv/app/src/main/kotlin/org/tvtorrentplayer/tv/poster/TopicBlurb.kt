package org.tvtorrentplayer.tv.poster

import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

object TopicBlurb {
    private val runtimeLabels = setOf(
        "продолжительность",
        "длительность",
        "хронометраж",
        "runtime",
        "duration",
        "running time",
    )

    private val labels = setOf(
        "описание",
        "сюжет",
        "краткое описание",
        "description",
        "plot",
        "synopsis",
    )

    fun description(html: String): String? = TopicPoster.firstPost(html)?.let { description(it) }

    fun runtime(html: String): String? = TopicPoster.firstPost(html)?.let { runtime(it) }

    internal fun description(post: Element): String? = clip(field(post, labels).orEmpty()).takeIf { it.isNotEmpty() }

    internal fun runtime(post: Element): String? {
        val text = field(post, runtimeLabels)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        if (text.isEmpty() || text == "—" || text == "-") return null
        return text.take(40)
    }

    private fun field(post: Element, names: Set<String>): String? {
        for (label in post.select("span.post-b, b, strong")) {
            val name = label.text().trim().trim(':').trim().lowercase()
            if (name !in names) continue
            val text = textAfter(label)
            if (text.isNotEmpty()) return text
        }
        return null
    }

    private fun textAfter(label: Element): String {
        val chunks = ArrayList<String>()
        var node = label.nextSibling()
        while (node != null) {
            if (node is Element && isFieldLabel(node)) break
            if (node is Element && node.tagName() == "br" && chunks.isNotEmpty()) break
            val piece = when (node) {
                is TextNode -> node.text()
                is Element -> if (node.tagName() == "br") "" else node.text()
                else -> ""
            }.trim().trimStart(':').trim()
            if (piece.isNotEmpty()) chunks.add(piece)
            node = node.nextSibling()
        }
        return chunks.joinToString(" ")
    }

    private fun isFieldLabel(node: Element): Boolean =
        node.hasClass("post-b") || node.tagName() == "b" || node.tagName() == "strong"

    private fun clip(raw: String): String {
        val clean = raw.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= MAX_CHARS) return clean
        val cut = clean.take(MAX_CHARS)
        val space = cut.lastIndexOf(' ')
        val body = if (space > 80) cut.take(space) else cut
        return body.trimEnd('.', ',', ';', ':', ' ') + "…"
    }

    private const val MAX_CHARS = 220
}
