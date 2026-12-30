package org.tvtorrentplayer.tv.rutracker

import org.jsoup.Jsoup

/**
 * Pure HTML parsing for RuTracker search and topic pages.
 * Logic adapted from Flow `core/network/rutracker` (MIT); uses org.jsoup on Android.
 */
object RuTrackerHtmlParser {

    fun parseSearchPage(html: String, whitelistOnly: Boolean = true): RuTrackerSearchPage {
        val doc = Jsoup.parse(html)
        val navigation =
            doc.select("#main_content_wrap > div.bottom_info > div.nav > p:nth-child(1)")
        val currentPage = navigation.select("b:nth-child(1)").textInt(1)
        val totalPages = navigation.select("b:nth-child(2)").textInt(1)
        val rows =
            doc.select(".hl-tr").mapNotNull { row ->
                val forumLink = row.select("a.f").first()
                    ?: row.select(".f a").first()
                    ?: return@mapNotNull null
                val forumId = forumLink.queryParam("f")
                if (whitelistOnly && !VideoForumWhitelist.contains(forumId)) {
                    return@mapNotNull null
                }
                val titleNode = row.select(".t-title > a").first() ?: return@mapNotNull null
                val titleWithTags = titleNode.text()
                val sizeBytes = row.select(".tor-size").attr("data-ts_text").toLongOrNull()
                RuTrackerSearchRow(
                    topicId = titleNode.attr("data-topic_id"),
                    title = stripTitleTags(titleWithTags),
                    tags = extractTags(titleWithTags),
                    forumId = forumId,
                    forumName = forumLink.text(),
                    sizeText = sizeBytes?.let(::formatTorrentSize),
                    sizeBytes = sizeBytes,
                    seeds = row.select(".seedmed").textIntOrNull(),
                    leeches = row.select(".leechmed").textIntOrNull(),
                    authorId = row.select(".u-name > a").queryParamOrNull("pid"),
                    authorName = row.select(".u-name > a").text(),
                    status = parseTorrentStatus(row),
                )
            }
        return RuTrackerSearchPage(currentPage, totalPages, rows)
    }

    fun parseTopicPage(html: String): RuTrackerTopic? {
        val doc = Jsoup.parse(html)
        val titleNode = doc.select("#topic-title").first() ?: return null
        val topicId = titleNode.queryParam("t")
        val titleWithTags = titleNode.text()
        val category =
            doc.select(".nav.w100.pad_2 a").lastOrNull()?.let { link ->
                link.queryParam("f") to link.text()
            }
        val header = doc.select("table.forumline.dl_list > tbody > tr")
        val magnet =
            doc.select(".magnet-link").first()?.linkHref()?.takeIf { it.startsWith("magnet:") }
        val sizeText =
            if (html.contains("logged-in-username")) {
                doc.select("#tor-size-humn").text().takeIf { it.isNotBlank() }
            } else {
                doc.select(".attach_link > ul > li:nth-child(2)").text().takeIf { it.isNotBlank() }
            }
        return RuTrackerTopic(
            topicId = topicId,
            title = stripTitleTags(titleWithTags),
            tags = extractTags(titleWithTags),
            forumId = category?.first,
            forumName = category?.second,
            seeds = header.select(".seed > b").textIntOrNull(),
            leeches = header.select(".leech > b").textIntOrNull(),
            sizeText = sizeText,
            magnetLink = magnet,
        )
    }

    fun extractMagnet(html: String): RuTrackerMagnet? {
        val topic = parseTopicPage(html) ?: return null
        val magnet = topic.magnetLink ?: return null
        return RuTrackerMagnet(topicId = topic.topicId, magnetUri = magnet)
    }

    private fun parseTorrentStatus(row: org.jsoup.nodes.Element): RuTrackerTorrentStatus? {
        return when {
            row.select(".tor-dup").isNotEmpty() -> RuTrackerTorrentStatus.Duplicate
            row.select(".tor-not-approved").isNotEmpty() -> RuTrackerTorrentStatus.NotApproved
            row.select(".tor-checking").isNotEmpty() -> RuTrackerTorrentStatus.Checking
            row.select(".tor-approved").isNotEmpty() -> RuTrackerTorrentStatus.Approved
            row.select(".tor-need-edit").isNotEmpty() -> RuTrackerTorrentStatus.NeedEdit
            row.select(".tor-closed").isNotEmpty() -> RuTrackerTorrentStatus.Closed
            row.select(".tor-no-desc").isNotEmpty() -> RuTrackerTorrentStatus.NoDescription
            row.select(".tor-consumed").isNotEmpty() -> RuTrackerTorrentStatus.Consumed
            else -> null
        }
    }
}
