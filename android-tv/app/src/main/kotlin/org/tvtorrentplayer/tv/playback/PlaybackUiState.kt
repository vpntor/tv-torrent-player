package org.tvtorrentplayer.tv.playback

enum class TorrentPlaybackLabel {
    Starting,
    Buffering,
    Playing,
    Paused,
    StalledSlow,
    StalledNoPeers,
    Completed,
    Error,
}

data class PlaybackChipState(
    val label: TorrentPlaybackLabel,
    val detail: String = "",
    val downloadBytesPerSec: Long = 0,
    val peers: Int = 0,
    val bufferAheadMs: Long = 0,
    val coverage: PlaybackCoverage? = null,
)

sealed class PlaybackPanel {
    data object None : PlaybackPanel()
    data object SlowDownload : PlaybackPanel()
    data object NoPeers : PlaybackPanel()
    data class WaitForPlayback(
        val phase: Phase,
        val rateBytesPerSec: Long,
        val peers: Int,
        val checkedPercent: Int = 0,
    ) : PlaybackPanel() {
        enum class Phase {
            Checking,
            Connecting,
            Measuring,
        }
    }
    data class Error(val messageRes: Int, val primaryRes: Int, val retries: Boolean) : PlaybackPanel()
}
