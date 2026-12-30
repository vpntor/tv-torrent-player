package org.tvtorrentplayer.tv.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.playback.SelectedTorrentFile

class SeriesPackParserTest {

    @Test
    fun seasonPack_groupsRuTrackerNamesAndDropsSidecars() {
        val files = listOf(
            file(0, "Игра престолов/Game of Thrones/Сезон 1/Game.of.Thrones.s01e02.1080p.LostFilm.mkv", 1_400_000_000),
            file(1, "Игра престолов/Game of Thrones/Сезон 1/Game.of.Thrones.S01E01.1080p.LostFilm.mkv", 1_200_000_000),
            file(2, "Игра престолов/Game of Thrones/Сезон 1/Game.of.Thrones.S01E10.1080p.LostFilm.mkv", 900_000_000),
            file(3, "Игра престолов/Game of Thrones/Сезон 1/subs/episode.srt", 40_000),
            file(4, "Игра престолов/Game of Thrones/cover.jpg", 200_000),
            file(5, "Игра престолов/Game of Thrones/Сезон 1/Sample/sample.mkv", 30_000_000),
            file(6, "Игра престолов/Game of Thrones/info.nfo", 2_000),
        )
        val seasons = SeriesPackParser.parse(files)
        assertEquals(listOf(1), seasons.map { it.season })
        assertEquals(
            listOf(1 to null, 2 to null, 10 to null),
            seasons[0].episodes.map { it.episode to it.episodeEnd },
        )
        assertEquals(listOf(1, 0, 2), seasons[0].episodes.map { it.fileIndex })
        assertEquals(1_200_000_000L, seasons[0].episodes[0].sizeBytes)
    }

    @Test
    fun multiSeasonDump_splitsBySeasonAndKeepsTheFileSeason() {
        val files = listOf(
            file(4, "Во все тяжкие/Season 02/Breaking.Bad.S02E03.WEB-DL.mkv", 800_000_000),
            file(2, "Во все тяжкие/Season 01/Breaking.Bad.S01E01.WEB-DL.mkv", 700_000_000),
            file(7, "Во все тяжкие/Сезон 05/Во.все.тяжкие.Серия.16.mkv", 750_000_000),
            file(9, "Во все тяжкие/Season 01/Breaking.Bad.S02E01.mkv", 760_000_000),
        )
        val seasons = SeriesPackParser.parse(files)
        assertEquals(listOf(1, 2, 5), seasons.map { it.season })
        assertEquals(listOf(2), seasons[0].episodes.map { it.fileIndex })
        assertEquals(1, seasons[0].episodes[0].episode)
        val seasonTwo = seasons[1].episodes
        assertEquals(listOf(1, 3), seasonTwo.map { it.episode })
        assertEquals(listOf(9, 4), seasonTwo.map { it.fileIndex })
        assertTrue(seasonTwo.all { it.season == 2 })
        assertEquals(16, seasons[2].episodes.single().episode)
    }

    @Test
    fun rangeFile_isOneRow() {
        val seasons = SeriesPackParser.parse(
            listOf(
                file(3, "Шерлок/Сезон 4/Шерлок.Серии.1-3.mkv", 4_000_000_000),
                file(8, "Show/Show.S01E01-E05.1080p.mkv", 9_000_000_000),
                file(1, "Show/Season 02/episodes.2-4.mkv", 2_000_000_000),
                file(6, "Show/Show.1x03.mkv", 1_000_000_000),
            ),
        )
        assertEquals(listOf(1, 2, 4), seasons.map { it.season })
        val seasonOne = seasons[0].episodes
        assertEquals(listOf(1, 3), seasonOne.map { it.episode })
        assertEquals(5, seasonOne[0].episodeEnd)
        assertEquals(8, seasonOne[0].fileIndex)
        assertEquals(null, seasonOne[1].episodeEnd)
        assertEquals(6, seasonOne[1].fileIndex)
        val byFolder = seasons.single { it.season == 2 }.episodes.single()
        assertEquals(2, byFolder.episode)
        assertEquals(4, byFolder.episodeEnd)
        val sherlock = seasons.single { it.season == 4 }.episodes.single()
        assertEquals(1, sherlock.episode)
        assertEquals(3, sherlock.episodeEnd)
    }

    @Test
    fun extras_keepUnmarkedVideosAndDropSamples() {
        val seasons = SeriesPackParser.parse(
            listOf(
                file(1, "Show/Show.S01E01.mkv", 500_000_000),
                file(2, "Show/Extras/Interview.mkv", 200_000_000),
                file(3, "Show/Featurette/Making.of.mkv", 180_000_000),
                file(4, "Show/Show.S01E01.sample.mkv", 15_000_000),
                file(5, "Show/Season 01/Episode 02.mkv", 510_000_000),
            ),
        )
        assertEquals(listOf(1, null), seasons.map { it.season })
        assertEquals(listOf(1, 2), seasons[0].episodes.map { it.episode })
        val extras = seasons[1].episodes
        assertEquals(listOf(2, 3), extras.map { it.fileIndex })
        assertTrue(extras.all { it.season == null && it.episode == null })
        assertTrue(extras.none { it.path.contains("sample") })
    }

    @Test
    fun singleMovie_returnsNoSeasons() {
        assertEquals(
            emptyList<SeriesSeason>(),
            SeriesPackParser.parse(
                listOf(
                    file(0, "Battleship.2012.1080p.BluRay.DTS.5.1.mkv", 17_000_000_000),
                    file(1, "Battleship.nfo", 3_000),
                    file(2, "poster.jpg", 400_000),
                    file(3, "subs/english.srt", 80_000),
                ),
            ),
        )
        assertEquals(
            emptyList<SeriesSeason>(),
            SeriesPackParser.parse(listOf(file(0, "Movie.2014.1920x1080.1280x720.mkv", 8_000_000_000))),
        )
        assertEquals(
            emptyList<SeriesSeason>(),
            SeriesPackParser.parse(listOf(file(0, "Season 01/Battleship.2012.mkv", 4_000_000_000))),
        )
    }

    @Test
    fun seasonFolderWithoutEpisodeNumbers_staysInThatSeason() {
        val seasons = SeriesPackParser.parse(
            listOf(
                file(2, "Lost/Season.02/part.b.mkv", 100),
                file(1, "Lost/Season.02/part.a.mkv", 50),
                file(3, "Lost/S01/e02.mkv", 80),
            ),
        )
        assertEquals(listOf(1, 2), seasons.map { it.season })
        assertEquals(2, seasons[0].episodes.single().episode)
        assertEquals(listOf(1, 2), seasons[1].episodes.map { it.fileIndex })
        assertTrue(seasons[1].episodes.all { it.episode == null })
    }

    @Test
    fun fromSelected_copiesTheTorrentFileIndex() {
        val selected = SelectedTorrentFile(4, "Show/Show.S01E03.mkv", 42L)
        val pack = SeriesPackParser.fromSelected(selected)
        assertEquals(SeriesPackFile(4, "Show/Show.S01E03.mkv", 42L), pack)
        val seasons = SeriesPackParser.parse(listOf(pack))
        assertEquals(3, seasons.single().episodes.single().episode)
        assertEquals(4, seasons.single().episodes.single().fileIndex)
    }

    private fun file(index: Int, path: String, size: Long) = SeriesPackFile(index, path, size)
}
