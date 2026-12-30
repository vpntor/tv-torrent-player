package org.tvtorrentplayer.tv.data.bookmarks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.search.ReleaseMember
import java.io.File

class BookmarkStoreTest {

    @Test
    fun theSameFilmIsOneBookmark() {
        val first = member("https://rutracker.org/forum/viewtopic.php?t=1", "матрица|1999")
        val again = member("https://rutracker.org/forum/viewtopic.php?t=2", "матрица|1999")
        assertEquals(
            BookmarkIds.of(listOf(first), "Матрица", 1999),
            BookmarkIds.of(listOf(again), "Матрица", 1999),
        )
    }

    @Test
    fun savingTwiceKeepsOneRowAndRemovingClearsIt() {
        val dir = File.createTempFile("bookmarks", "").apply {
            delete()
            mkdirs()
        }
        val repo = BookmarkRepository(BookmarkStore(File(dir, "bookmarks.json")))
        val film = member("https://rutracker.org/forum/viewtopic.php?t=10", "odyssey|2026")
        repo.save(listOf(film), "Одиссея", 2026, null, 0)
        repo.save(listOf(film), "Одиссея", 2026, "https://img", 0)
        assertEquals(1, repo.items.value.size)
        assertEquals("https://img", repo.items.value.first().posterUrl)
        assertTrue(repo.isSaved(repo.items.value.first().id))
        repo.remove(repo.items.value.first().id)
        assertTrue(repo.items.value.isEmpty())
        assertFalse(repo.isSaved("odyssey|2026"))
        val reopened = BookmarkRepository(BookmarkStore(File(dir, "bookmarks.json")))
        assertTrue(reopened.items.value.isEmpty())
    }

    @Test
    fun newestStaysFirst() {
        val dir = File.createTempFile("bookmarks-order", "").apply {
            delete()
            mkdirs()
        }
        val repo = BookmarkRepository(BookmarkStore(File(dir, "bookmarks.json")))
        repo.save(listOf(member("https://example/a", "a|2026")), "A", 2026, null, 0)
        Thread.sleep(5)
        repo.save(listOf(member("https://example/b", "b|2026")), "B", 2026, null, 0)
        assertEquals(listOf("B", "A"), repo.items.value.map { it.displayTitle })
    }

    private fun member(url: String, key: String) = ReleaseMember(
        url = url,
        titleRaw = key,
        sizeBytes = 1L,
        seeders = 3,
        leechers = 1,
        qualityTags = emptyList(),
        record = null,
        normalizeError = null,
        filmKey = key,
    )
}
