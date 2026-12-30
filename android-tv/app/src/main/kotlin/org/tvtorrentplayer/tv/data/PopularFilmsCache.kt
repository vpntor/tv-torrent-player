package org.tvtorrentplayer.tv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.search.NewFilmsResult
import org.tvtorrentplayer.tv.search.SearchTile
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsFreshness
import org.tvtorrentplayer.tv.ui.newfilms.NewFilmsList
import java.io.File
import java.io.IOException

internal class PopularFilmsCache(
    private val file: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val refresh = Mutex()
    @Volatile private var memory: Pair<String, NewFilmsResult.Ready>? = null

    suspend fun load(
        year: Int,
        signature: String,
        show: (List<SearchTile>) -> Unit,
        fetch: suspend () -> List<SearchTile>,
    ) {
        val cached = memory?.takeIf { it.first == signature }?.second
            ?: withContext(Dispatchers.IO) { read(year, signature) }
        if (cached != null) {
            if (memory == null) memory = signature to cached
            show(cached.tiles)
            if (fresh(cached)) return
        }
        val updated = refresh.withLock {
            memory?.takeIf { it.first == signature && fresh(it.second) }?.let { return@withLock it.second }
            val tiles = fetch()
            if (tiles.isEmpty()) return@withLock null
            val ready = NewFilmsResult.Ready(year, tiles, 0, now())
            memory = signature to ready
            withContext(Dispatchers.IO) { write(signature, ready) }
            ready
        }
        if (updated != null && updated.tiles != cached?.tiles) show(updated.tiles)
    }

    private fun fresh(page: NewFilmsResult.Ready): Boolean {
        val time = now()
        return page.fetchedAtMs <= time && !NewFilmsFreshness.needsNetwork(page.fetchedAtMs, time)
    }

    private fun read(year: Int, signature: String): NewFilmsResult.Ready? {
        if (!file.isFile) return null
        return try {
            file.bufferedReader().use { reader ->
                if (reader.readLine() != signature) return null
                val timestamp = reader.readLine()?.toLongOrNull() ?: return null
                NewFilmsList.decode(year, timestamp, reader.readText())
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun write(signature: String, ready: NewFilmsResult.Ready) {
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            temp.bufferedWriter().use { output ->
                output.appendLine(signature)
                output.appendLine(ready.fetchedAtMs.toString())
                output.write(NewFilmsList.encode(ready))
            }
            temp.renameTo(file)
        } catch (_: IOException) {

        } finally {
            temp.delete()
        }
    }
}
