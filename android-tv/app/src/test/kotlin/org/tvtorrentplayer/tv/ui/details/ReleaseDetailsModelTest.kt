package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.searchparse.SearchParseAlgo

class ReleaseDetailsModelTest {

    private val rawForumTitle =
        "Начало / Inception (Кристофер Нолан / Christopher Nolan) [2010, США, фантастика, BDRip 1080p] Dub + MVO + Original Eng + Sub Rus, Eng"

    @Test
    fun couchTitleShortensTheContinueWatchingTopicLine() {
        val raw = "Матрица / The Matrix (Ларри Вачовски / Larry Wachowski, Энди Вачовски / Andy Wachowski) R5 Dub + Sub Rus + Original Eng [1999, США, фантастика, боевик, DVD9]"
        val title = ReleaseDetailsModel.couchTitle(raw)
        assertEquals("Матрица (1999)", title)
        assertFalse(title.contains("Wachowski"))
        assertFalse(title.contains("DVD9"))
        assertFalse(title.contains("Dub"))
        assertEquals("Начало (2010)", ReleaseDetailsModel.couchTitle("Начало (2010)"))
        assertEquals("", ReleaseDetailsModel.couchTitle("  "))
    }

    @Test
    fun rawForumTitleBecomesShortParsedTitle() {
        val url = "https://rutracker.org/forum/viewtopic.php?t=1000001"
        val parsed = SearchParseAlgo.parseRow(rawForumTitle, url)
        assertEquals(listOf("Начало", "Inception"), parsed.titles)
        assertEquals(2010, parsed.year)

        val page = ReleaseDetailsModel.fromRaw(rawForumTitle, url)
        assertEquals("Начало (2010)", page.title)
        assertFalse(page.title.contains("Inception"))
        assertFalse(page.title.contains("Nolan"))
        assertFalse(page.title.contains("Нолан"))
        assertFalse(page.title.contains("BDRip"))
        assertFalse(page.title.contains("1080"))
        assertFalse(page.title.contains("Dub"))

        val member = member(rawForumTitle, url, qualityTags = listOf("BDRip", "1080p"))
        assertEquals("Начало (2010)", ReleaseDetailsModel.heading(member))
        assertEquals(
            "BDRip, 1080p · Dub, MVO, Original, Sub",
            ReleaseDetailsModel.releaseDistinction(member),
        )
        assertFalse(ReleaseDetailsModel.releaseDistinction(member).contains("Кристофер"))
    }

    @Test
    fun topicLineFillsTheFactLinesTheShortTitleHid() {
        val matrix =
            "Матрица / The Matrix (Ларри Вачовски / Larry Wachowski, Энди Вачовски / Andy Wachowski) R5 Dub + Sub Rus + Original Eng [1999, США, фантастика, боевик, DVD9]"
        val matrixMember = member(matrix, "https://rutracker.org/forum/viewtopic.php?t=9")
        val matrixFacts = ReleaseDetailsModel.facts(matrixMember)
        assertEquals("R5, DVD9", matrixFacts.quality)
        assertEquals("", matrixFacts.video)
        assertEquals("Dub, Sub, Original", matrixFacts.audio)
        assertEquals("Матрица (1999)", ReleaseDetailsModel.heading(matrixMember))
        assertEquals("R5, DVD9", ReleaseDetailsModel.cardLead(matrixMember))

        val inception =
            "Начало / Inception (Кристофер Нолан / Christopher Nolan) Dub [2010, фантастика, боевик, триллер, драма, DTS-HD MA, NTSC]"
        val inceptionFacts = ReleaseDetailsModel.facts(
            member(inception, "https://rutracker.org/forum/viewtopic.php?t=10"),
        )
        assertEquals("NTSC", inceptionFacts.quality)
        assertEquals("", inceptionFacts.video)
        assertEquals("Dub, DTS-HD MA", inceptionFacts.audio)
        assertFalse(inceptionFacts.audio.contains("DTS,"))
        assertFalse(inceptionFacts.audio.endsWith("DTS"))

        val ripped = ReleaseDetailsModel.facts(
            member(
                "Film / Movie (2014) BDRip 1080p x264 AC3 Dub",
                "https://rutracker.org/forum/viewtopic.php?t=11",
            ),
        )
        assertEquals("BDRip, 1080p", ripped.quality)
        assertEquals("H.264", ripped.video)
        assertEquals("AC-3, Dub", ripped.audio)

        val hd = ReleaseTitleFacts.parse("Film DTS-HD 5.1")
        assertEquals("DTS-HD", hd.audio)
        assertFalse(hd.audio.contains("DTS-HD MA"))
    }

    @Test
    fun normalizedRecordWinsOverTheTopicLine() {
        val url = "https://rutracker.org/forum/viewtopic.php?t=12"
        val stored = member("Film (2010) BDRip 1080p x264 AC3 Dub", url).copy(
            record = NormalizedRecord(
                url = url,
                qualityTags = listOf("WEB-DL"),
                videoCodec = "HEVC",
                audioInfo = "RU dub AAC",
            ),
        )
        val facts = ReleaseDetailsModel.facts(stored)
        assertEquals("WEB-DL", facts.quality)
        assertEquals("HEVC", facts.video)
        assertEquals("RU dub AAC", facts.audio)
        assertEquals("WEB-DL", ReleaseDetailsModel.cardLead(stored))
        assertEquals("HEVC · AAC", ReleaseDetailsModel.cardCodecs(stored))
    }

    @Test
    fun cardCodecsNamesVideoAndAudioWithoutRepeatingQuality() {
        val ripped = member(
            "Film / Movie (2014) BDRip 1080p x264 AC3 Dub",
            "https://rutracker.org/forum/viewtopic.php?t=11",
        )
        assertEquals("BDRip, 1080p", ReleaseDetailsModel.cardLead(ripped))
        assertEquals("H.264 · AC-3", ReleaseDetailsModel.cardCodecs(ripped))
        val matrix =
            "Матрица / The Matrix (Ларри Вачовски) R5 Dub + Sub Rus [1999, DVD9]"
        assertEquals("", ReleaseDetailsModel.cardCodecs(member(matrix, "https://rutracker.org/forum/viewtopic.php?t=9")))
    }

    @Test
    fun headingPrefersTheTileDisplayTitle() {
        val member = member(rawForumTitle, "https://rutracker.org/forum/viewtopic.php?t=1000001")
        assertEquals(
            "Начало (2010)",
            ReleaseDetailsModel.heading(member, displayTitle = "Начало", year = 2010),
        )
        assertEquals(
            "Inception (2010)",
            ReleaseDetailsModel.heading(member, displayTitle = "Inception", year = 2010),
        )
    }

    @Test
    fun headingUsesCleanTitleWhenTheTileHasNoDisplayTitle() {
        val member = member(rawForumTitle, "https://rutracker.org/forum/viewtopic.php?t=1").copy(
            record = NormalizedRecord(url = "https://rutracker.org/forum/viewtopic.php?t=1", cleanTitle = "Начало", year = 2010),
        )
        assertEquals("Начало (2010)", ReleaseDetailsModel.heading(member))
    }

    @Test
    fun severalReleasesAreCountedAndTheChosenOneIsMarked() {
        assertNull(ReleaseDetailsModel.releaseCountToShow(0))
        assertNull(ReleaseDetailsModel.releaseCountToShow(1))
        assertEquals(3, ReleaseDetailsModel.releaseCountToShow(3))
        assertFalse(ReleaseDetailsModel.marksChosenRelease(0, 0, memberCount = 1))
        assertTrue(ReleaseDetailsModel.marksChosenRelease(0, 0, memberCount = 3))
        assertFalse(ReleaseDetailsModel.marksChosenRelease(1, 0, memberCount = 3))
        assertTrue(ReleaseDetailsModel.marksChosenRelease(2, 2, memberCount = 3))
        assertFalse(ReleaseDetailsModel.marksChosenRelease(0, 2, memberCount = 3))
    }

    @Test
    fun releaseDistinctionUsesCodecWhenQualityIsMissing() {
        val member = member("Начало / Inception (2010)", "https://rutracker.org/forum/viewtopic.php?t=2").copy(
            qualityTags = emptyList(),
            record = NormalizedRecord(
                url = "https://rutracker.org/forum/viewtopic.php?t=2",
                videoCodec = "AVC",
            ),
        )
        val label = ReleaseDetailsModel.releaseDistinction(member)
        assertEquals("AVC", label)
        assertFalse(label.contains("/"))
    }

    @Test
    fun playButtonNamesQualityAndSize() {
        val eightGb = 8L * 1024 * 1024 * 1024
        val member = member(
            "Film / Movie (2014) BDRip 1080p x264 AC3 Dub",
            "https://rutracker.org/forum/viewtopic.php?t=11",
        ).copy(sizeBytes = eightGb)
        val detail = ReleaseDetailsModel.playButtonDetail(member)
        val size = ReleaseDetailsModel.sizeLabel(member)
        assertTrue(detail.startsWith("BDRip, 1080p · "))
        assertEquals(size, detail.substringAfter(" · "))
    }

    @Test
    fun cardLineKeepsTheSizeAheadOfQuality() {
        val line = ReleaseDetailsModel.cardMetaLine(
            "41 seeders",
            "DVDRip",
            "H.264",
            "1.37 GB",
        )
        assertEquals("41 seeders · 1.37 GB · DVDRip · H.264", line)
        assertEquals("12 seeders", ReleaseDetailsModel.cardMetaLine("12 seeders", "", "", ""))
    }

    @Test
    fun seriesChipUsesTheParsedSeasonMark() {
        assertEquals(
            "S01E02",
            ReleaseDetailsModel.seriesChip("Chernobyl (Чернобыль) (2019) S01E02 WEB-DL"),
        )
        assertEquals(
            "S01E02",
            ReleaseDetailsModel.seriesChip(
                "Чернобыль / Chernobyl / Сезон: 1 серия: 2 [2019, WEB-DL]",
            ),
        )
        assertNull(ReleaseDetailsModel.seriesChip(rawForumTitle))
        assertFalse(ReleaseDetailsModel.expectsEpisodeList(rawForumTitle))
        assertTrue(
            ReleaseDetailsModel.expectsEpisodeList(
                "How I Met Your Mother S02 WEB-DL 1080p",
            ),
        )
        assertTrue(
            ReleaseDetailsModel.expectsEpisodeList(
                "Как я встретил вашу маму / How I Met Your Mother / Сезон: 2 [WEB-DL 1080p]",
            ),
        )
        assertEquals(
            "S01-S08",
            ReleaseDetailsModel.seriesChip(
                "Игра престолов / Game of Thrones / Сезон: 1-8 [2011-2019, BDRip]",
            ),
        )
    }

    @Test
    fun shortVideoHasANonZeroSizeOnThePlayButton() {
        val bytes = 3L * 1024 * 1024
        val clip = member("Clip", "tvtp://download/test").copy(sizeBytes = bytes)
        assertEquals(String.format(Locale.getDefault(), "%.1f MB", 3.0), ReleaseDetailsModel.playButtonDetail(clip))
        assertEquals(ReleaseDetailsModel.sizeLabel(bytes), ReleaseDetailsModel.playButtonDetail(clip))
    }

    @Test
    fun sizeLabelUsesGigabytesOfTheReleasePlayStarts() {
        val eightGb = 8L * 1024 * 1024 * 1024
        val labeled = ReleaseDetailsModel.sizeLabel(member("Матрица", "https://rutracker.org/forum/viewtopic.php?t=1").copy(sizeBytes = eightGb))
        assertEquals(String.format(Locale.getDefault(), "%.2f GB", 8.0), labeled)
        assertEquals(ReleaseDetailsModel.sizeLabel(eightGb), labeled)
        assertNull(ReleaseDetailsModel.sizeLabel(member("Матрица", "https://rutracker.org/forum/viewtopic.php?t=1")))
    }

    private fun member(
        titleRaw: String,
        url: String,
        qualityTags: List<String> = emptyList(),
    ) = ReleaseMember(
        url = url,
        titleRaw = titleRaw,
        sizeBytes = null,
        seeders = 12,
        leechers = 1,
        qualityTags = qualityTags,
        record = null,
        normalizeError = null,
    )
}
