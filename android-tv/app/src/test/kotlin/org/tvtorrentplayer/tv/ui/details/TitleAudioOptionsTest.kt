package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.network.AudioTrackGroup
import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.search.ReleaseMember

class TitleAudioOptionsTest {

    @Test
    fun titleKindsKeepLanguageChipsAndSkipSubtitleLanguages() {
        val options = TitleAudioOptions.fromTitle(
            "Начало / Inception [2010, BDRip 1080p] Dub + MVO + Original Eng + Sub Rus, Eng",
        )
        assertEquals(
            listOf(
                AudioOption("ru", "dub"),
                AudioOption("ru", "multi_voice"),
                AudioOption("en", "original"),
            ),
            options,
        )
    }

    @Test
    fun ukrainianDubStaysUkrainian() {
        val options = TitleAudioOptions.fromTitle("Фільм [2020, WEB-DL] Ukr Dub + Original Eng")
        assertEquals(
            listOf(AudioOption("uk", "dub"), AudioOption("en", "original")),
            options,
        )
    }

    @Test
    fun recordTracksAddLanguagesTheTitleDoesNotName() {
        val member = member(
            "Film [2024, 1080p]",
            NormalizedRecord(
                url = "u",
                audioTracks = listOf(
                    AudioTrackGroup("uk", listOf(AudioTrackEntry(type = "dub"))),
                    AudioTrackGroup("en", listOf(AudioTrackEntry(type = "original"))),
                ),
            ),
        )
        val options = TitleAudioOptions.fromMember(member)
        assertTrue(options.contains(AudioOption("uk", "dub")))
        assertTrue(options.contains(AudioOption("en", "original")))
    }

    @Test
    fun playPicksTheReleaseThatHasTheTargetLanguage() {
        val russian = member("Фильм [BDRip] Dub")
        val english = member("Film [BDRip] Original Eng")
        val index = TitleAudioOptions.memberIndex(listOf(russian, english), "en", currentIndex = 0)
        assertEquals(1, index)
        assertEquals(0, TitleAudioOptions.memberIndex(listOf(russian, english), "ru", currentIndex = 0))
    }

    @Test
    fun sameReleaseWithBothLanguagesStaysPut() {
        val both = member("Film Dub + Original Eng")
        assertEquals(0, TitleAudioOptions.memberIndex(listOf(both), "en", currentIndex = 0))
    }

    @Test
    fun seriesMemoryKeyIsSharedAcrossEpisodeUrls() {
        val episodeOne = TitleAudioKeys.of("шоу|S01-S08", "AABB", "https://rutracker.org/forum/viewtopic.php?t=1")
        val episodeTwo = TitleAudioKeys.of("шоу|S01-S08", "AABB", "https://rutracker.org/forum/viewtopic.php?t=1&file=9")
        assertEquals(episodeOne.first(), episodeTwo.first())
        assertTrue(episodeOne.first().startsWith("film:"))
        assertFalse(episodeOne.any { it.contains("file=9") && it.startsWith("film:") })
    }

    @Test
    fun unparsedWallflowerTitleStillNamesRussianAndEnglish() {
        val title = "Фильм / Example Film " +
            "(Стивен Чбоски / Stephen Chbosky) Dub + Sub (Rus, Eng) + Original Eng " +
            "[2012, США, драма, мелодрама, BDRip 1080p]"
        val record = TitleAudioOptions.playbackRecord(title, null)
        assertEquals("ru", record?.audioTracks?.firstOrNull()?.language)
        assertEquals("dub", record?.audioTracks?.firstOrNull()?.tracks?.firstOrNull()?.type)
        assertEquals("en", record?.audioTracks?.getOrNull(1)?.language)
        assertEquals("original", record?.audioTracks?.getOrNull(1)?.tracks?.firstOrNull()?.type)
    }

    @Test
    fun parsedTrackListWinsOverTheTitle() {
        val parsed = NormalizedRecord(
            url = "u",
            audioTracks = listOf(AudioTrackGroup("uk", listOf(AudioTrackEntry(type = "dub")))),
        )
        val record = TitleAudioOptions.playbackRecord("Film Dub + Original Eng", parsed)
        assertEquals("uk", record?.audioTracks?.single()?.language)
    }

    @Test
    fun chosenLanguageLeadsTheSettingsOrder() {
        assertEquals(
            listOf("uk", "en", "ru"),
            TitleAudioPlayback.languages(listOf("en", "ru"), "uk"),
        )
        assertEquals(listOf("en", "ru"), TitleAudioPlayback.languages(listOf("en", "ru"), null))
    }

    private fun member(title: String, record: NormalizedRecord? = null) = ReleaseMember(
        url = "https://example/$title",
        titleRaw = title,
        sizeBytes = null,
        seeders = 10,
        leechers = 0,
        qualityTags = emptyList(),
        record = record,
        normalizeError = null,
        filmKey = "film",
    )
}
