package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeListFocusTest {
    @Test
    fun downFromAboveTheListFocusesPlayOfEpisodeZero() {
        val next = EpisodeListFocus.after(
            EpisodeListFocus.above(),
            episodeCount = 4,
            playAgain = false,
            key = EpisodeListFocus.Key.Down,
        )
        assertEquals(EpisodeListFocus.Place(0, EpisodeListFocus.Column.Play), next)
    }

    @Test
    fun downFromPlayFocusesPlayOfTheNextEpisode() {
        val next = EpisodeListFocus.after(
            EpisodeListFocus.Place(1, EpisodeListFocus.Column.Play),
            episodeCount = 4,
            playAgain = true,
            key = EpisodeListFocus.Key.Down,
        )
        assertEquals(EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play), next)
    }

    @Test
    fun downAndUpFromDeleteStayOnThePlayColumn() {
        assertEquals(
            EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play),
            EpisodeListFocus.after(
                EpisodeListFocus.Place(1, EpisodeListFocus.Column.Delete),
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Down,
            ),
        )
        assertEquals(
            EpisodeListFocus.Place(0, EpisodeListFocus.Column.Play),
            EpisodeListFocus.after(
                EpisodeListFocus.Place(1, EpisodeListFocus.Column.Delete),
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Up,
            ),
        )
    }

    @Test
    fun rightFromPlayFocusesPlayAgainThenDelete() {
        val play = EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play)
        val again = EpisodeListFocus.after(
            play,
            episodeCount = 4,
            playAgain = true,
            key = EpisodeListFocus.Key.Right,
        )
        assertEquals(EpisodeListFocus.Column.PlayAgain, again?.column)
        assertEquals(2, again?.episodeIndex)
        val afterAgain = EpisodeListFocus.after(
            again!!,
            episodeCount = 4,
            playAgain = true,
            key = EpisodeListFocus.Key.Right,
        )
        val delete = if (afterAgain?.column == EpisodeListFocus.Column.Delete) {
            afterAgain
        } else {
            EpisodeListFocus.after(
                afterAgain!!,
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Right,
            )
        }
        assertEquals(EpisodeListFocus.Column.Delete, delete?.column)
        assertEquals(2, delete?.episodeIndex)
    }

    @Test
    fun rightFromPlayWithoutPlayAgainStillReachesDelete() {
        val play = EpisodeListFocus.Place(0, EpisodeListFocus.Column.Play)
        val download = EpisodeListFocus.after(
            play,
            episodeCount = 2,
            playAgain = false,
            key = EpisodeListFocus.Key.Right,
        )
        assertEquals(EpisodeListFocus.Column.Download, download?.column)
        val delete = EpisodeListFocus.after(
            download!!,
            episodeCount = 2,
            playAgain = false,
            key = EpisodeListFocus.Key.Right,
        )
        assertEquals(EpisodeListFocus.Place(0, EpisodeListFocus.Column.Delete), delete)
        assertEquals(
            EpisodeListFocus.Place(0, EpisodeListFocus.Column.Play),
            EpisodeListFocus.after(delete!!, episodeCount = 2, playAgain = false, key = EpisodeListFocus.Key.Left),
        )
    }

    @Test
    fun leftFromPlayAgainAndDeleteReturnsToPlay() {
        assertEquals(
            EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play),
            EpisodeListFocus.after(
                EpisodeListFocus.Place(2, EpisodeListFocus.Column.PlayAgain),
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Left,
            ),
        )
        assertEquals(
            EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play),
            EpisodeListFocus.after(
                EpisodeListFocus.Place(2, EpisodeListFocus.Column.Delete),
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Left,
            ),
        )
        assertNull(
            EpisodeListFocus.after(
                EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play),
                episodeCount = 4,
                playAgain = true,
                key = EpisodeListFocus.Key.Left,
            ),
        )
    }

    @Test
    fun upFromPlaySkipsASeasonDownloadSittingAboveThatEpisode() {
        val up = EpisodeListFocus.after(
            EpisodeListFocus.Place(3, EpisodeListFocus.Column.Play),
            episodeCount = 6,
            playAgain = false,
            key = EpisodeListFocus.Key.Up,
            seasonDownloadAbove = true,
        )
        assertEquals(EpisodeListFocus.Place(2, EpisodeListFocus.Column.Play), up)
    }

    @Test
    fun progressLineDoesNotChangeMeasuredRowHeight() {
        val shown = EpisodeRowMeasure.rowHeightDp(progressLineShown = true)
        val hidden = EpisodeRowMeasure.rowHeightDp(progressLineShown = false)
        assertEquals(shown, hidden)
        assertTrue(EpisodeRowMeasure.reservesProgressSlot(lineShown = true))
        assertTrue(EpisodeRowMeasure.reservesProgressSlot(lineShown = false))
        assertEquals(
            EpisodeRowMeasure.PLAY_PADDING_DP * 2 +
                EpisodeRowMeasure.TITLE_MIN_DP +
                EpisodeRowMeasure.progressSlotDp(),
            hidden,
        )
    }
}
