package org.tvtorrentplayer.tv.playback

internal class PendingPlayGuard {
    private var generation: Int = 0
    private var authArmed: Boolean = false

    fun begin(): Int {
        generation += 1
        authArmed = false
        return generation
    }

    fun cancel() {
        generation += 1
        authArmed = false
    }

    fun armAuth(generation: Int): Boolean {
        if (!isCurrent(generation)) return false
        authArmed = true
        return true
    }

    fun continueAfterAuth(): Int? {
        if (!authArmed || generation == 0) return null
        authArmed = false
        generation += 1
        return generation
    }

    fun isCurrent(generation: Int): Boolean = generation != 0 && generation == this.generation
}
