package org.tvtorrentplayer.tv

internal inline fun diagnostic(write: () -> Unit) {
    if (BuildConfig.DEBUG) write()
}
