package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tvtorrentplayer.tv.network.NormalizedRecord
import org.tvtorrentplayer.tv.search.ReleaseMember

class PlaybackByteOffsetTest {

    @Test
    fun usesDurationAndFileSize() {
        val member = ReleaseMember(
            url = "u",
            titleRaw = "t",
            sizeBytes = null,
            seeders = 0,
            leechers = 0,
            qualityTags = emptyList(),
            record = NormalizedRecord(
                url = "u",
                cleanTitle = "T",
                year = 2000,
                durationMinutes = 60,
                fileSizeGb = 1.0,
                videoCodec = "h264",
            ),
            normalizeError = null,
        )
        val fileSize = 1_000_000_000L
        val halfHourMs = 30 * 60_000L
        val offset = PlaybackByteOffset.estimateByteOffset(halfHourMs, fileSize, member)
        assertEquals(fileSize / 2, offset)
    }

    @Test
    fun unknownDurationStaysAtTheStart() {
        val member = ReleaseMember(
            url = "u",
            titleRaw = "t",
            sizeBytes = null,
            seeders = 0,
            leechers = 0,
            qualityTags = emptyList(),
            record = null,
            normalizeError = null,
        )
        assertEquals(0L, PlaybackByteOffset.estimateByteOffset(18_000L, 24_000_000_000L, member))
    }

    @Test
    fun unknownDurationResumeUsesSavedByte() {
        val member = memberWithoutDuration()
        val saved = 80L * 1024 * 1024
        val offset = PlaybackByteOffset.resumeWindowByte(60_000L, 24_000_000_000L, member, saved)
        assertEquals(saved - PlaybackTuning.STREAM_KEEP_BEHIND_BYTES, offset)
        assertEquals(true, offset > 0L)
    }

    @Test
    fun unknownDurationWithoutSavedByteStaysAtTheStart() {
        val member = memberWithoutDuration()
        assertEquals(0L, PlaybackByteOffset.resumeWindowByte(60_000L, 24_000_000_000L, member, 0L))
    }

    @Test
    fun playerDurationPlacesAFarSeekInTheFile() {
        val fileSize = 900_000_000L
        val half = PlaybackByteOffset.byteAtPlayerTime(15 * 60_000L, 30 * 60_000L, fileSize)
        assertEquals(fileSize / 2, half)
        val kept = PlaybackByteOffset.windowByteForSeek(
            positionMs = 15 * 60_000L,
            playerDurationMs = 0L,
            fileSize = fileSize,
            currentWindowByte = 200_000_000L,
        )
        assertEquals(200_000_000L, kept)
        assertEquals(
            fileSize / 2,
            PlaybackByteOffset.windowByteForSeek(15 * 60_000L, 30 * 60_000L, fileSize, 0L),
        )
    }

    @Test
    fun knownDurationResumeUsesTheTimeFraction() {
        val member = memberWithDuration(60)
        val fileSize = 1_000_000_000L
        val saved = 80L * 1024 * 1024
        val offset = PlaybackByteOffset.resumeWindowByte(30 * 60_000L, fileSize, member, saved)
        assertEquals(fileSize / 2, offset)
    }

    private fun memberWithoutDuration(): ReleaseMember = ReleaseMember(
        url = "u",
        titleRaw = "t",
        sizeBytes = null,
        seeders = 0,
        leechers = 0,
        qualityTags = emptyList(),
        record = null,
        normalizeError = null,
    )

    private fun memberWithDuration(minutes: Int): ReleaseMember = ReleaseMember(
        url = "u",
        titleRaw = "t",
        sizeBytes = null,
        seeders = 0,
        leechers = 0,
        qualityTags = emptyList(),
        record = NormalizedRecord(
            url = "u",
            cleanTitle = "T",
            year = 2000,
            durationMinutes = minutes,
            fileSizeGb = 1.0,
            videoCodec = "h264",
        ),
        normalizeError = null,
    )
}
