package org.tvtorrentplayer.tv.vpn

data class PhysicalCandidate(
    val interfaceName: String,
    val vpnTransport: Boolean,
    val notVpn: Boolean,
    val internet: Boolean,
    val ethernet: Boolean,
    val wifi: Boolean,
)

data class PhysicalBind(
    val listenInterfaces: String,
    val outgoingInterfaces: String,
    val bound: Boolean,
)

object PhysicalInterfaceResolver {
    const val LISTEN_PORT = 6881
    const val UNBOUND_LISTEN = "0.0.0.0:6881"

    fun usableName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (name == "lo") return false
        if (name.startsWith("tun")) return false
        if (name.any { ch ->
                ch == ',' || ch == ':' || ch == '/' || ch == '%' || ch.isWhitespace()
            }
        ) {
            return false
        }
        return true
    }

    fun chooseName(candidates: List<PhysicalCandidate>): String? {
        return candidates
            .filter { candidate ->
                !candidate.vpnTransport &&
                    candidate.notVpn &&
                    candidate.internet &&
                    usableName(candidate.interfaceName)
            }
            .sortedWith(
                compareBy(
                    { candidate ->
                        when {
                            candidate.ethernet -> 0
                            candidate.wifi -> 1
                            else -> 2
                        }
                    },
                    { candidate -> candidate.interfaceName },
                ),
            )
            .firstOrNull()
            ?.interfaceName
    }

    fun bind(candidates: List<PhysicalCandidate>, @Suppress("UNUSED_PARAMETER") tunnelUp: Boolean): PhysicalBind {
        val name = chooseName(candidates) ?: return unbound()
        return PhysicalBind("$name:$LISTEN_PORT", name, true)
    }

    private fun unbound(): PhysicalBind = PhysicalBind(UNBOUND_LISTEN, "", false)
}
