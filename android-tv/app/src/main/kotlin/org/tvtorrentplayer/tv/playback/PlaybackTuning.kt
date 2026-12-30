package org.tvtorrentplayer.tv.playback

object PlaybackTuning {
    const val METADATA_TIMEOUT_MS = 120_000L
    const val STARTING_WARMUP_MS = 45_000L

    const val SPEED_PROBE_MS = 15_000L
    const val SPEED_PROBE_SAMPLES = 30
    const val STALL_SLOW_WINDOW_MS = 20_000L
    const val STALL_NO_PEERS_MS = 45_000L
    const val START_BUFFER_SECONDS = 10
    const val REBUFFER_THRESHOLD_SECONDS = 2
    const val REBUFFER_RECOVER_SECONDS = 10
    const val SLOW_SPEED_FLOOR_BYTES_PER_SEC = 500 * 1024

    const val STREAM_READ_TIMEOUT_MS = 180_000L
    const val RESERVE_GIB_BYTES = 2L * 1024 * 1024 * 1024

    const val STREAM_AHEAD_BYTES = 1024L * 1024 * 1024

    const val STREAM_AHEAD_MIN_BYTES = 32L * 1024 * 1024

    const val STREAM_KEEP_BEHIND_BYTES = 32L * 1024 * 1024

    const val STREAM_EDGE_BYTES = 8L * 1024 * 1024
    const val MAX_ACTIVE_TORRENTS = 1

    const val TORRENT_CACHE_MB = 16
    const val MAX_PEER_CONNECTIONS = 50
}
