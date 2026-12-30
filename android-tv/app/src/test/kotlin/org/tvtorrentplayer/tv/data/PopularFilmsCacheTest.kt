package org.tvtorrentplayer.tv.data

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsFreshness

class PopularFilmsCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val tile = SearchTile(
        id = "film", displayTitle = "Film", year = 2017, posterUrl = null, seeders = 30, leechers = 1,
        risky = false, audioLanguagesUnknown = true, unsupportedCodec = false,
        members = listOf(ReleaseMember("url", "Film", 100L, 30, 1, listOf("1080p"), null, null)),
    )
    private var time = 50_000L
    private val file get() = File(folder.root, "popular.list")
    private fun cache() = PopularFilmsCache(file) { time }

    @Test fun memoryAndDiskHitsUseNoNetworkAndPreserveAllMembers() = runBlocking {
        val first = cache()
        val shown = mutableListOf<List<SearchTile>>()
        first.load(2026, "en", { shown.add(it) }) { listOf(tile) }
        first.load(2026, "en", { shown.add(it) }) { error("memory miss") }
        cache().load(2026, "en", { shown.add(it) }) { error("disk miss") }
        assertEquals(List(3) { listOf(tile) }, shown)
    }

    @Test fun refreshShowsStaleFirstAndAnEmptyRefreshNeverErasesIt() = runBlocking {
        cache().load(2026, "en", {}) { listOf(tile) }
        time += NewFilmsFreshness.LISTING_MS
        val events = mutableListOf<String>()
        cache().load(2026, "en", { events += it.single().id }) { events += "offline"; emptyList() }
        cache().load(2026, "en", { events += it.single().id }) {
            events += "refresh"
            listOf(tile.copy(id = "new"))
        }
        cache().load(2026, "en", { events += it.single().id }) { error("unexpected refresh") }
        assertEquals(listOf("film", "offline", "film", "refresh", "new", "new"), events)
    }

    @Test fun otherSettingsAndMalformedDataCannotLeakAnOldRow() = runBlocking {
        cache().load(2026, "en", {}) { listOf(tile) }
        cache().load(2026, "ru", { error("wrong preferences") }) { emptyList() }
        file.writeText("ru\n90\n{")
        cache().load(2026, "ru", { error("bad row") }) { emptyList() }
        assertEquals("ru\n90\n{", file.readText())
    }

    @Test fun openingTwiceSimultaneouslyDoesNotFetchTwoListings() = runBlocking {
        val source = cache()
        val calls = AtomicInteger()
        val shown = AtomicInteger()
        List(5) {
            async {
                source.load(2026, "en", { shown.incrementAndGet() }) {
                    calls.incrementAndGet()
                    delay(40)
                    listOf(tile)
                }
            }
        }.awaitAll()
        assertEquals(1, calls.get())
        assertEquals(5, shown.get())
    }
}
