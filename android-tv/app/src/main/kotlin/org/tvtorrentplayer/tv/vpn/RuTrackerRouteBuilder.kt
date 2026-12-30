package org.tvtorrentplayer.tv.vpn

class VpnRoute(
    val address: String,
    val prefixLength: Int,
)

object RuTrackerRouteBuilder {
    const val HOST = "rutracker.org"

    fun routesFor(addresses: List<String>): List<VpnRoute> {
        val kept = LinkedHashSet<String>()
        for (raw in addresses) {
            val canonical = canonicalIpv4(raw) ?: continue
            if (canonical == "0.0.0.0") continue
            kept.add(canonical)
        }
        return kept.sorted().map { address -> VpnRoute(address, 32) }
    }

    fun sameDestinations(previous: List<String>, next: List<String>): Boolean {
        val before = routesFor(previous).map { it.address }.toSet()
        val after = routesFor(next).map { it.address }.toSet()
        return before == after
    }

    private fun canonicalIpv4(raw: String): String? {
        if (raw.isBlank()) return null
        val parts = raw.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (index in 0 until 4) {
            val part = parts[index]
            if (!isCanonicalOctet(part)) return null
            octets[index] = part.toInt()
        }
        return "${octets[0]}.${octets[1]}.${octets[2]}.${octets[3]}"
    }

    private fun isCanonicalOctet(part: String): Boolean {
        if (part.isEmpty() || part.length > 3) return false
        if (part.length > 1 && part[0] == '0') return false
        for (ch in part) {
            if (ch < '0' || ch > '9') return false
        }
        val value = part.toInt()
        return value in 0..255
    }
}
