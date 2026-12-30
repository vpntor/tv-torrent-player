package org.tvtorrentplayer.tv.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.search.SeriesEpisode
import org.tvtorrentplayer.tv.search.SeriesSeason
import java.io.File

class EpisodeListStoreTest {

    @Test
    fun aParsedListRoundTripsWithoutASecondTorrentFile() {
        val root = File.createTempFile("series-meta", "").apply {
            delete()
            mkdirs()
        }
        val store = EpisodeListStore(root)
        val seasons = listOf(
            SeriesSeason(
                season = 1,
                episodes = listOf(
                    SeriesEpisode(1, 6, null, 12, "HIMYM/S01E06.mkv", 700_000_000L),
                ),
            ),
            SeriesSeason(
                season = null,
                episodes = listOf(
                    SeriesEpisode(null, null, null, 40, "HIMYM/Extras/Interview.mkv", 80_000_000L),
                ),
            ),
        )
        store.write("https://rutracker.org/forum/viewtopic.php?t=6596261", "abc", "magnet:?xt=urn:btih:abc", seasons)
        val again = EpisodeListStore(root).read("https://rutracker.org/forum/viewtopic.php?t=6596261")
        assertEquals("abc", again?.infoHash)
        assertEquals("magnet:?xt=urn:btih:abc", again?.magnet)
        assertEquals(seasons, again?.seasons)
        val names = root.walkTopDown().filter { it.isFile }.map { it.name }.toList()
        assertTrue(names.all { it.endsWith(".json") })
        assertTrue(names.none { it.endsWith(".torrent") })
    }

    @Test
    fun aBrokenFileIsNotAList() {
        val root = File.createTempFile("series-meta-bad", "").apply {
            delete()
            mkdirs()
        }
        val store = EpisodeListStore(root)
        store.write("https://example/t=1", "abc", "magnet:?xt=urn:btih:abc", listOf(oneEpisode()))
        val file = File(root, "lists").listFiles()?.single { it.extension == "json" }
        file?.writeText("{")
        assertNull(EpisodeListStore(root).read("https://example/t=1"))
    }

    private fun oneEpisode() = SeriesSeason(
        season = 1,
        episodes = listOf(SeriesEpisode(1, 1, null, 0, "Show/S01E01.mkv", 1L)),
    )
}
