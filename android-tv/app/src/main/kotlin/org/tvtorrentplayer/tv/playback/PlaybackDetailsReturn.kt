package org.tvtorrentplayer.tv.playback

object PlaybackDetailsReturn {
    enum class Step { Finish, OpenTitle, FinishWithoutDetails }

    fun step(sameTitleAlreadyShowing: Boolean, canOpenTitle: Boolean): Step = when {
        sameTitleAlreadyShowing -> Step.Finish
        canOpenTitle -> Step.OpenTitle
        else -> Step.FinishWithoutDetails
    }
}
