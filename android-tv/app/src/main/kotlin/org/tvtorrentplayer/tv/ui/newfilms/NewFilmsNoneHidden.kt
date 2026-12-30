package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsNoneHidden {

    fun text(hidden: Int, maxGb: Int, noneHidden: String, someHidden: String): String? {
        if (hidden < 0) return null
        if (hidden == 0 && maxGb <= 0) return null
        if (hidden == 0 && maxGb > 0) return noneHidden
        return someHidden
    }
}
