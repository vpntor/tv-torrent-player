package org.tvtorrentplayer.tv.data.bookmarks

import kotlinx.serialization.Serializable
import org.tvtorrentplayer.tv.search.ReleaseMember

@Serializable
data class Bookmark(
    val id: String,
    val displayTitle: String,
    val year: Int? = null,
    val posterUrl: String? = null,
    val membersJson: String,
    val selectedIndex: Int = 0,
    val addedAtMs: Long,
)

object BookmarkIds {
    fun of(members: List<ReleaseMember>, displayTitle: String?, year: Int?): String {
        val key = members.firstNotNullOfOrNull { it.filmKey?.takeIf(String::isNotBlank) }
        if (key != null) return key
        val title = displayTitle?.trim().orEmpty()
        if (title.isNotEmpty() && year != null) return "title:${title.lowercase()}|$year"
        val url = members.firstOrNull { it.url.isNotBlank() }?.url
        if (url != null) return "url:$url"
        return "title:${title.lowercase()}"
    }

    fun isRisky(seeders: Int, minSeeders: Int): Boolean {
        return minSeeders > 0 && seeders < minSeeders
    }
}
