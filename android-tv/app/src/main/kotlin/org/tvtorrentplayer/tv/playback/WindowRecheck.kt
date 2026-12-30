package org.tvtorrentplayer.tv.playback

internal class WindowRecheck {
    val holes: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private var covered = emptySet<Int>()
    private var initial = -1
    private var sawCheck = false
    private var replan = false

    fun takeReplan(): Boolean {
        if (!replan || covered.isNotEmpty()) return false
        replan = false
        return true
    }

    fun begin(piece: Int): Boolean {
        if (piece !in holes || covered.isNotEmpty()) return false
        covered = holes.toSet()
        initial = piece
        sawCheck = false
        return true
    }

    fun observed(checking: Boolean, present: (Int) -> Boolean) {
        if (covered.isEmpty()) return
        if (checking) {
            sawCheck = true
            return
        }

        if (!sawCheck && present(initial)) return
        holes.removeAll(covered)
        covered = emptySet()
        replan = true
    }
}
