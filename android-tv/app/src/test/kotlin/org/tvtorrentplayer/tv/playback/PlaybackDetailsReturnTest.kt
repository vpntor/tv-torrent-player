package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackDetailsReturnTest {

    @Test
    fun finishWhenThatTitleIsAlreadyUnderThePlayer() {
        assertEquals(
            PlaybackDetailsReturn.Step.Finish,
            PlaybackDetailsReturn.step(sameTitleAlreadyShowing = true, canOpenTitle = true),
        )
        assertEquals(
            PlaybackDetailsReturn.Step.Finish,
            PlaybackDetailsReturn.step(sameTitleAlreadyShowing = true, canOpenTitle = false),
        )
    }

    @Test
    fun openTheTitleWhenDetailsIsNotAlreadyShowing() {
        assertEquals(
            PlaybackDetailsReturn.Step.OpenTitle,
            PlaybackDetailsReturn.step(sameTitleAlreadyShowing = false, canOpenTitle = true),
        )
    }

    @Test
    fun finishWhenTheTitleCannotBeOpened() {
        assertEquals(
            PlaybackDetailsReturn.Step.FinishWithoutDetails,
            PlaybackDetailsReturn.step(sameTitleAlreadyShowing = false, canOpenTitle = false),
        )
    }
}
