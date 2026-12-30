package org.tvtorrentplayer.tv.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadScopeMapTest {
    private val episodes = listOf(
        DownloadScopeMap.FileInRelease(fileIndex = 1, season = 1),
        DownloadScopeMap.FileInRelease(fileIndex = 2, season = 1),
        DownloadScopeMap.FileInRelease(fileIndex = 3, season = 2),
        DownloadScopeMap.FileInRelease(fileIndex = 4, season = null),
    )
    private val release = listOf(0, 1, 2, 3, 4, 5)

    @Test
    fun allScopeUsesEveryReleaseFile() {
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5),
            DownloadScopeMap.indexes(
                DownloadScopeKind.ALL,
                season = null,
                episodeFileIndex = null,
                episodes = episodes,
                releaseFileIndexes = release,
            ),
        )
        assertEquals("all", DownloadScopeMap.scopeName(DownloadScopeKind.ALL))
    }

    @Test
    fun seasonScopeUsesThatSeason() {
        assertEquals(
            listOf(1, 2),
            DownloadScopeMap.indexes(
                DownloadScopeKind.SEASON,
                season = 1,
                episodeFileIndex = null,
                episodes = episodes,
                releaseFileIndexes = release,
            ),
        )
        assertEquals(
            listOf(3),
            DownloadScopeMap.indexes(
                DownloadScopeKind.SEASON,
                season = 2,
                episodeFileIndex = null,
                episodes = episodes,
                releaseFileIndexes = release,
            ),
        )
        assertEquals(
            listOf(4),
            DownloadScopeMap.indexes(
                DownloadScopeKind.SEASON,
                season = null,
                episodeFileIndex = null,
                episodes = episodes,
                releaseFileIndexes = release,
            ),
        )
        assertEquals("season", DownloadScopeMap.scopeName(DownloadScopeKind.SEASON))
    }

    @Test
    fun episodeScopeUsesOneFile() {
        assertEquals(
            listOf(2),
            DownloadScopeMap.indexes(
                DownloadScopeKind.EPISODE,
                season = 1,
                episodeFileIndex = 2,
                episodes = episodes,
                releaseFileIndexes = release,
            ),
        )
        assertEquals("episode", DownloadScopeMap.scopeName(DownloadScopeKind.EPISODE))
    }
}
