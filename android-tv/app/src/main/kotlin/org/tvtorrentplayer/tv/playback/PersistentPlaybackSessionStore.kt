package org.tvtorrentplayer.tv.playback

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingRepository
import org.tvtorrentplayer.tv.search.ReleaseMember

class PersistentPlaybackSessionStore(
    private val repository: ContinueWatchingRepository,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : PlaybackSessionStore {

    override fun onPlaybackExited(snapshot: PlaybackExitSnapshot) {
        if (snapshot.releaseUrl.isBlank()) return
        val member = snapshot.member
        val memberJson = member?.let {
            try {
                json.encodeToString(ReleaseMember.serializer(), it)
            } catch (_: Exception) {
                null
            }
        }
        runBlocking {
            val previous = repository.get(snapshot.releaseUrl)
            val magnet = snapshot.magnetUri?.takeIf { it.isNotBlank() } ?: previous?.magnet_uri
            val playbackByte = InMemoryPlaybackSessionStore.keptPlaybackByte(
                snapshot,
                previous?.playback_byte,
            )
            val entry = ContinueWatchingEntry(
                release_url = snapshot.releaseUrl,
                magnet_uri = magnet,
                position_ms = snapshot.positionMs.coerceAtLeast(0L),
                duration_ms = snapshot.durationMs?.takeIf { it > 0 },
                display_title = snapshot.displayTitle.ifBlank { member?.titleRaw.orEmpty() },
                clean_title = snapshot.cleanTitle ?: member?.record?.cleanTitle,
                year = snapshot.year ?: member?.record?.year,
                poster_url = snapshot.posterUrl ?: member?.record?.posterUrl,
                size_bytes = snapshot.sizeBytes ?: member?.sizeBytes
                    ?: member?.record?.fileSizeGb?.let { (it * 1_024 * 1_024 * 1_024).toLong() },
                member_json = memberJson,
                members_json = snapshot.membersJson?.takeIf { it.isNotBlank() },
                last_watched_at = System.currentTimeMillis(),
                playback_byte = playbackByte,
            )
            repository.upsert(entry)
        }
    }

    override fun lastPositionMs(releaseUrl: String): Long? = runBlocking {
        repository.get(releaseUrl)?.position_ms
    }

    override fun lastMagnet(releaseUrl: String): String? = runBlocking {
        repository.get(releaseUrl)?.magnet_uri
    }

    override fun lastPlaybackByte(releaseUrl: String): Long? = runBlocking {
        repository.get(releaseUrl)?.playback_byte
    }
}
