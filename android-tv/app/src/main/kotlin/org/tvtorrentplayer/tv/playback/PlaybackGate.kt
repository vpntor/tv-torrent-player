package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.search.ReleaseMember

interface PlaybackGate {
    fun checkBeforePlay(member: ReleaseMember)

    fun playAudio(member: ReleaseMember, language: String, kind: String?) {
        checkBeforePlay(member)
    }

    fun playFile(member: ReleaseMember, fileIndex: Int, resumeMs: Long) {
        checkBeforePlay(member)
    }

    fun playAt(
        member: ReleaseMember,
        fileIndex: Int,
        resumeMs: Long,
        resumeByte: Long,
        audioLanguage: String? = null,
        audioKind: String? = null,
        @Suppress("UNUSED_PARAMETER") knownMagnet: String? = null,
        @Suppress("UNUSED_PARAMETER") history: ContinueWatchingEntry? = null,
    ) {
        if (!audioLanguage.isNullOrBlank() || !audioKind.isNullOrBlank()) {
            playAudio(member, audioLanguage.orEmpty(), audioKind)
        } else if (fileIndex >= 0) {
            playFile(member, fileIndex, resumeMs)
        } else {
            checkBeforePlay(member)
        }
    }

    fun onAuthFinished() {}

    fun onAuthCancelled() {}

    fun onDetailsClosed(releaseUrl: String) {}

    fun onDetailsOpened(releaseUrl: String) {}

    fun onHostDestroyed() {}
}

class StubPlaybackGate : PlaybackGate {
    override fun checkBeforePlay(member: ReleaseMember) {

    }
}
