package org.tvtorrentplayer.tv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingRepository

class ContinueWatchingRepositoryTest {

    @Test
    fun progressPercentNearEndIs100() {
        val entry = ContinueWatchingEntry(
            release_url = "url",
            magnet_uri = "magnet",
            position_ms = 3_610_000L,
            duration_ms = 3_600_000L,
            display_title = "Film",
            clean_title = "Film",
            year = 2020,
            poster_url = null,
            size_bytes = null,
            member_json = null,
            members_json = null,
            last_watched_at = 0L,
        )
        val card = ContinueWatchingRepository.toCard(entry)
        assertEquals(100, card.progressPercent)
        assertEquals("1:00:10 / 1:00:00", card.progressLine)
    }

    @Test
    fun progressLineUsesThePauseBarClock() {
        val card = ContinueWatchingRepository.toCard(
            entry(positionMs = 97_749L, durationMs = 7_028_132L),
        )
        assertEquals(1, card.progressPercent)
        assertEquals("1:37 / 1:57:08", card.progressLine)
    }

    @Test
    fun progressLineStaysAClockUnderOneHour() {
        val card = ContinueWatchingRepository.toCard(
            entry(positionMs = 19_000L, durationMs = 1_362_000L),
        )
        assertEquals("0:19 / 22:42", card.progressLine)
    }

    @Test
    fun progressLineIsAbsentWithoutADuration() {
        val card = ContinueWatchingRepository.toCard(
            entry(positionMs = 12_000L, durationMs = null),
        )
        assertNull(card.progressPercent)
        assertNull(card.progressLine)
    }

    @Test
    fun collapseSameTitleAndYearKeepsTheNewerWatch() {
        val older = entry(
            positionMs = 50_000L,
            durationMs = null,
            releaseUrl = "older-url",
            displayTitle = "Морской бой (2012)",
            cleanTitle = "Морской бой",
            year = 2012,
            lastWatchedAt = 1_000L,
        )
        val newer = entry(
            positionMs = 10_000L,
            durationMs = null,
            releaseUrl = "newer-url",
            displayTitle = "Морской бой (2012)",
            cleanTitle = "  морской бой ",
            year = 2012,
            lastWatchedAt = 2_000L,
        )
        val collapsed = ContinueWatchingRepository.collapse(listOf(older, newer))
        assertEquals(listOf("newer-url"), collapsed.map { it.release_url })
    }

    @Test
    fun collapseDifferentYearsStayTwo() {
        val earlier = entry(
            positionMs = 1L,
            durationMs = null,
            releaseUrl = "y2012",
            year = 2012,
            lastWatchedAt = 1L,
        )
        val later = entry(
            positionMs = 1L,
            durationMs = null,
            releaseUrl = "y2013",
            year = 2013,
            lastWatchedAt = 9L,
        )
        val collapsed = ContinueWatchingRepository.collapse(listOf(earlier, later))
        assertEquals(listOf("y2013", "y2012"), collapsed.map { it.release_url })
    }

    @Test
    fun collapseBlankTitlesStaySeparate() {
        val older = entry(
            positionMs = 1L,
            durationMs = null,
            releaseUrl = "blank-old",
            displayTitle = "",
            cleanTitle = null,
            year = 2012,
            lastWatchedAt = 1L,
        )
        val newer = entry(
            positionMs = 1L,
            durationMs = null,
            releaseUrl = "blank-new",
            displayTitle = "   ",
            cleanTitle = " ",
            year = 2012,
            lastWatchedAt = 2L,
        )
        val collapsed = ContinueWatchingRepository.collapse(listOf(older, newer))
        assertEquals(listOf("blank-new", "blank-old"), collapsed.map { it.release_url })
    }

    @Test
    fun collapseSameVisibleTitleKeepsOneCardWhenCleanTitleIsBlank() {
        val custom = entry(
            positionMs = 0L,
            durationMs = null,
            releaseUrl = "bd",
            displayTitle = "Морской бой / Battleship (Питер Берг / Peter Berg) Dub [2012, США, BD>DVD9 (Custom)]",
            cleanTitle = null,
            year = null,
            lastWatchedAt = 2_000L,
        )
        val dvd = entry(
            positionMs = 0L,
            durationMs = null,
            releaseUrl = "dvd",
            displayTitle = "Морской бой / Battleship (Питер Берг / Peter Berg) R5 Dub [2012, США, DVD9]",
            cleanTitle = null,
            year = null,
            lastWatchedAt = 1_000L,
        )
        val collapsed = ContinueWatchingRepository.collapse(listOf(custom, dvd))
        assertEquals(listOf("bd"), collapsed.map { it.release_url })
    }

    @Test
    fun forFilmUsesTheTitleAndYearAcrossReleases() {
        val older = entry(
            positionMs = 50_000L,
            durationMs = 120_000L,
            releaseUrl = "older-url",
            displayTitle = "Морской бой (2012)",
            cleanTitle = "Морской бой",
            year = 2012,
            lastWatchedAt = 1_000L,
        )
        val newer = entry(
            positionMs = 10_000L,
            durationMs = 120_000L,
            releaseUrl = "newer-url",
            displayTitle = "Морской бой (2012)",
            cleanTitle = "  морской бой ",
            year = 2012,
            lastWatchedAt = 2_000L,
        )
        val other = entry(
            positionMs = 90_000L,
            durationMs = 120_000L,
            releaseUrl = "other",
            displayTitle = "Другой",
            cleanTitle = "Другой",
            year = 2012,
            lastWatchedAt = 9_000L,
        )
        val match = ContinueWatchingRepository.forFilm(
            listOf(older, newer, other),
            releaseUrls = listOf("page-url"),
            cleanTitle = "Морской бой",
            year = 2012,
            displayTitle = "Морской бой",
        )
        assertEquals("newer-url", match?.release_url)
        assertEquals(10_000L, match?.position_ms)
    }

    @Test
    fun forFilmMatchesAReleaseTitleWhenTheCleanTitleWasNotSaved() {
        val raw = "Курьер / Runner (Скотт Во) [2026, боевик, WEB-DLRip]"
        val saved = entry(
            positionMs = 431_916L,
            durationMs = 5_925_959L,
            releaseUrl = "saved-url",
            displayTitle = raw,
            cleanTitle = null,
            year = null,
            lastWatchedAt = 5L,
        )
        val match = ContinueWatchingRepository.forFilm(
            listOf(saved),
            releaseUrls = listOf("other-release"),
            cleanTitle = "Курьер",
            year = 2026,
            displayTitle = "Курьер",
            rawTitles = listOf(raw),
        )
        assertEquals("saved-url", match?.release_url)
        assertEquals(431_916L, match?.position_ms)
    }

    @Test
    fun collapseTieOnLastWatchedKeepsFurtherPosition() {
        val behind = entry(
            positionMs = 1_000L,
            durationMs = null,
            releaseUrl = "behind",
            lastWatchedAt = 5L,
        )
        val ahead = entry(
            positionMs = 4_000L,
            durationMs = null,
            releaseUrl = "ahead",
            lastWatchedAt = 5L,
        )
        val collapsed = ContinueWatchingRepository.collapse(listOf(behind, ahead))
        assertEquals(listOf("ahead"), collapsed.map { it.release_url })
    }

    private fun entry(
        positionMs: Long,
        durationMs: Long?,
        releaseUrl: String = "url",
        displayTitle: String = "Film",
        cleanTitle: String? = "Film",
        year: Int? = 2020,
        lastWatchedAt: Long = 0L,
    ) = ContinueWatchingEntry(
        release_url = releaseUrl,
        magnet_uri = "magnet",
        position_ms = positionMs,
        duration_ms = durationMs,
        display_title = displayTitle,
        clean_title = cleanTitle,
        year = year,
        poster_url = null,
        size_bytes = null,
        member_json = null,
        members_json = null,
        last_watched_at = lastWatchedAt,
    )
}
