package org.tvtorrentplayer.tv.parse

data class LanNic(val name: String, val address: String)

object LanAddress {
    fun choose(nics: List<LanNic>): String? {
        return nics.mapNotNull { nic ->
            val ip = nic.address.trim()
            if (!isUseful(ip)) null else nic to ip
        }.minByOrNull { (nic, ip) ->
            val iface = when {
                nic.name.startsWith("eth") || nic.name.startsWith("wlan") || nic.name.startsWith("en") -> 0
                nic.name.startsWith("tun") || nic.name.startsWith("ppp") || nic.name.contains("vpn") -> 3
                else -> 1
            }
            val net = when {
                ip.startsWith("192.168.") -> 0
                ip.startsWith("10.") -> 1
                is172(ip) -> 2
                else -> 3
            }
            iface * 10 + net
        }?.second
    }

    private fun isUseful(ip: String): Boolean {
        if (!ipv4(ip)) return false
        if (ip.startsWith("127.") || ip.startsWith("0.") || ip.startsWith("169.254.")) return false
        return true
    }

    private fun ipv4(ip: String): Boolean {
        val parts = ip.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val n = part.toIntOrNull() ?: return false
            n in 0..255 && part == n.toString()
        }
    }

    private fun is172(ip: String): Boolean {
        if (!ip.startsWith("172.")) return false
        val second = ip.split('.').getOrNull(1)?.toIntOrNull() ?: return false
        return second in 16..31
    }
}
