package org.tvtorrentplayer.tv.playback

internal object PlayLaunch {
    fun magnetToUse(passed: String?, stored: String?): String? {
        val direct = passed?.trim()?.takeIf { it.isNotEmpty() }
        if (direct != null) return direct
        return stored?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun keepCurrentFetch(
        sameRelease: Boolean,
        sameFile: Boolean,
        fetchActive: Boolean,
        magnetReady: Boolean,
    ): Boolean = sameRelease && sameFile && fetchActive && !magnetReady
}
