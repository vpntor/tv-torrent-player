package org.tvtorrentplayer.tv.ui.details

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.data.bookmarks.BookmarkIds
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SearchTile

class TitlePageTest {
    private val raw = "Одарённая / Gifted (Марк Уэбб / Marc Webb) [2017, США, драма, BDRip 1080p] Dub"
    private val first = ReleaseMember(
        url = "release-1", titleRaw = raw, sizeBytes = 1200, seeders = 15, leechers = 4,
        qualityTags = listOf("1080p"), record = null, normalizeError = null, filmKey = "gifted-2017",
    )
    private val watched = first.copy(url = "release-2", sizeBytes = 3200, seeders = 5)
    private val group = listOf(first, watched)
    private val saved = ContinueWatchingEntry(
        release_url = watched.url, magnet_uri = null, position_ms = 61000, duration_ms = 6060000,
        display_title = raw, clean_title = null, year = null, poster_url = "poster", size_bytes = 3200,
        member_json = Json.encodeToString(watched), members_json = Json.encodeToString(group),
        last_watched_at = 123, playback_byte = 400,
    )
    private val tile = SearchTile(
        id = "gifted-2017", displayTitle = "Одарённая", year = 2017, posterUrl = "poster",
        seeders = 15, leechers = 4, risky = false, audioLanguagesUnknown = false,
        unsupportedCodec = false, members = group,
    )

    @Test
    fun historyKeepsAllChoicesAndSelectsTheWatchedReleaseByUrl() {
        val page = TitlePage.from(saved)
        assertTrue(page.fromHistory)
        assertEquals(group, page.members)
        assertEquals(1, page.selectedIndex)
        assertEquals("Одарённая", page.displayTitle)
        assertEquals(2017, page.year)
        assertEquals("poster", page.posterUrl)
        assertEquals(tile.id, BookmarkIds.of(page.members, page.displayTitle, page.year))
    }

    @Test
    fun catalogueAndBookmarkOpenTheSameTitleAtTheirOwnSelection() {
        val catalogue = TitlePage.from(tile)
        val bookmark = TitlePage.from(tile, selectedIndex = 1)
        assertFalse(catalogue.fromHistory)
        assertEquals(0, catalogue.selectedIndex)
        assertEquals(catalogue.copy(selectedIndex = 1), bookmark)
        assertEquals(bookmark.copy(fromHistory = true), TitlePage.from(saved))
        assertEquals(1, TitlePage.from(tile, selectedIndex = 20).selectedIndex)
        assertEquals(0, TitlePage.from(tile, selectedIndex = -1).selectedIndex)
    }

    @Test
    fun aFinishedFilmAndAnUnstartedFilmStillHaveTheSamePage() {
        val page = TitlePage.from(saved)
        assertEquals(page, TitlePage.from(saved.copy(position_ms = 0, duration_ms = null)))
        assertEquals(page, TitlePage.from(saved.copy(position_ms = saved.duration_ms!!)))
    }

    @Test
    fun oldRowsWithOnlyOneReleaseStillWork() {
        for (rawList in listOf(null, "", "[]", "invalid", "{}")) {
            val page = TitlePage.from(saved.copy(members_json = rawList))
            assertEquals(listOf(watched), page.members)
            assertEquals(0, page.selectedIndex)
        }
    }

    @Test
    fun badOrMissingMetadataCannotSelectTheWrongRelease() {
        val page = TitlePage.from(saved.copy(
            member_json = Json.encodeToString(first),
            members_json = "[null,{},${Json.encodeToString(first)}]",
        ))
        assertEquals(first, page.members.first())
        val selected = page.members[page.selectedIndex]
        assertEquals(watched.url, selected.url)
        assertEquals(raw, selected.titleRaw)
        assertEquals(saved.size_bytes, selected.sizeBytes)
        assertNull(selected.record)
    }

    @Test
    fun groupCanRecoverSelectedMemberWhenTheSingleJsonIsDamaged() {
        val row = saved.copy(member_json = "{", members_json =
            "[${Json.encodeToString(first)},42,${Json.encodeToString(watched)},${Json.encodeToString(first)}]")
        assertEquals(TitlePage.from(saved), TitlePage.from(row))
    }

    @Test
    fun selectedMemberRestoresMissingTitleAndPosterAndPreservesSeriesMetadata() {
        val series = watched.copy(
            titleRaw = "Example / Сезон: 2 / Серии: 1-8 [2023, WEB-DL]",
            record = NormalizedRecord(watched.url, cleanTitle = "Example", year = 2023, posterUrl = "art"),
        )
        val entry = saved.copy(
            members_json = null, member_json = Json.encodeToString(series), display_title = "",
            poster_url = null,
        )
        val page = TitlePage.from(entry)
        assertEquals("Example", page.displayTitle)
        assertEquals(2023, page.year)
        assertEquals("art", page.posterUrl)
        assertEquals(series, page.members.single())
        assertTrue(ReleaseDetailsModel.expectsEpisodeList(page.members.single().titleRaw))
    }

    @Test
    fun basicColumnsAreEnoughWithoutAReleaseListOrNetwork() {
        val old = saved.copy(
            members_json = "broken", member_json = null, clean_title = "Название", year = 2005,
            display_title = "", poster_url = null,
        )
        val page = TitlePage.from(old)
        assertEquals("Название", page.displayTitle)
        assertEquals(2005, page.year)
        assertEquals(watched.url, page.members.single().url)
        assertEquals("Название", page.members.single().titleRaw)
        assertEquals("title:название|2005", BookmarkIds.of(page.members, page.displayTitle, page.year))
    }
}
