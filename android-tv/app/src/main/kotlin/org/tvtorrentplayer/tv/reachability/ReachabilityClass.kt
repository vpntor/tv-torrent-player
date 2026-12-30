package org.tvtorrentplayer.tv.reachability

enum class ReachabilityClass {
    TIMEOUT,
    CONNECTION_RESET,
    CONNECTION_REFUSED,
    DNS_OR_BLOCK_PAGE,
    CLOUDFLARE_BLOCKED,
    OTHER,
}
