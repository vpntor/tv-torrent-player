package org.tvtorrentplayer.tv.playback

object TransportOverlayFocus {
    enum class Target { Timeline, Details }

    enum class Vertical { ToTimeline, ToDetails, ToTracks }

    fun defaultTarget(): Target = Target.Timeline

    fun okOpensDetails(detailsFocused: Boolean, armedByDown: Boolean, scrubbing: Boolean): Boolean =
        detailsFocused && armedByDown && !scrubbing

    fun mediaKeyOpensDetails(): Boolean = false

    fun keepDetailsFocus(armedByDown: Boolean, scrubbing: Boolean): Boolean =
        armedByDown && !scrubbing

    fun onVertical(
        up: Boolean,
        detailsFocused: Boolean,
        transportVisible: Boolean,
        scrubbing: Boolean,
    ): Vertical = when {
        scrubbing -> Vertical.ToTimeline
        up && detailsFocused -> Vertical.ToTimeline
        !up && transportVisible && !detailsFocused -> Vertical.ToDetails
        else -> Vertical.ToTracks
    }
}
