package org.tvtorrentplayer.tv.ui.downloads

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.download.*
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.ui.details.TitlePage

class DownloadTitlesTest {
    private val hash = "a".repeat(40)
    private val first = ReleaseMember("other", "Example (2025)", 6000, 20, 0, emptyList(), null, null)
    private val selected = first.copy(url = "selected", titleRaw = "Example / S02 [2025, WEB-DL 1080p]")
    private val group = listOf(first, selected)
    private val item = DownloadItem(DownloadId(hash), "Example", selected.url, 3000,
        TransferSnapshot.pending(hash, SaveTarget.TV, setOf(3)))
    private val saved = ContinueWatchingEntry(selected.url, "magnet:?xt=urn:btih:$hash", 42000L,
        60000L, "Example", "Example", 2025, "artwork", 6000,
        Json.encodeToString(selected), Json.encodeToString(group), 1L)

    @Test fun chosenTorrentWinsOverBookmarkSelectionAndPreservesOtherReleases() {
        val bookmark = TitlePage(group, 0, null, "Example", 2025)
        val title = DownloadTitles(listOf(bookmark), listOf(saved)).resolve(item)
        assertEquals(group, title.page.members)
        assertEquals(1, title.page.selectedIndex)
        assertEquals(selected, title.selected)
        assertEquals("Example (2025)", title.heading)
        assertTrue(title.edition.contains("1080p"))
        assertEquals("artwork", title.page.posterUrl)
        assertEquals(item.id, title.page.download)
        assertTrue(title.page.fromHistory)
    }

    @Test fun removingBookmarkAndHistoryStillLeavesAUsableTitlePage() {
        val unrelated = TitlePage(listOf(first), 0, "wrong", "Example", 2025)
        val plain = DownloadTitles(listOf(unrelated), emptyList()).resolve(item)
        assertEquals(1, plain.page.members.size)
        assertEquals(selected.url, plain.selected.url)
        assertEquals(item.sizeBytes, plain.selected.sizeBytes)
        assertNull(plain.page.posterUrl)
        assertFalse(plain.page.fromHistory)
        val watched = DownloadTitles(emptyList(), listOf(saved)).resolve(item)
        assertEquals(selected, watched.selected)
        assertEquals(group, watched.page.members)
    }

    @Test fun nodeUsesRecordedHashOnlyWhenUnambiguousAndNeverAnUnrelatedHistoryEntry() {
        val node = item.copy(id = DownloadId(hash, "node"), releaseUrl = downloadUrl(hash))
        val remote = DownloadTitles(emptyList(), listOf(saved)).resolve(node)
        assertEquals(node.id, remote.page.download)
        assertEquals(selected.url, remote.selected.url)
        val local = DownloadTitles(emptyList(), listOf(saved)).resolve(item.copy(releaseUrl = downloadUrl(hash)))
        assertEquals(selected.url, local.selected.url)
        assertEquals(item.id, local.page.download)
        val ambiguous = DownloadTitles(emptyList(), listOf(saved, saved.copy(release_url = "another"))).resolve(node)
        assertEquals(node.releaseUrl, ambiguous.selected.url)
        val otherHash = saved.copy(magnet_uri = "magnet:?xt=urn:btih:" + "b".repeat(40))
        assertFalse(DownloadTitles(emptyList(), listOf(otherHash)).resolve(item).page.fromHistory)
    }
}
