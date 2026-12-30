package org.tvtorrentplayer.tv.ui.details

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.download.DownloadId
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.searchparse.SearchParseAlgo

internal data class TitlePage(
    val members: List<ReleaseMember>,
    val selectedIndex: Int,
    val posterUrl: String?,
    val displayTitle: String,
    val year: Int?,
    val fromHistory: Boolean = false,
    val download: DownloadId? = null,
) {
    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        fun from(tile: SearchTile, selectedIndex: Int = 0) = TitlePage(
            members = tile.members,
            selectedIndex = selectedIndex.coerceIn(0, tile.members.lastIndex.coerceAtLeast(0)),
            posterUrl = tile.posterUrl,
            displayTitle = tile.displayTitle,
            year = tile.year,
        )

        fun from(entry: ContinueWatchingEntry): TitlePage {
            val group = entry.members_json?.let { raw ->
                runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull()
            }
            val members = group.orEmpty().mapNotNull { element ->
                runCatching { json.decodeFromJsonElement<ReleaseMember>(element) }.getOrNull()
            }.filter { it.url.isNotBlank() }.distinctBy { it.url }.toMutableList()
            var index = members.indexOfFirst { it.url == entry.release_url }
            if (index < 0) {

                val single = entry.member_json?.let { raw ->
                    runCatching { json.decodeFromString<ReleaseMember>(raw) }.getOrNull()
                }
                index = members.size
                members += single?.takeIf { it.url == entry.release_url } ?: ReleaseMember(
                    url = entry.release_url,
                    titleRaw = entry.display_title.ifBlank { entry.clean_title.orEmpty() },
                    sizeBytes = entry.size_bytes,
                    seeders = 0,
                    leechers = 0,
                    qualityTags = emptyList(),
                    record = null,
                    normalizeError = null,
                )
            }
            val selected = members[index]
            val raw = entry.display_title.ifBlank { selected.titleRaw }
            val parsed = SearchParseAlgo.parseRow(raw, entry.release_url)
            return TitlePage(
                members = members,
                selectedIndex = index,
                posterUrl = entry.poster_url?.takeIf { it.isNotBlank() } ?: selected.record?.posterUrl,
                displayTitle = entry.clean_title?.takeIf { it.isNotBlank() }
                    ?: selected.record?.cleanTitle?.takeIf { it.isNotBlank() }
                    ?: parsed.titles.firstOrNull()?.takeIf { it.isNotBlank() }
                    ?: raw,
                year = entry.year ?: selected.record?.year ?: parsed.year,
                fromHistory = true,
            )
        }
    }
}
