package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackResumeWindowTest {

    private val ahead = PlaybackTuning.STREAM_AHEAD_BYTES
    private val keep = PlaybackTuning.STREAM_KEEP_BEHIND_BYTES

    @Test
    fun freshStartKeepsOpeningThenRefillsBeforeTheWindowRunsOut() {
        val inside = PlaybackWindowAnchor.holdOrFollowRead(0L, 50L * 1024 * 1024, ahead, keep)
        assertEquals(0L, inside)
        assertEquals(ahead / 2 - keep, PlaybackWindowAnchor.holdOrFollowRead(0L, ahead / 2, ahead, keep))
        val read = ahead + 100L
        val followed = PlaybackWindowAnchor.holdOrFollowRead(0L, read, ahead, keep)
        assertEquals(read - keep, followed)
    }

    @Test
    fun resumeAnchorSurvivesAHeaderRead() {
        val anchor = 200L * 1024 * 1024
        val held = PlaybackWindowAnchor.holdOrFollowRead(anchor, 2L * 1024 * 1024, ahead, keep)
        assertEquals(anchor, held)
    }

    @Test
    fun resumeAnchorStaysUntilTheReadReachesIt() {
        val anchor = 2L * 1024 * 1024 * 1024
        val held = PlaybackWindowAnchor.holdOrFollowRead(anchor, ahead, ahead, keep)
        assertEquals(anchor, held)
    }

    @Test
    fun readPastTheAheadWindowFollowsThePicture() {
        val anchor = 200L * 1024 * 1024
        val read = ahead + anchor
        val followed = PlaybackWindowAnchor.holdOrFollowRead(anchor, read, ahead, keep)
        assertEquals(read - keep, followed)
    }

    @Test
    fun unknownDurationSeekDoesNotReturnToTheStart() {
        val anchor = 200L * 1024 * 1024
        val held = PlaybackWindowAnchor.afterSeek(anchor, timeEstimate = 0L, durationKnown = false)
        assertEquals(anchor, held)
    }

    @Test
    fun knownDurationSeekUsesTheTimeEstimate() {
        val estimate = 500L * 1024 * 1024
        val moved = PlaybackWindowAnchor.afterSeek(200L * 1024 * 1024, estimate, durationKnown = true)
        assertEquals(estimate, moved)
    }

    @Test
    fun savingTheResumeByteLeavesTheMagnet() {
        val store = InMemoryPlaybackSessionStore()
        val magnet = "magnet:?xt=urn:btih:abc"
        store.onPlaybackExited(
            PlaybackExitSnapshot(
                positionMs = 60_000L,
                magnetUri = magnet,
                releaseUrl = "https://rutracker.org/forum/viewtopic.php?t=1",
                durationMs = null,
                displayTitle = "Начало",
                cleanTitle = null,
                year = 2010,
                posterUrl = null,
                sizeBytes = null,
                member = null,
                membersJson = null,
                playbackByte = null,
            ),
        )
        store.onPlaybackExited(
            PlaybackExitSnapshot(
                positionMs = 90_000L,
                magnetUri = null,
                releaseUrl = "https://rutracker.org/forum/viewtopic.php?t=1",
                durationMs = null,
                displayTitle = "Начало",
                cleanTitle = null,
                year = 2010,
                posterUrl = null,
                sizeBytes = null,
                member = null,
                membersJson = null,
                playbackByte = 80L * 1024 * 1024,
            ),
        )
        assertEquals(magnet, store.lastMagnet("https://rutracker.org/forum/viewtopic.php?t=1"))
        assertEquals(80L * 1024 * 1024, store.lastPlaybackByte("https://rutracker.org/forum/viewtopic.php?t=1"))
    }

    @Test
    fun restartDropsTheTitleResumeByte() {
        val store = InMemoryPlaybackSessionStore()
        val url = "https://rutracker.org/forum/viewtopic.php?t=1"
        val magnet = "magnet:?xt=urn:btih:abc"
        store.onPlaybackExited(exit(url, magnet, positionMs = 90_000L, playbackByte = 80L * 1024 * 1024))
        store.onPlaybackExited(
            exit(url, magnet, positionMs = 0L, playbackByte = null).copy(dropPlaybackByte = true),
        )
        assertEquals(0L, store.lastPositionMs(url))
        assertEquals(null, store.lastPlaybackByte(url))
        assertEquals(magnet, store.lastMagnet(url))
    }

    @Test
    fun restartGateIgnoresAStaleRead() {
        val gate = PlaybackWindowAnchor.RESTART_READ_GATE_BYTES
        assertEquals(0L, PlaybackWindowAnchor.byteAfterRestartGate(200L * 1024 * 1024, gate))
        assertEquals(64L * 1024, PlaybackWindowAnchor.byteAfterRestartGate(64L * 1024, gate))
        assertEquals(200L * 1024 * 1024, PlaybackWindowAnchor.byteAfterRestartGate(200L * 1024 * 1024, -1L))
    }

    private fun exit(
        url: String,
        magnet: String,
        positionMs: Long,
        playbackByte: Long?,
    ) = PlaybackExitSnapshot(
        positionMs = positionMs,
        magnetUri = magnet,
        releaseUrl = url,
        durationMs = null,
        displayTitle = "Начало",
        cleanTitle = null,
        year = 2010,
        posterUrl = null,
        sizeBytes = null,
        member = null,
        membersJson = null,
        playbackByte = playbackByte,
    )

    @Test
    fun diskReserveUsesActualVbrRangeAfterRetry() {

        val size = 16_535_151_540L
        val actual = 1_292_501_893L
        val window = 1_280_311_296L
        val estimate = PlaybackByteOffset.byteAtPlayerTime(497_274L, 6_070_112L, size)
        assertEquals(true, estimate - actual > PlaybackTuning.STREAM_KEEP_BEHIND_BYTES)
        assertEquals(actual, PlaybackWindowAnchor.reserveFrom(actual, window, size))
        assertEquals(window, PlaybackWindowAnchor.reserveFrom(0L, window, size))
        assertEquals(size, PlaybackWindowAnchor.reserveFrom(size + 1L, window, size))
    }
}
