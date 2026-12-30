package org.tvtorrentplayer.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingTitleTest {

    @Test
    fun seriesPutsTheSeasonMarkFirst() {
        assertEquals(
            "S01 · Чернобыль (2019)",
            ContinueWatchingTitle.line("Чернобыль / Chernobyl (2019) S01 WEB-DL"),
        )
    }

    @Test
    fun plainFilmStaysTheCouchTitle() {
        val raw =
            "Матрица / The Matrix (Ларри Вачовски / Larry Wachowski, Энди Вачовски / Andy Wachowski) R5 Dub + Sub Rus + Original Eng [1999, США, фантастика, боевик, DVD9]"
        assertEquals("Матрица (1999)", ContinueWatchingTitle.line(raw))
    }

    @Test
    fun blankTitleStaysBlank() {
        assertEquals("", ContinueWatchingTitle.line(""))
        assertEquals("", ContinueWatchingTitle.line("  "))
    }
}
