package org.tvtorrentplayer.tv.searchparse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchParseSurveyTest {

    @Test
    fun bracketYearWinsOverANumberInsideTheTitle() {
        val kubrick = parse("2001 год: Космическая одиссея / 2001: A Space Odyssey [1968, BDRip]")
        assertEquals(1968, kubrick.year)
        assertTrue(kubrick.filmKey.endsWith("|1968"))
        assertFalse(kubrick.filmKey.endsWith("|2001"))

        val blade = parse("Бегущий по лезвию 2049 / Blade Runner 2049 [2017, BDRip]")
        assertEquals(2017, blade.year)
        assertTrue(blade.filmKey.endsWith("|2017"))
    }

    @Test
    fun aYearRangeIsNotSeasonOne() {
        val pack = parse("Игра престолов / Game of Thrones / Сезон: 1-8 [2011-2019, BDRip]")
        assertNull(pack.season)
        assertNull(pack.year)
        assertEquals("игра престолов|S01-S08", pack.filmKey)

        val season = parse("Игра престолов / Game of Thrones / Сезон: 3 [2013, BDRip]")
        assertEquals(3, season.season)
        assertEquals(2013, season.year)
        assertEquals("игра престолов|2013|S03", season.filmKey)

        val mission = parse("Миссия невыполнима / Mission: Impossible / Сезон 1-4 [1966]")
        assertNull(mission.season)
        assertTrue(mission.filmKey.endsWith("|S01-S04"))
        assertFalse(mission.filmKey.endsWith("|S01"))
    }

    @Test
    fun stereoMarkIsAnEdition() {
        val flat = parse("Холодное сердце / Frozen [2013]")
        val latin = parse("Холодное сердце 3D / Frozen 3D [2013]")
        val cyr = parse("Холодное сердце в 3Д / Frozen 3D [2013]")
        assertEquals(flat.filmKey, latin.filmKey)
        assertEquals(flat.filmKey, cyr.filmKey)

        val jaws3 = parse("Челюсти 3 / Jaws 3 [1983]")
        val jaws3d = parse("Челюсти 3 в 3Д / Jaws 3D [1983]")
        assertEquals(jaws3.filmKey, jaws3d.filmKey)
        val glued = parse("Челюсти 3Д / Jaws 3D [1983]")
        assertEquals("челюсти|1983", glued.filmKey)
        assertFalse(glued.filmKey.contains("челюсти 3|"))
    }

    @Test
    fun partTokensFoldOnlyWhenTheyAreThePartNumber() {
        val rocky2 = parse("Рокки 2 / Rocky 2 [1979]")
        val rockyII = parse("Рокки II / Rocky II [1979]")
        assertEquals(rocky2.filmKey, rockyII.filmKey)

        val die4 = parse("Крепкий орешек 4 / Live Free or Die Hard [2007]")
        val die40 = parse("Крепкий орешек 4.0 / Live Free or Die Hard [2007]")
        assertEquals(die4.filmKey, die40.filmKey)

        val dune = parse("Дюна: Часть вторая / Dune: Part Two [2024]")
        assertTrue(dune.filmKey.startsWith("дюна часть 2|"))
    }

    @Test
    fun slashInsideBracketsOrAFractionIsNotASecondTitle() {
        val come = parse("Иди и смотри (Элем Климов) [1985, Драма/Великая Отечественная война]")
        assertEquals("иди и смотри|1985", come.filmKey)

        val solaris = parse("Солярис / Solaris (Андрей Тарковский) [1972, DVDRip / TVRip]")
        assertEquals("солярис|1972", solaris.filmKey)

        val eight = parse("8 1/2 (восемь с половиной) женщин / Eight and a Half Women [1999]")
        assertFalse(eight.filmKey.startsWith("8 1|"))
        assertTrue(eight.filmKey.contains("женщин"))
    }

    @Test
    fun aMultiFilmLineDoesNotSitOnTheFirstYear() {
        val pack = parse(
            "Чужой против Хищника / AVP / Чужие против Хищника: Реквием / AVPR [2004, 2007]",
        )
        assertEquals("чужой против хищника|2004+2007", pack.filmKey)
    }

    @Test
    fun ordinaryEditionAndShortNameStayAsTheyWere() {
        val casa = parse("Касабланка / Casablanca (Майкл Кёртиц) [1942, BDRip]")
        assertEquals("касабланка|1942", casa.filmKey)
        val yo = parse("Зелёная миля / The Green Mile [1999]")
        assertEquals("зеленая миля|1999", yo.filmKey)
        val her = parse("Она / Her [2013]")
        assertEquals("она|2013", her.filmKey)
        val bare = parse("Она / Her")
        assertTrue(bare.filmKey.startsWith("ungrouped:"))
        val episodes = parse("Миссия невыполнима / Mission: Impossible, 104 серии [1966]")
        assertNull(episodes.episode)
    }

    private fun parse(title: String) =
        SearchParseAlgo.parseRow(title, "https://rutracker.org/forum/viewtopic.php?t=1")
}
