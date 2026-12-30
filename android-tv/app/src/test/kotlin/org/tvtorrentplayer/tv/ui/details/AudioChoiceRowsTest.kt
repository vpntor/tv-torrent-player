package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.search.ReleaseMember

class AudioChoiceRowsTest {

    @Test
    fun filmRowsArePlayActionsNotCheckboxes() {
        val rows = AudioChoiceRows.present(
            options = listOf(AudioOption("ru", "dub"), AudioOption("en", "original")),
            series = false,
            remembered = AudioOption("ru", "dub"),
            settingsLanguage = "en",
            optionLabel = { "${it.language}/${it.kind}" },
            playPrefix = "Play",
        )
        assertEquals(listOf("Play · ru/dub", "Play · en/original"), rows.map { it.text })
        assertTrue(rows.all { it.role == AudioRowRole.PLAY })
        assertTrue(rows.all { it.startsPlayback })
        assertTrue(rows.none { it.checked })
        assertTrue(rows.none { it.text.contains("[x]") || it.text.contains("[ ]") })
    }

    @Test
    fun seriesRowsAreAStickyChoice() {
        val rows = AudioChoiceRows.present(
            options = listOf(AudioOption("ru", "dub"), AudioOption("en", "original")),
            series = true,
            remembered = AudioOption("ru", "dub"),
            settingsLanguage = "en",
            optionLabel = { it.language },
            playPrefix = "Play",
        )
        assertEquals(1, rows.count { it.checked })
        assertEquals("[x] ru", rows.first { it.checked }.text)
        assertTrue(rows.all { it.role == AudioRowRole.CHOOSE })
        assertTrue(rows.all { !it.startsPlayback })
        assertTrue(rows.none { it.text.startsWith("Play") })
    }

    @Test
    fun seriesWithoutAMemoryChecksTheSettingsLanguageWhenItExists() {
        val rows = AudioChoiceRows.present(
            options = listOf(AudioOption("ru", "dub"), AudioOption("en", "original")),
            series = true,
            remembered = null,
            settingsLanguage = "en",
            optionLabel = { it.language },
            playPrefix = "Play",
        )
        assertEquals("en", rows.single { it.checked }.option.language)
    }

    @Test
    fun listIsTheTracksOnThisReleaseOnly() {
        val thisRelease = member("Film [BDRip] Dub + Original Eng")
        val otherRelease = member("Інший фільм [BDRip] Ukr Dub")
        val settingsCatalog = listOf("en", "ru", "uk", "de", "fr", "es", "it", "ja", "ko", "zh")
        val merged = TitleAudioOptions.fromMembers(listOf(thisRelease, otherRelease))
        val shown = AudioChoiceRows.available(thisRelease)
        assertTrue(merged.any { it.language == "uk" })
        assertEquals(listOf("ru", "en"), shown.map { it.language })
        val rows = AudioChoiceRows.present(
            options = shown,
            series = false,
            remembered = null,
            settingsLanguage = "de",
            optionLabel = { it.language },
            playPrefix = "Play",
        )
        assertEquals(listOf("ru", "en"), rows.map { it.option.language })
        assertTrue(rows.none { it.option.language in settingsCatalog.minus(setOf("ru", "en")) })
        assertTrue(rows.all { it.startsPlayback && !it.text.contains("[") })
    }

    @Test
    fun filmPlayUsesTheRowAndSeriesPlayUsesTheRememberedChoice() {
        val row = AudioOption("ru", "dub")
        val remembered = AudioOption("uk", "dub")
        assertEquals(row, TitleAudioPlayback.pick(oneShot = row, remembered = remembered, episode = false))
        assertEquals(null, TitleAudioPlayback.pick(oneShot = null, remembered = remembered, episode = false))
        assertEquals(remembered, TitleAudioPlayback.pick(oneShot = null, remembered = remembered, episode = true))
        assertEquals(null, TitleAudioPlayback.pick(oneShot = null, remembered = null, episode = true))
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
