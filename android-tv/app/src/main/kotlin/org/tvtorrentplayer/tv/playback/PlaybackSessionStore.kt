package org.tvtorrentplayer.tv.playback

interface PlaybackSessionStore {
    fun onPlaybackExited(snapshot: PlaybackExitSnapshot)

    fun lastPositionMs(releaseUrl: String): Long?

    fun lastMagnet(releaseUrl: String): String?

    fun lastPlaybackByte(releaseUrl: String): Long? = null
}

class InMemoryPlaybackSessionStore : PlaybackSessionStore {
    private data class Entry(
        val positionMs: Long,
        val magnetUri: String?,
        val playbackByte: Long?,
    )

    private val byUrl = mutableMapOf<String, Entry>()

    override fun onPlaybackExited(snapshot: PlaybackExitSnapshot) {
        if (snapshot.releaseUrl.isBlank()) return
        val previous = byUrl[snapshot.releaseUrl]
        val magnet = snapshot.magnetUri?.takeIf { it.isNotBlank() } ?: previous?.magnetUri
        byUrl[snapshot.releaseUrl] = Entry(
            snapshot.positionMs,
            magnet,
            keptPlaybackByte(snapshot, previous?.playbackByte),
        )
    }

    override fun lastPositionMs(releaseUrl: String): Long? = byUrl[releaseUrl]?.positionMs

    override fun lastMagnet(releaseUrl: String): String? = byUrl[releaseUrl]?.magnetUri

    override fun lastPlaybackByte(releaseUrl: String): Long? = byUrl[releaseUrl]?.playbackByte

    companion object {
        fun keptPlaybackByte(snapshot: PlaybackExitSnapshot, previous: Long?): Long? {
            if (snapshot.dropPlaybackByte) return null
            return snapshot.playbackByte?.takeIf { it > 0L } ?: previous
        }
    }
}
