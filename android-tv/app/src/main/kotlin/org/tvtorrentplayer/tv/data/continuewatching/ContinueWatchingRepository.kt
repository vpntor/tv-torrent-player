package org.tvtorrentplayer.tv.data.continuewatching

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.tvtorrentplayer.tv.playback.PlaybackCheckpoint
import org.tvtorrentplayer.tv.playback.PlaybackTransport
import org.tvtorrentplayer.tv.ui.details.ReleaseDetailsModel
import java.util.Locale

class ContinueWatchingRepository(context: Context) {
    private val dao = ContinueWatchingDatabase.create(context).continueWatchingDao()

    val cards: Flow<List<ContinueWatchingCard>> = dao.observeAll().map { entries ->
        collapse(entries).map { toCard(it) }
    }.flowOn(Dispatchers.Default)

    suspend fun upsert(entry: ContinueWatchingEntry) {
        dao.upsert(entry)
    }

    suspend fun get(releaseUrl: String): ContinueWatchingEntry? = dao.get(releaseUrl)

    internal suspend fun firstCovers() = dao.firstCovers()

    suspend fun listAll(): List<ContinueWatchingEntry> = dao.listAll()

    suspend fun clearProgress(releaseUrl: String) {
        val current = dao.get(releaseUrl) ?: return
        dao.upsert(
            current.copy(
                position_ms = PlaybackCheckpoint.positionAfterRestart(),
                playback_byte = null,
            ),
        )
    }

    suspend fun updateMagnet(releaseUrl: String, magnet: String) {
        dao.updateMagnet(releaseUrl, magnet)
    }

    suspend fun delete(releaseUrl: String) {
        dao.delete(releaseUrl)
    }

    companion object {

        private const val FINISHED_MARGIN_MS = 30_000L

        fun forFilm(
            entries: List<ContinueWatchingEntry>,
            releaseUrls: Collection<String>,
            cleanTitle: String?,
            year: Int?,
            displayTitle: String,
            rawTitles: Collection<String> = emptyList(),
        ): ContinueWatchingEntry? {
            val matches = filmEntries(entries, releaseUrls, cleanTitle, year, displayTitle, rawTitles)
            if (matches.isEmpty()) return null
            return matches.maxWith(compareBy<ContinueWatchingEntry> { it.last_watched_at }.thenBy { it.position_ms })
        }

        fun filmEntries(
            entries: List<ContinueWatchingEntry>,
            releaseUrls: Collection<String>,
            cleanTitle: String?,
            year: Int?,
            displayTitle: String,
            rawTitles: Collection<String> = emptyList(),
        ): List<ContinueWatchingEntry> {
            val urls = releaseUrls.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val probe = ContinueWatchingEntry(
                release_url = urls.firstOrNull().orEmpty(),
                magnet_uri = null,
                position_ms = 0L,
                duration_ms = null,
                display_title = displayTitle,
                clean_title = cleanTitle,
                year = year,
                poster_url = null,
                size_bytes = null,
                member_json = null,
                members_json = null,
                last_watched_at = 0L,
            )
            val named = filmKey(probe)
            val couchKeys = rawTitles.map { raw ->
                filmKey(probe.copy(clean_title = null, year = null, display_title = raw, release_url = ""))
            }.filterNotNull().toSet()
            return entries.filter { entry ->
                val key = filmKey(entry)
                entry.release_url in urls ||
                    (named != null && key == named) ||
                    (key != null && key in couchKeys)
            }
        }

        fun collapse(entries: List<ContinueWatchingEntry>): List<ContinueWatchingEntry> {
            val kept = LinkedHashMap<CollapseKey, ContinueWatchingEntry>()
            entries.forEachIndexed { index, entry ->
                val key = filmKey(entry) ?: CollapseKey.Blank(index)
                val current = kept[key]
                if (current == null || keeps(entry, current)) {
                    kept[key] = entry
                }
            }
            return kept.values.sortedByDescending { it.last_watched_at }
        }

        private fun filmKey(entry: ContinueWatchingEntry): CollapseKey.Film? {
            val clean = entry.clean_title?.trim()?.takeIf { it.isNotBlank() }
            if (clean != null) {
                return CollapseKey.Film(clean.lowercase(Locale.ROOT), entry.year)
            }
            val visible = ReleaseDetailsModel.couchTitle(entry.display_title).trim()
                .lowercase(Locale.ROOT)
            if (visible.isBlank()) return null
            return CollapseKey.Film(visible, null)
        }

        private fun keeps(candidate: ContinueWatchingEntry, current: ContinueWatchingEntry): Boolean {
            if (candidate.last_watched_at != current.last_watched_at) {
                return candidate.last_watched_at > current.last_watched_at
            }
            return candidate.position_ms > current.position_ms
        }

        private sealed class CollapseKey {
            data class Film(val title: String, val year: Int?) : CollapseKey()
            data class Blank(val index: Int) : CollapseKey()
        }

        fun toCard(entry: ContinueWatchingEntry): ContinueWatchingCard {
            val duration = entry.duration_ms
            val position = entry.position_ms
            val percent = if (duration != null && duration > 0) {
                val atEnd = duration - position <= FINISHED_MARGIN_MS
                if (atEnd) 100 else ((position * 100L) / duration).toInt().coerceIn(0, 99)
            } else {
                null
            }
            val progressLine = if (duration != null && duration > 0) {
                PlaybackTransport.clockText(position, duration)
            } else {
                null
            }
            return ContinueWatchingCard(entry, percent, progressLine)
        }
    }
}
