package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.search.ReleaseMember

data class PlaybackExitSnapshot(
    val positionMs: Long,
    val magnetUri: String?,
    val releaseUrl: String,
    val durationMs: Long?,
    val displayTitle: String,
    val cleanTitle: String?,
    val year: Int?,
    val posterUrl: String?,
    val sizeBytes: Long?,
    val member: ReleaseMember?,
    val membersJson: String?,
    val playbackByte: Long? = null,

    val dropPlaybackByte: Boolean = false,
)
