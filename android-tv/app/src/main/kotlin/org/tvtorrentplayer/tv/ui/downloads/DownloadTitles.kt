package org.tvtorrentplayer.tv.ui.downloads

import kotlinx.coroutines.CancellationException
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.download.DownloadItem
import org.tvtorrentplayer.tv.download.downloadUrl
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.series.InfoHashHex
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import org.tvtorrentplayer.tv.ui.details.TitlePage

internal data class DownloadTitle(val page: TitlePage, val heading: String, val edition: String) {
    val selected get() = page.members[page.selectedIndex]
}

internal class DownloadTitles(
    bookmarks: List<TitlePage>,
    history: List<ContinueWatchingEntry>,
) {
    private val byUrl = buildMap {
        for (page in bookmarks) page.members.forEachIndexed { index, member ->
            if (member.url.isNotBlank()) putIfAbsent(member.url, page.copy(selectedIndex = index))
        }
    }
    private val watched = history.associateBy { it.release_url }
    private val byHash = history.groupBy { InfoHashHex.fromMagnet(it.magnet_uri.orEmpty()) }

    fun resolve(item: DownloadItem): DownloadTitle {
        val hash = item.id.hash
        val url = if (item.releaseUrl == downloadUrl(hash)) {
            byHash[hash]?.singleOrNull()?.release_url?.takeIf { it.isNotBlank() } ?: item.releaseUrl
        } else item.releaseUrl
        val entry = watched[url]?.takeIf { row ->
            InfoHashHex.fromMagnet(row.magnet_uri.orEmpty())?.let { it == hash } != false
        }
        val page = byUrl[url] ?: entry?.let(TitlePage::from) ?: TitlePage(
            members = listOf(ReleaseMember(url, item.title, item.sizeBytes, 0, 0, emptyList(), null, null)),
            selectedIndex = 0, posterUrl = null, displayTitle = item.title, year = null,
        )
        val member = page.members[page.selectedIndex]
        val heading = ReleaseDetailsModel.heading(member, page.displayTitle, page.year)
        val edition = listOfNotNull(
            ReleaseDetailsModel.seriesChip(member.titleRaw)?.takeUnless { it in heading },
            ReleaseDetailsModel.cardLead(member).takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        return DownloadTitle(
            page.copy(download = item.id, fromHistory = entry != null,
                posterUrl = page.posterUrl ?: entry?.poster_url ?: member.record?.posterUrl),
            heading, edition,
        )
    }

    companion object {
        suspend fun read(app: TvApplication): DownloadTitles {
            val bookmarks = app.bookmarkRepository
            val pages = bookmarks.items.value.map { saved ->
                TitlePage(bookmarks.membersOf(saved), saved.selectedIndex, saved.posterUrl, saved.displayTitle, saved.year)
            }
            val history = try {
                app.continueWatchingRepository.listAll()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {

                emptyList()
            }
            return DownloadTitles(pages, history)
        }
    }
}
