package org.tvtorrentplayer.tv.ui.details

object EpisodeRowMeasure {
    const val PLAY_PADDING_DP = 16
    const val TITLE_MIN_DP = 28
    const val PROGRESS_MARGIN_TOP_DP = 8
    const val PROGRESS_HEIGHT_DP = 6
    const val ACTION_MIN_DP = 64

    fun progressSlotDp(): Int = PROGRESS_MARGIN_TOP_DP + PROGRESS_HEIGHT_DP

    fun reservesProgressSlot(lineShown: Boolean): Boolean = if (lineShown) true else true

    fun rowHeightDp(progressLineShown: Boolean): Int {
        val slot = if (progressLineShown) progressSlotDp() else progressSlotDp()
        val play = PLAY_PADDING_DP + TITLE_MIN_DP + slot + PLAY_PADDING_DP
        return maxOf(play, ACTION_MIN_DP)
    }
}
