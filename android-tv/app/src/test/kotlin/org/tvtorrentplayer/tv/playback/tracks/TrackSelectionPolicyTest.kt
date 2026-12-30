package org.tvtorrentplayer.tv.playback.tracks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.network.AudioTrackEntry
import org.tvtorrentplayer.tv.network.AudioTrackGroup
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.network.SubtitleTrackEntry
import org.tvtorrentplayer.tv.ui.details.TitleAudioOptions

class TrackSelectionPolicyTest {

    private val policy = TrackSelectionPolicy()

    @Test
    fun dubBeatsAuthorInPreferredRussian() {
        val record = recordRuEn(
            ruTracks = listOf(
                entry(1, "dub", studio = "Movie Dubbing"),
                entry(2, "author"),
            ),
        )
        val containers = listOf(
            container("ru", 0, 0),
            container("ru", 0, 1),
        )
        val result = policy.selectAudio(listOf("ru", "en"), record, containers, null, emptySet())
        assertEquals(TrackStableIds.audio(0, 0), result.audioStableId)
    }

    @Test
    fun preferredAuthorTypeSelectsThatRussianTrack() {
        val record = recordRuEn(
            ruTracks = listOf(
                entry(1, "dub"),
                entry(2, "author"),
            ),
        )
        val containers = listOf(
            container("ru", 0, 0),
            container("ru", 0, 1),
        )
        val result = policy.selectAudio(
            listOf("ru"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "author",
        )
        assertEquals(TrackStableIds.audio(0, 1), result.audioStableId)
    }

    @Test
    fun englishOriginalDoesNotOutrankRussianDubWhenFilmIsRussian() {
        val record = NormalizedRecord(
            url = "u",
            language = "ru",
            audioTracks = listOf(
                AudioTrackGroup("ru", listOf(entry(1, "dub"))),
                AudioTrackGroup("en", listOf(entry(2, "original"))),
            ),
        )
        val ranked = policy.rankMetadataForLanguage(flattenMetadataAudio(record), "ru", "ru")
        assertEquals("dub", ranked.first().entry.type)
    }

    @Test
    fun fallbackOriginalWithRussianSubs() {
        val record = NormalizedRecord(
            url = "u",
            language = "en",
            audioTracks = listOf(
                AudioTrackGroup("en", listOf(entry(1, "original", "en"))),
            ),
            subtitleTracks = listOf(
                SubtitleTrackEntry("ru", "srt", "full", "embedded"),
            ),
        )
        val containers = listOf(container("en", 0, 0))
        val result = policy.selectAudio(listOf("ru"), record, containers, null, emptySet())
        assertNotNull(result.fallbackNotice)
        assertEquals(FallbackKind.ORIGINAL_WITH_SUBS, result.fallbackNotice?.kind)
    }

    @Test
    fun flatSubtitlesListUsedWhenSubtitleTracksEmpty() {
        val record = NormalizedRecord(
            url = "u",
            language = "en",
            subtitles = listOf("ru"),
            audioTracks = listOf(
                AudioTrackGroup("en", listOf(entry(1, "original", "en"))),
            ),
        )
        val containers = listOf(container("en", 0, 0))
        val result = policy.selectAudio(listOf("ru"), record, containers, null, emptySet())
        assertEquals(FallbackKind.ORIGINAL_WITH_SUBS, result.fallbackNotice?.kind)
    }

    @Test
    fun russianChoiceSurvivesWhenThePageWasNotParsed() {
        val title = "Фильм / Example Film " +
            "Dub + Sub (Rus, Eng) + Original Eng [2012, BDRip 1080p]"
        val record = TitleAudioOptions.playbackRecord(title, null)
        val containers = listOf(
            container("rus", 0, 0),
            container("eng", 0, 1),
        )
        val result = policy.selectAudio(
            listOf("ru", "en"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(TrackStableIds.audio(0, 0), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun untaggedTracksFollowTheTitleOrder() {
        val record = TitleAudioOptions.playbackRecord("Film Dub + Original Eng", null)
        val containers = listOf(
            container(null, 0, 0),
            container(null, 0, 1),
        )
        val result = policy.selectAudio(
            listOf("ru"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(TrackStableIds.audio(0, 0), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun containerLanguageTagSelectsRussianWithoutMetadata() {
        val containers = listOf(
            container("eng", 0, 0),
            container("rus", 0, 1),
        )
        val result = policy.selectAudio(listOf("ru"), null, containers, null, emptySet())
        assertEquals(TrackStableIds.audio(0, 1), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun trackNameSelectsRussianWhenTheTagIsMissing() {
        val containers = listOf(
            container(null, 0, 0, label = "English"),
            container(null, 0, 1, label = "Русский дубляж"),
        )
        val result = policy.selectAudio(
            listOf("ru"),
            null,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(TrackStableIds.audio(0, 1), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun russianDubSkipsDefaultEnglishCommentary() {
        val title = "Фильм / Example Film " +
            "Dub + Sub (Rus, Eng) + Original Eng [2012, BDRip 1080p]"
        val record = TitleAudioOptions.playbackRecord(title, null)
        val containers = listOf(
            container("eng", 0, 0, label = "Commentary #1"),
            container("eng", 0, 1, label = "Original"),
            container("rus", 0, 2, label = "RUS / Дубляж"),
        )
        val result = policy.selectAudio(
            listOf("ru", "en"),
            record,
            containers,
            UserTrackOverride(TrackStableIds.audio(0, 0), null, true),
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(TrackStableIds.audio(0, 2), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun labeledRussianDubSkipsCommentaryWhenTheTagIsMissing() {
        val containers = listOf(
            container("eng", 0, 0, label = "Commentary"),
            container("eng", 0, 1, label = "Original"),
            container(null, 0, 2, label = "Русский дубляж"),
        )
        val result = policy.selectAudio(
            listOf("ru"),
            null,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(TrackStableIds.audio(0, 2), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun commentaryIsNotTheEnglishOriginal() {
        val title = "Фильм / Example Film " +
            "Dub + Sub (Rus, Eng) + Original Eng"
        val record = TitleAudioOptions.playbackRecord(title, null)
        val containers = listOf(
            container("eng", 0, 0, label = "Commentary #1"),
            container("eng", 0, 1, label = "Original"),
            container("rus", 0, 2, label = "RUS / Дубляж"),
        )
        val result = policy.selectAudio(
            listOf("en"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "original",
        )
        assertEquals(TrackStableIds.audio(0, 1), result.audioStableId)
        assertNull(result.fallbackNotice)
    }

    @Test
    fun commentaryDefaultDoesNotBeatDialogueWhenTheLanguageMisses() {
        val containers = listOf(
            container("eng", 0, 0, label = "Commentary"),
            container("eng", 0, 1, label = "Original"),
        )
        val result = policy.selectAudio(listOf("de"), null, containers, null, emptySet())
        assertEquals(TrackStableIds.audio(0, 1), result.audioStableId)
    }

    @Test
    fun russianDtsDubBeatsAc3CommentaryWhenTheSoftwareDecoderIsRegistered() {
        val title = "Фильм / Example Film Dub + Original Eng"
        val record = TitleAudioOptions.playbackRecord(title, null)
        val dub = container(
            "rus",
            0,
            0,
            label = "RUS / Дубляж / Blu-Ray",
            mime = "audio/vnd.dts",
            channels = 6,
        )
        val original = container(
            null,
            0,
            1,
            label = "Original",
            mime = "audio/vnd.dts",
            channels = 6,
            containerDefault = false,
        )
        val commentary1 = container(
            null,
            0,
            2,
            label = "Commentary #1",
            mime = "audio/ac3",
            containerDefault = false,
        )
        val commentary2 = container(
            null,
            0,
            3,
            label = "Commentary #2",
            mime = "audio/ac3",
            containerDefault = false,
        )
        val containers = listOf(dub, original, commentary1, commentary2)
        val result = policy.selectAudio(
            listOf("ru"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(dub.stableId, result.audioStableId)
        assertFalse(isCommentaryLabel(containers.first { it.stableId == result.audioStableId }.label))
        val advertised = PlaybackCodecRule.withSoftwareDecoders(
            setOf("video/avc", "audio/ac3", "audio/eac3"),
        )
        val verdict = PlaybackCodecRule.decide(
            videoMimes = listOf("video/avc"),
            audioMimes = containers.map { it.codecMime },
            advertisedDecoders = advertised,
        )
        val play = verdict as PlaybackCodecRule.Verdict.Play
        val playable = play.playableAudioMimes.mapNotNull { PlaybackCodecRule.normalizeMime(it) }.toSet()
        val chosen = containers.first { it.stableId == result.audioStableId }
        assertTrue(PlaybackCodecRule.normalizeMime(chosen.codecMime) in playable)
        assertTrue(PlaybackCodecRule.isDecodable(commentary1.codecMime, advertised))
        assertFalse(result.audioStableId == commentary1.stableId)
        assertFalse(result.audioStableId == commentary2.stableId)
    }

    @Test
    fun twoCommentariesAreNotASilentRussianDub() {
        val title = "Film Dub + Original Eng"
        val record = TitleAudioOptions.playbackRecord(title, null)
        val containers = listOf(
            container("eng", 0, 0, label = "Commentary #1"),
            container("eng", 0, 1, label = "Commentary #2"),
        )
        val result = policy.selectAudio(
            listOf("ru", "en"),
            record,
            containers,
            null,
            emptySet(),
            preferredAudioType = "dub",
        )
        assertEquals(FallbackKind.CONTAINER_DEFAULT, result.fallbackNotice?.kind)
    }

    @Test
    fun undContainerMatchesByIndexWhenCountsEqual() {
        val record = recordRuEn(
            ruTracks = listOf(entry(1, "dub")),
            enTracks = listOf(entry(2, "original", "en")),
        )
        val containers = listOf(
            container(null, 0, 0),
            container(null, 0, 1),
        )
        val result = policy.selectAudio(listOf("ru", "en"), record, containers, null, emptySet())
        assertEquals(TrackStableIds.audio(0, 0), result.audioStableId)
    }

  private fun recordRuEn(
        ruTracks: List<AudioTrackEntry>,
        enTracks: List<AudioTrackEntry> = emptyList(),
    ) = NormalizedRecord(
        url = "u",
        language = "ru",
        audioTracks = buildList {
            if (ruTracks.isNotEmpty()) add(AudioTrackGroup("ru", ruTracks))
            if (enTracks.isNotEmpty()) add(AudioTrackGroup("en", enTracks))
        },
    )

    private fun entry(
        index: Int,
        type: String,
        language: String = "ru",
        studio: String? = null,
    ) = AudioTrackEntry(
        index = index,
        language = language,
        type = type,
        studio = studio,
    )

    private fun container(
        lang: String?,
        group: Int,
        track: Int,
        label: String? = null,
        mime: String? = "audio/mp4a",
        channels: Int = 2,
        containerDefault: Boolean = track == 0,
    ) = ContainerAudioDescriptor(
        stableId = TrackStableIds.audio(group, track),
        languageTag = lang,
        label = label,
        channelCount = channels,
        isContainerDefault = containerDefault,
        globalOrderIndex = track,
        groupIndex = group,
        trackIndexInGroup = track,
        codecMime = mime,
    )
}
