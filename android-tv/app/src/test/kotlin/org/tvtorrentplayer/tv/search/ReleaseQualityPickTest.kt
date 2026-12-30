package org.tvtorrentplayer.tv.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.data.AppSettings
import org.tvtorrentplayer.tv.data.ReleaseQualityMode
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.SearchResultItem

class ReleaseQualityPickTest {
    private val gib = 1024L * 1024L * 1024L

    @Test
    fun webDlSeasonPackBeatsCamAndIsNotHidden() {
        val pack = release(
            url = "pack",
            title = "Как я встретил вашу маму / How I Met Your Mother / Сезон: 1 [1080p, WEB-DL]",
            seeders = 30,
            sizeBytes = 20L * gib,
            durationMinutes = 45,
        )
        val cam = release(
            url = "cam",
            title = "Как я встретил вашу маму / How I Met Your Mother / Сезон: 1 [CAMRip]",
            seeders = 200,
            sizeBytes = 8L * gib,
            durationMinutes = 180,
        )
        val ranked = ReleaseQualityPick.rank(listOf(cam, pack), ReleaseQualityMode.ORDINARY)
        assertEquals("pack", ranked.first().url)
        assertEquals("cam", ranked.last().url)

        val outcome = SearchFilterPipeline.groupReleases(
            listOf(mutable(pack), mutable(cam)),
            minSeeders = 50,
        )
        assertEquals(0, outcome.hiddenLargeReleases)
        assertEquals(1, outcome.tiles.size)
        assertEquals(listOf("pack", "cam"), outcome.tiles.single().members.map { it.url })
    }

    @Test
    fun webDlBeatsAMoreSeededHdRipAndARemux() {
        val web = release("web", "Матрица / The Matrix [1999, 1080p, WEB-DL]", seeders = 40, sizeBytes = 8L * gib)
        val hdrip = release("hdrip", "Матрица / The Matrix [1999, 1080p, HDRip]", seeders = 400, sizeBytes = 4L * gib)
        val remux = release("remux", "Матрица / The Matrix [1999, 1080p, Remux]", seeders = 80, sizeBytes = 30L * gib)
        val ranked = ReleaseQualityPick.rank(listOf(remux, hdrip, web), ReleaseQualityMode.ORDINARY)
        assertEquals(listOf("web", "hdrip", "remux"), ranked.map { it.url })
    }

    @Test
    fun bdRipTiesWebDlThenMoreSeedersThenSmallerSize() {
        val web = release("web", "Film [1080p WEB-DL]", seeders = 40, sizeBytes = 10L * gib)
        val bd = release("bd", "Film [1080p BDRip]", seeders = 40, sizeBytes = 8L * gib)
        val more = release("more", "Film [1080p WEB-DL]", seeders = 60, sizeBytes = 15L * gib)
        val ranked = ReleaseQualityPick.rank(listOf(web, bd, more), ReleaseQualityMode.ORDINARY)
        assertEquals(listOf("more", "bd", "web"), ranked.map { it.url })
    }

    @Test
    fun uhdIsNotTheOrdinaryPick() {
        val uhd = release("uhd", "Матрица [2160p WEB-DL]", seeders = 500, sizeBytes = 40L * gib)
        val hd = release("hd", "Матрица [1080p BDRip]", seeders = 10, sizeBytes = 9L * gib)
        val ranked = ReleaseQualityPick.rank(listOf(uhd, hd), ReleaseQualityMode.ORDINARY)
        assertEquals("hd", ranked.first().url)
        assertTrue(ranked.any { it.url == "uhd" })
    }

    @Test
    fun lighterPrefers720p() {
        val full = release("full", "Film [1080p WEB-DL]", seeders = 100, sizeBytes = 8L * gib)
        val light = release("light", "Film [720p WEB-DL]", seeders = 5, sizeBytes = 2L * gib)
        val ranked = ReleaseQualityPick.rank(listOf(full, light), ReleaseQualityMode.LIGHTER)
        assertEquals("light", ranked.first().url)
    }

    @Test
    fun discMayChooseARemux() {
        val web = release("web", "Film [1080p WEB-DL]", seeders = 100, sizeBytes = 8L * gib)
        val remux = release("remux", "Film [1080p Remux]", seeders = 10, sizeBytes = 30L * gib)
        val ranked = ReleaseQualityPick.rank(listOf(web, remux), ReleaseQualityMode.DISC)
        assertEquals("remux", ranked.first().url)
    }

    @Test
    fun episodeIsChosenOnlyWhenNoSeasonPackExists() {
        val pack = release(
            "pack",
            "Show / Сезон: 1 [1080p WEB-DL]",
            seeders = 10,
            sizeBytes = 20L * gib,
        )
        val episode = release(
            "episode",
            "Show S01E01 [1080p WEB-DL]",
            seeders = 500,
            sizeBytes = 1L * gib,
        )
        val withPack = ReleaseQualityPick.rank(listOf(episode, pack), ReleaseQualityMode.ORDINARY)
        assertEquals("pack", withPack.first().url)

        val dump = release(
            "dump",
            "Show / Сезон: 1-8 [1080p BDRip]",
            seeders = 400,
            sizeBytes = 80L * gib,
        )
        val airing = ReleaseQualityPick.rank(listOf(dump, episode), ReleaseQualityMode.ORDINARY)
        assertEquals("episode", airing.first().url)
        assertTrue(airing.any { it.url == "dump" })
    }

    @Test
    fun episodeRangeIsAPackAndACamIsNeverTheDefault() {
        val range = release(
            "range",
            "Show / Сезон: 2 / Серии: 1-22 [1080p WEB-DL]",
            seeders = 12,
            sizeBytes = 22L * gib,
        )
        val single = release(
            "single",
            "Show S02E03 [1080p WEB-DL]",
            seeders = 90,
            sizeBytes = 1L * gib,
        )
        val cam = release(
            "cam",
            "Show / Сезон: 2 [телесинх]",
            seeders = 300,
            sizeBytes = 4L * gib,
        )
        val ranked = ReleaseQualityPick.rank(listOf(cam, single, range), ReleaseQualityMode.ORDINARY)
        assertEquals("range", ranked.first().url)
        assertEquals("cam", ranked.last().url)
    }

    @Test
    fun savedSizeCeilingMigratesToOrdinary() {
        assertEquals(ReleaseQualityMode.ORDINARY, AppSettings().releaseQuality)
        assertEquals(ReleaseQualityMode.ORDINARY, ReleaseQualityMode.migrate(null, null))
        assertEquals(ReleaseQualityMode.ORDINARY, ReleaseQualityMode.migrate(null, 0))
        assertEquals(ReleaseQualityMode.ORDINARY, ReleaseQualityMode.migrate(null, 4))
        assertEquals(ReleaseQualityMode.ORDINARY, ReleaseQualityMode.migrate(null, 8))
        assertEquals(ReleaseQualityMode.ORDINARY, ReleaseQualityMode.migrate(null, 15))
        assertEquals(ReleaseQualityMode.LIGHTER, ReleaseQualityMode.migrate("LIGHTER", 8))
        assertEquals(ReleaseQualityMode.DISC, ReleaseQualityMode.migrate("DISC", 0))
    }

    private fun release(
        url: String,
        title: String,
        seeders: Int,
        sizeBytes: Long?,
        durationMinutes: Int? = null,
    ): ReleaseMember {
        val record = durationMinutes?.let {
            NormalizedRecord(url = url, cleanTitle = title, durationMinutes = it)
        }
        return ReleaseMember(
            url = url,
            titleRaw = title,
            sizeBytes = sizeBytes,
            seeders = seeders,
            leechers = 1,
            qualityTags = emptyList(),
            record = record,
            normalizeError = null,
        )
    }

    private fun mutable(member: ReleaseMember) = SearchFilterPipeline.MutableRelease(
        SearchResultItem(
            url = member.url,
            titleRaw = member.titleRaw,
            sizeBytes = member.sizeBytes,
            seeders = member.seeders,
            leechers = member.leechers,
            record = member.record,
        ),
        record = member.record,
        filmKey = "himym|S01",
    )
}
