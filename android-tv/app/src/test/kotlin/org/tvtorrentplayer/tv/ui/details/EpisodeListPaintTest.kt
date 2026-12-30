package org.tvtorrentplayer.tv.ui.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesSeason
import org.tvtorrentplayer.tv.series.WatchPoint

class EpisodeListPaintTest {

    @Test
    fun historyFocusesTheLastUnfinishedEpisodeByFileIndex() {
        val seasons = listOf(season(1, 4), season(2, 9))
        val progress = mapOf(9 to WatchPoint(21_000, 120_000, updatedAtMs = 100))
        assertEquals(9, EpisodeListPaint.continueFileIndex(seasons, progress))
        assertNull(EpisodeListPaint.continueFileIndex(emptyList(), progress))
    }

    @Test
    fun historyFocusesTheNextEpisodeAfterWatchingThePreviousOne() {
        val seasons = listOf(season(1, 4), season(2, 9))
        val progress = mapOf(4 to WatchPoint(119_000, 120_000, updatedAtMs = 100))
        assertEquals(9, EpisodeListPaint.continueFileIndex(seasons, progress))
        assertEquals(4, EpisodeListPaint.continueFileIndex(seasons, emptyMap()))
    }

    @Test
    fun aSavedListIsShownImmediatelyAndStillRechecked() {
        val open = EpisodeListPaint.onOpen(hasSavedList = true)
        assertEquals(EpisodeListPaint.Surface.List, open.surface)
        assertTrue(open.refreshInBackground)
    }

    @Test
    fun anEqualRefreshDoesNotReplace() {
        val saved = listOf(season(1, fileIndex = 4))
        val fresh = listOf(season(1, fileIndex = 4))
        assertTrue(EpisodeListPaint.sameSeasons(saved, fresh))
        assertEquals(
            EpisodeListPaint.Refresh.Keep,
            EpisodeListPaint.afterRefresh(
                hasSavedList = true,
                failed = false,
                sameList = EpisodeListPaint.sameSeasons(saved, fresh),
            ),
        )
    }

    @Test
    fun aDifferentRefreshReplacesAndKeepsTheEpisodeThatRemains() {
        val saved = listOf(season(1, fileIndex = 4))
        val fresh = listOf(season(1, fileIndex = 4), season(2, fileIndex = 9))
        assertFalse(EpisodeListPaint.sameSeasons(saved, fresh))
        assertEquals(
            EpisodeListPaint.Refresh.Replace,
            EpisodeListPaint.afterRefresh(hasSavedList = true, failed = false, sameList = false),
        )
        assertEquals(4, EpisodeListPaint.keptFileIndex(4, setOf(4, 9)))
        assertNull(EpisodeListPaint.keptFileIndex(7, setOf(4, 9)))
    }

    @Test
    fun aFailedRefreshKeepsTheSavedList() {
        assertEquals(
            EpisodeListPaint.Refresh.Keep,
            EpisodeListPaint.afterRefresh(hasSavedList = true, failed = true, sameList = false),
        )
    }

    @Test
    fun aSeriesNeverOpenedStillLoadsOnce() {
        val open = EpisodeListPaint.onOpen(hasSavedList = false)
        assertEquals(EpisodeListPaint.Surface.Loading, open.surface)
        assertTrue(open.refreshInBackground)
        assertEquals(
            EpisodeListPaint.Refresh.Replace,
            EpisodeListPaint.afterRefresh(hasSavedList = false, failed = false, sameList = false),
        )
        assertEquals(
            EpisodeListPaint.Refresh.Failed,
            EpisodeListPaint.afterRefresh(hasSavedList = false, failed = true, sameList = false),
        )
    }

    private fun season(number: Int, fileIndex: Int) = SeriesSeason(
        season = number,
        episodes = listOf(
            SeriesEpisode(
                season = number,
                episode = 1,
                episodeEnd = null,
                fileIndex = fileIndex,
                path = "Show/S0${number}E01.mkv",
                sizeBytes = 10L,
            ),
        ),
    )
}
