package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsGrid {
    fun columns(
        contentWidthDp: Int,
        cardDp: Int = 236,
        gapDp: Int = 8,
        horizontalPadDp: Int = 20,
    ): Int {
        val usable = contentWidthDp - horizontalPadDp
        if (usable <= 0 || cardDp <= 0) return 2
        val across = (usable + gapDp) / (cardDp + gapDp)
        return across.coerceIn(2, 6)
    }
}
