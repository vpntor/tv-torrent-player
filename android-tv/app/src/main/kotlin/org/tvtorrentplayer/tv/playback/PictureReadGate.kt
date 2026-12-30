package org.tvtorrentplayer.tv.playback

import java.util.concurrent.atomic.AtomicInteger

class PictureReadGate {
    private val epoch = AtomicInteger(0)

    fun open(): Int = epoch.incrementAndGet()

    fun superseded(ticket: Int): Boolean = ticket != epoch.get()
}
