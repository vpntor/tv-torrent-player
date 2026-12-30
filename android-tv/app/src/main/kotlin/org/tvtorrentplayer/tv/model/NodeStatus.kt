package org.tvtorrentplayer.tv.model

enum class NodeStatus {
    Unknown,
    Checking,
    Unreachable,
    RutrackerUnreachable,
    AuthRequired,
    Reachable,
    Degraded,
}
