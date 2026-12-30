package org.tvtorrentplayer.desktop.net

import java.net.Inet4Address
import java.net.NetworkInterface

object LanAddress {
    fun choose(addresses: List<String>): String? {
        val usable = addresses.map { it.trim() }.filter { isPrivateIpv4(it) }
        return usable.firstOrNull { it.startsWith("192.168.") }
            ?: usable.firstOrNull { it.startsWith("10.") }
            ?: usable.firstOrNull()
    }

    fun tvUrl(addresses: List<String>, port: Int): String? {
        val host = choose(addresses) ?: return null
        return "http://$host:$port"
    }

    fun localIpv4(): List<String> {
        val found = ArrayList<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return found
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback) continue
            for (address in iface.inetAddresses) {
                if (address is Inet4Address) found.add(address.hostAddress)
            }
        }
        return found
    }

    private fun isPrivateIpv4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        val numbers = parts.map { it.toIntOrNull() ?: return false }
        if (numbers.any { it !in 0..255 }) return false
        val a = numbers[0]
        val b = numbers[1]
        if (a == 10) return true
        if (a == 192 && b == 168) return true
        if (a == 172 && b in 16..31) return true
        return false
    }
}
