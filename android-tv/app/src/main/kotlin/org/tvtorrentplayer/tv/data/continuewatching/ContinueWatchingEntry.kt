package org.tvtorrentplayer.tv.data.continuewatching

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "continue_watching",
    indices = [Index(value = ["release_url"], unique = true)],
)
data class ContinueWatchingEntry(
    @PrimaryKey val release_url: String,
    val magnet_uri: String?,
    val position_ms: Long,
    val duration_ms: Long?,
    val display_title: String,
    val clean_title: String?,
    val year: Int?,
    val poster_url: String?,
    val size_bytes: Long?,
    val member_json: String?,
    val members_json: String?,
    val last_watched_at: Long,

    val playback_byte: Long? = null,
)
