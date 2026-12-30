package org.tvtorrentplayer.tv.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchCardTextTest {

    private val plainForumTitle =
        "Начало / Inception (Кристофер Нолан / Christopher Nolan) [2010, США, фантастика, BDRip 1080p] Dub + MVO + Original Eng + Sub Rus, Eng"

    @Test
    fun plainFilmKeepsTitleAndYear() {
        assertEquals(
            "Начало (2010)",
            SearchCardText.titleLine("Начало", 2010, plainForumTitle),
        )
    }

    @Test
    fun seriesPutsTheSeasonMarkFirst() {
        assertEquals(
            "S01 · Чернобыль (2019)",
            SearchCardText.titleLine(
                "Чернобыль",
                2019,
                "Чернобыль / Chernobyl (2019) S01 WEB-DL",
            ),
        )
    }

    @Test
    fun seriesRangePutsTheSeasonMarkFirst() {
        assertEquals(
            "S01-S02 · Чернобыль. Зона отчуждения (2014)",
            SearchCardText.titleLine(
                "Чернобыль. Зона отчуждения",
                2014,
                "Чернобыль. Зона отчуждения / Chernobyl / Сезон: 1-2 [2014, WEB-DL]",
            ),
        )
    }

    @Test
    fun missingYearOmitsTheParentheses() {
        assertEquals(
            "Начало",
            SearchCardText.titleLine("Начало", null, plainForumTitle),
        )
    }
}
