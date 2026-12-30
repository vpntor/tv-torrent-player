package org.tvtorrentplayer.tv.auth

data class RuTrackerCaptcha(
    val sid: String,
    val codeField: String,
    val imageUrl: String,
)
