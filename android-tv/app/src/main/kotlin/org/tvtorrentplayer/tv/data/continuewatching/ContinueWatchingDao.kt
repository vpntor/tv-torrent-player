package org.tvtorrentplayer.tv.data.continuewatching

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class RecentCover(val release_url: String, val poster_url: String?)

@Dao
interface ContinueWatchingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ContinueWatchingEntry)

    @Query("DELETE FROM continue_watching WHERE release_url = :releaseUrl")
    suspend fun delete(releaseUrl: String)

    @Query("SELECT * FROM continue_watching ORDER BY last_watched_at DESC")
    fun observeAll(): Flow<List<ContinueWatchingEntry>>

    @Query("SELECT * FROM continue_watching ORDER BY last_watched_at DESC")
    suspend fun listAll(): List<ContinueWatchingEntry>

    @Query("SELECT release_url, poster_url FROM continue_watching ORDER BY last_watched_at DESC LIMIT 3")
    suspend fun firstCovers(): List<RecentCover>

    @Query("SELECT * FROM continue_watching WHERE release_url = :releaseUrl LIMIT 1")
    suspend fun get(releaseUrl: String): ContinueWatchingEntry?

    @Query("UPDATE continue_watching SET magnet_uri = :magnet WHERE release_url = :releaseUrl")
    suspend fun updateMagnet(releaseUrl: String, magnet: String)
}
