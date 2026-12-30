package org.tvtorrentplayer.tv.data.bookmarks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.search.ReleaseMember

class BookmarkRepository(private val store: BookmarkStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val _items = MutableStateFlow(store.read().sortedByDescending { it.addedAtMs })
    val items: StateFlow<List<Bookmark>> = _items.asStateFlow()

    fun isSaved(id: String): Boolean = _items.value.any { it.id == id }

    fun save(
        members: List<ReleaseMember>,
        displayTitle: String,
        year: Int?,
        posterUrl: String?,
        selectedIndex: Int,
    ) {
        if (members.isEmpty()) return
        val id = BookmarkIds.of(members, displayTitle, year)
        val payload = json.encodeToString(ListSerializer(ReleaseMember.serializer()), members)
        synchronized(lock) {
            val existing = _items.value.firstOrNull { it.id == id }
            val saved = Bookmark(
                id = id,
                displayTitle = displayTitle.ifBlank { existing?.displayTitle.orEmpty() },
                year = year ?: existing?.year,
                posterUrl = posterUrl?.takeIf { it.isNotBlank() } ?: existing?.posterUrl,
                membersJson = payload,
                selectedIndex = selectedIndex.coerceAtLeast(0),
                addedAtMs = existing?.addedAtMs ?: System.currentTimeMillis(),
            )
            persist(_items.value.filter { it.id != id } + saved)
        }
    }

    fun remove(id: String) {
        synchronized(lock) {
            persist(_items.value.filter { it.id != id })
        }
    }

    fun membersOf(bookmark: Bookmark): List<ReleaseMember> {
        return try {
            json.decodeFromString(ListSerializer(ReleaseMember.serializer()), bookmark.membersJson)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persist(items: List<Bookmark>) {
        val sorted = items.sortedByDescending { it.addedAtMs }
        store.write(sorted)
        _items.value = sorted
    }
}
