package org.tvtorrentplayer.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TorrentFileSelectorTest {

    @Test
    fun dvdProgramStreamIsAVideoTheTvCanOpen() {
        assertTrue(TorrentFileSelector.isVideoPath("VIDEO_TS/VTS_01_1.VOB"))
        assertTrue(TorrentFileSelector.isVideoPath("Battleship.mpg"))
        assertTrue(TorrentFileSelector.isVideoPath("Battleship.mpeg"))
    }

    @Test
    fun discImageAndSampleAreNotSelectedAsTheMovie() {
        assertFalse(TorrentFileSelector.isVideoPath("Battleship.iso"))
        assertTrue(TorrentFileSelector.isSamplePath("VIDEO_TS/sample/VTS_01_1.VOB"))
    }

    @Test
    fun matroskaRemainsPlayable() {
        assertTrue(TorrentFileSelector.isVideoPath("Battleship.mkv"))
    }

    @Test
    fun playableListSkipsSamplePaths() {
        val files = listOf(
            file(0, "Show/Sample/Show.S01E01.mkv", 50),
            file(1, "Show/Show.S01E02.sample.mkv", 40),
            file(2, "Show/Show.S01E02.mkv", 10),
            file(3, "Show/Show.S01E01.mkv", 20),
        )
        assertEquals(
            listOf(
                file(3, "Show/Show.S01E01.mkv", 20),
                file(2, "Show/Show.S01E02.mkv", 10),
            ),
            TorrentFileSelector.listPlayableVideos(files),
        )
    }

    @Test
    fun playableListSkipsNonVideoFiles() {
        val files = listOf(
            file(0, "Show/readme.txt", 10),
            file(1, "Show/cover.jpg", 20),
            file(2, "Show/Battleship.iso", 9_000),
            file(3, "Show/subs.srt", 5),
            file(4, "Show/Show.S01E01.mp4", 100),
        )
        assertEquals(
            listOf(file(4, "Show/Show.S01E01.mp4", 100)),
            TorrentFileSelector.listPlayableVideos(files),
        )
    }

    @Test
    fun playableListOrdersS01E01BeforeS01E02() {
        val files = listOf(
            file(0, "pack/a.S01E10.mkv", 10),
            file(1, "pack/c.s01e01.mkv", 11),
            file(2, "pack/b.S01E02.mkv", 12),
            file(3, "pack/d.S02E01.mkv", 13),
        )
        assertEquals(
            listOf(
                file(1, "pack/c.s01e01.mkv", 11),
                file(2, "pack/b.S01E02.mkv", 12),
                file(0, "pack/a.S01E10.mkv", 10),
                file(3, "pack/d.S02E01.mkv", 13),
            ),
            TorrentFileSelector.listPlayableVideos(files),
        )
    }

    @Test
    fun playableListPutsUnnumberedFilesAfterNumberedOnes() {
        val files = listOf(
            file(0, "pack/a.Interview.mkv", 50),
            file(1, "pack/m.Movie.2020.1080p.5.1.mkv", 800),
            file(2, "pack/z.S01E02.mkv", 90),
            file(3, "pack/y.S01E01.mkv", 80),
            file(4, "pack/S01E03/feature.mkv", 70),
        )
        assertEquals(
            listOf(
                file(3, "pack/y.S01E01.mkv", 80),
                file(2, "pack/z.S01E02.mkv", 90),
                file(4, "pack/S01E03/feature.mkv", 70),
                file(0, "pack/a.Interview.mkv", 50),
                file(1, "pack/m.Movie.2020.1080p.5.1.mkv", 800),
            ),
            TorrentFileSelector.listPlayableVideos(files),
        )
    }

    @Test
    fun playableListOrdersE02And1x02AndBareNumbersWithThePath() {
        val files = listOf(
            file(0, "pack/z.e02.mkv", 1),
            file(1, "pack/m.1X02.mkv", 1),
            file(2, "pack/a.S01E01.mkv", 1),
            file(3, "pack/d.04.mkv", 1),
            file(4, "pack/b.S01E02.mkv", 1),
        )
        assertEquals(
            listOf(
                file(2, "pack/a.S01E01.mkv", 1),
                file(4, "pack/b.S01E02.mkv", 1),
                file(1, "pack/m.1X02.mkv", 1),
                file(0, "pack/z.e02.mkv", 1),
                file(3, "pack/d.04.mkv", 1),
            ),
            TorrentFileSelector.listPlayableVideos(files),
        )
    }

    @Test
    fun selectLargestVideoReturnsTheBiggestVideoForTheSameInputs() {
        val files = listOf(
            file(0, "pack/sample/clip.mkv", 9_000),
            file(1, "pack/readme.txt", 8_000),
            file(2, "pack/b.S01E01.mkv", 300),
            file(3, "pack/a.S01E02.mkv", 900),
            file(4, "pack/c.Interview.mkv", 100),
        )
        assertEquals(
            file(3, "pack/a.S01E02.mkv", 900),
            TorrentFileSelector.selectLargestVideo(files),
        )
        assertEquals(
            listOf(
                file(2, "pack/b.S01E01.mkv", 300),
                file(3, "pack/a.S01E02.mkv", 900),
                file(4, "pack/c.Interview.mkv", 100),
            ),
            TorrentFileSelector.listPlayableVideos(files),
        )
        val tied = listOf(
            file(0, "pack/first.mkv", 500),
            file(1, "pack/second.mkv", 500),
        )
        assertEquals(file(0, "pack/first.mkv", 500), TorrentFileSelector.selectLargestVideo(tied))
        assertNull(
            TorrentFileSelector.selectLargestVideo(
                listOf(file(0, "pack/sample/only.mkv", 10), file(1, "pack/readme.txt", 10)),
            ),
        )
    }

    private fun file(index: Int, path: String, size: Long) = SelectedTorrentFile(index, path, size)
}
