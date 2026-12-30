package org.tvtorrentplayer.tv.ui.newfilms

object NewFilmsPaint {

    enum class Surface {
        Cards,
        Loading,
    }

    data class Decision(
        val surface: Surface,
        val refreshInBackground: Boolean,
    )

    fun decide(hasCards: Boolean, fetchedAtMs: Long, nowMs: Long): Decision {
        if (!hasCards) return Decision(Surface.Loading, refreshInBackground = true)
        return Decision(
            Surface.Cards,
            refreshInBackground = NewFilmsFreshness.needsNetwork(fetchedAtMs, nowMs),
        )
    }
}
