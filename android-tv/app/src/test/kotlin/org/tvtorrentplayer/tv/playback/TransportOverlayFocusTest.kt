package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportOverlayFocusTest {

    @Test
    fun overlayShowAndScrubKeepTheTimeline() {
        assertEquals(TransportOverlayFocus.Target.Timeline, TransportOverlayFocus.defaultTarget())
        assertEquals(
            TransportOverlayFocus.Vertical.ToTimeline,
            TransportOverlayFocus.onVertical(
                up = false,
                detailsFocused = true,
                transportVisible = true,
                scrubbing = true,
            ),
        )
        assertEquals(
            TransportOverlayFocus.Vertical.ToTimeline,
            TransportOverlayFocus.onVertical(
                up = true,
                detailsFocused = false,
                transportVisible = true,
                scrubbing = true,
            ),
        )
    }

    @Test
    fun okAfterScrubDoesNotOpenDetailsEvenIfThatButtonHasFocus() {
        assertFalse(
            TransportOverlayFocus.okOpensDetails(
                detailsFocused = true,
                armedByDown = true,
                scrubbing = true,
            ),
        )
        assertFalse(TransportOverlayFocus.keepDetailsFocus(armedByDown = true, scrubbing = true))
        assertFalse(TransportOverlayFocus.mediaKeyOpensDetails())
    }

    @Test
    fun stolenFocusDoesNotMakeOkOpenDetails() {
        assertFalse(
            TransportOverlayFocus.okOpensDetails(
                detailsFocused = true,
                armedByDown = false,
                scrubbing = false,
            ),
        )
        assertFalse(TransportOverlayFocus.keepDetailsFocus(armedByDown = false, scrubbing = false))
    }

    @Test
    fun downFromTheTimelineReachesDetailsAndOkThereOpensIt() {
        assertEquals(
            TransportOverlayFocus.Vertical.ToDetails,
            TransportOverlayFocus.onVertical(
                up = false,
                detailsFocused = false,
                transportVisible = true,
                scrubbing = false,
            ),
        )
        assertTrue(
            TransportOverlayFocus.okOpensDetails(
                detailsFocused = true,
                armedByDown = true,
                scrubbing = false,
            ),
        )
        assertTrue(TransportOverlayFocus.keepDetailsFocus(armedByDown = true, scrubbing = false))
    }

    @Test
    fun upFromDetailsReturnsToTheTimeline() {
        assertEquals(
            TransportOverlayFocus.Vertical.ToTimeline,
            TransportOverlayFocus.onVertical(
                up = true,
                detailsFocused = true,
                transportVisible = true,
                scrubbing = false,
            ),
        )
        assertEquals(
            TransportOverlayFocus.Vertical.ToTracks,
            TransportOverlayFocus.onVertical(
                up = true,
                detailsFocused = false,
                transportVisible = true,
                scrubbing = false,
            ),
        )
        assertEquals(
            TransportOverlayFocus.Vertical.ToTracks,
            TransportOverlayFocus.onVertical(
                up = false,
                detailsFocused = true,
                transportVisible = true,
                scrubbing = false,
            ),
        )
        assertEquals(
            TransportOverlayFocus.Vertical.ToTracks,
            TransportOverlayFocus.onVertical(
                up = false,
                detailsFocused = false,
                transportVisible = false,
                scrubbing = false,
            ),
        )
    }
}
