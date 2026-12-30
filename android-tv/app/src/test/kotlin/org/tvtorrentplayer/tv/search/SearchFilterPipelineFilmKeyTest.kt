package org.tvtorrentplayer.tv.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.SearchResultItem

class SearchFilterPipelineFilmKeyTest {

    @Test
    fun sameFilmKeyDifferentTitleRawProducesOneTile() {
        val key = "интерстеллар|2014"
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("u1", "Interstellar / Интерстеллар (2014)", filmKey = key, seeders = 100),
                row("u2", "Интерстеллар (2014) HDRip", filmKey = key, seeders = 50),
            ),
            minSeeders = 50,
        )
        assertEquals(1, outcome.tiles.size)
        assertEquals(2, outcome.tiles[0].members.size)
        assertEquals(key, outcome.tiles[0].id)
    }

    @Test
    fun differentFilmKeysProduceTwoTiles() {
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("u1", "Film A", filmKey = "a|2020", seeders = 80),
                row("u2", "Film B", filmKey = "b|2020", seeders = 70),
            ),
            minSeeders = 50,
        )
        assertEquals(2, outcome.tiles.size)
    }

    @Test
    fun episodeSuffixesStaySeparateTiles() {
        val base = "chernobyl|2019"
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("u1", "Ep 5", filmKey = "$base|S02E05", seeders = 80),
                row("u2", "Ep 6", filmKey = "$base|S02E06", seeders = 75),
            ),
            minSeeders = 50,
        )
        assertEquals(2, outcome.tiles.size)
        assertNotEquals(outcome.tiles[0].id, outcome.tiles[1].id)
    }

    @Test
    fun ungroupedFilmKeysAreSingletonTiles() {
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("https://r/t/1", "Mystery", filmKey = "ungrouped:1", seeders = 80),
                row("https://r/t/2", "Other", filmKey = "ungrouped:2", seeders = 70),
            ),
            minSeeders = 50,
        )
        assertEquals(2, outcome.tiles.size)
        assertEquals("https://r/t/1", outcome.tiles[0].id)
        assertEquals("https://r/t/2", outcome.tiles[1].id)
    }

    @Test
    fun normalizeRefinesDisplayTitleWithoutChangingGroup() {
        val key = "shrek|2001"
        val mutable = listOf(
            row("u1", "Shrek raw", filmKey = key, seeders = 90).also {
                it.record = NormalizedRecord(url = "u1", cleanTitle = "Shrek", year = 2001)
            },
            row("u2", "Шрек raw", filmKey = key, seeders = 85).also {
                it.record = NormalizedRecord(url = "u2", cleanTitle = "Shrek", year = 2001)
            },
        )
        val outcome = SearchFilterPipeline.groupReleases(mutable, minSeeders = 50)
        assertEquals(1, outcome.tiles.size)
        assertEquals("Shrek", outcome.tiles[0].displayTitle)
        assertEquals(2001, outcome.tiles[0].year)
    }

    @Test
    fun largeMemberStaysInTheGroup() {
        val gib = 1024L * 1024L * 1024L
        val key = "big|2020"
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("small", "Small", filmKey = key, seeders = 80, sizeBytes = 3L * gib),
                row("huge", "Huge", filmKey = key, seeders = 200, sizeBytes = 30L * gib),
            ),
            minSeeders = 50,
        )
        assertEquals(1, outcome.tiles.size)
        assertEquals(2, outcome.tiles[0].members.size)
        assertEquals(setOf("small", "huge"), outcome.tiles[0].members.map { it.url }.toSet())
        assertEquals(0, outcome.hiddenLargeReleases)
    }

    @Test
    fun parseDisplayTitleBeforeNormalize() {
        val key = "dune|2021"
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                SearchFilterPipeline.MutableRelease(
                    SearchResultItem(
                        url = "u1",
                        titleRaw = "Dune (2021) WEB-DL",
                        seeders = 60,
                        leechers = 1,
                    ),
                    filmKey = key,
                    parseTitles = listOf("Dune"),
                    parseYear = 2021,
                ),
            ),
            minSeeders = 50,
        )
        assertEquals("Dune", outcome.tiles.single().displayTitle)
        assertEquals(2021, outcome.tiles.single().year)
    }

    @Test
    fun normalizeGroupKeyGroupsWhenParseUngrouped() {
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(
                row("u1", "Raw 1", filmKey = "ungrouped:99", seeders = 80).also {
                    it.record = NormalizedRecord(url = "u1", cleanTitle = "Shared", year = 2010)
                },
                row("u2", "Raw 2", filmKey = "ungrouped:100", seeders = 70).also {
                    it.record = NormalizedRecord(url = "u2", cleanTitle = "Shared", year = 2010)
                },
            ),
            minSeeders = 50,
        )
        assertEquals(1, outcome.tiles.size)
        assertEquals(FilmGrouping.normalizeGroupKey("Shared", 2010), outcome.tiles[0].id)
    }

    @Test
    fun fewerSeedersThanTheFloorIsMarkedWithThatFloor() {
        val outcome = SearchFilterPipeline.groupReleases(
            listOf(row("u1", "Film A", filmKey = "a|2020", seeders = 41)),
            minSeeders = 50,
        )
        assertTrue(outcome.tiles[0].risky)
        assertEquals(50, outcome.tiles[0].seederFloor)
        assertEquals(41, outcome.tiles[0].seeders)
    }

    private fun row(
        url: String,
        titleRaw: String,
        filmKey: String? = null,
        seeders: Int = 80,
        sizeBytes: Long? = null,
    ): SearchFilterPipeline.MutableRelease =
        SearchFilterPipeline.MutableRelease(
            SearchResultItem(
                url = url,
                titleRaw = titleRaw,
                sizeBytes = sizeBytes,
                seeders = seeders,
                leechers = 1,
            ),
            filmKey = filmKey,
        )
}
