package org.tvtorrentplayer.tv.vpn

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import java.io.File
import java.io.IOException

data class TunnelStatusSnapshot(
    val updatedEpochMs: Long,
    val searchPath: String,
    val tunnelUp: Boolean,
    val tunIfname: String,
    val tunAddr: String,
    val tun2socksRunning: Boolean,
    val upstreamType: String,
    val upstreamReachable: Boolean,
    val lastOkEpochMs: Long,
    val bindInterface: String,
    val networkHandle: Long,
)

data class BindRow(
    val interfaceName: String,
    val vpnTransport: Boolean,
    val notVpn: Boolean,
    val internet: Boolean,
    val ethernet: Boolean,
    val wifi: Boolean,
    val networkHandle: Long,
)

data class BindReport(val interfaceName: String, val networkHandle: Long)

data class TunIface(val name: String, val address: String)

fun statusJson(snapshot: TunnelStatusSnapshot): String {
    val path = when (snapshot.searchPath) {
        "home_node", "tun2socks", "proxy" -> snapshot.searchPath
        else -> "home_node"
    }
    val type = when (snapshot.upstreamType) {
        "socks5", "http" -> snapshot.upstreamType
        else -> "socks5"
    }
    val tunnelUp = snapshot.tunnelUp && snapshot.tunIfname.isNotEmpty()
    return buildString {
        append('{')
        append(jsonKey("schema")).append(1)
        append(',')
        append(jsonKey("updated_epoch_ms")).append(snapshot.updatedEpochMs)
        append(',')
        append(jsonKey("search_path")).append(jsonString(path))
        append(',')
        append(jsonKey("tunnel_up")).append(jsonBool(tunnelUp))
        append(',')
        append(jsonKey("tun_ifname")).append(jsonString(snapshot.tunIfname))
        append(',')
        append(jsonKey("tun_addr")).append(jsonString(snapshot.tunAddr))
        append(',')
        append(jsonKey("tun2socks_running")).append(jsonBool(snapshot.tun2socksRunning))
        append(',')
        append(jsonKey("tun2socks_thread")).append(jsonString(TunnelStatus.THREAD_NAME))
        append(',')
        append(jsonKey("upstream")).append('{')
        append(jsonKey("type")).append(jsonString(type))
        append(',')
        append(jsonKey("reachable")).append(jsonBool(snapshot.upstreamReachable))
        append(',')
        append(jsonKey("last_ok_epoch_ms")).append(snapshot.lastOkEpochMs)
        append("},")
        append(jsonKey("torrent_bind")).append('{')
        append(jsonKey("interface")).append(jsonString(snapshot.bindInterface))
        append(',')
        append(jsonKey("network_handle")).append(snapshot.networkHandle)
        append("}}")
    }
}

fun physicalBindStatus(rows: List<BindRow>, tunnelUp: Boolean): BindReport {
    val candidates = rows.map { row ->
        PhysicalCandidate(
            interfaceName = row.interfaceName,
            vpnTransport = row.vpnTransport,
            notVpn = row.notVpn,
            internet = row.internet,
            ethernet = row.ethernet,
            wifi = row.wifi,
        )
    }
    val bound = PhysicalInterfaceResolver.bind(candidates, tunnelUp)
    if (!bound.bound) {
        return BindReport("", 0)
    }
    val name = bound.outgoingInterfaces
    val handle = rows.firstOrNull { row -> row.interfaceName == name }?.networkHandle ?: 0L
    return BindReport(name, handle)
}

fun matchTun(rows: List<Pair<String, String>>): TunIface {
    for (row in rows) {
        if (row.second == "10.7.0.2" && row.first.isNotEmpty()) {
            return TunIface(row.first, "10.7.0.2")
        }
    }
    return TunIface("", "")
}

object TunnelStatus {
    internal val lock = Any()

    const val THREAD_NAME = "tun2socks"

    @Volatile
    var latest: TunnelStatusSnapshot = TunnelStatusSnapshot(
        updatedEpochMs = 0,
        searchPath = "home_node",
        tunnelUp = false,
        tunIfname = "",
        tunAddr = "",
        tun2socksRunning = false,
        upstreamType = "socks5",
        upstreamReachable = false,
        lastOkEpochMs = 0,
        bindInterface = "",
        networkHandle = 0,
    )

    @Volatile
    var serviceHoldingTun: Boolean = false
        set(value) {
            synchronized(lock) {
                field = value
            }
        }

    fun publish(block: (TunnelStatusSnapshot) -> TunnelStatusSnapshot) {
        synchronized(lock) {
            latest = block(latest)
        }
    }

    fun write(context: Context) {
        val app = context.applicationContext
        val rows = bindRows(app)
        val report = physicalBindStatus(rows, TorrentBindGate.tunnelUp)
        synchronized(lock) {
            val next = latest.copy(
                updatedEpochMs = System.currentTimeMillis(),
                bindInterface = report.interfaceName,
                networkHandle = report.networkHandle,
            )
            try {
                val dest = File(app.filesDir, "tun2socks/status.json")
                val parent = dest.parentFile ?: app.filesDir
                parent.mkdirs()
                val tmp = File(parent, "status.json.tmp")
                tmp.writeText(statusJson(next), Charsets.UTF_8)
                if (!tmp.renameTo(dest)) {
                    tmp.delete()
                    throw IOException("rename")
                }
                latest = next
            } catch (e: IOException) {
                diagnostic { Log.e("TunnelStatus", e.javaClass.name) }
            }
        }
    }
}

private fun bindRows(app: Context): List<BindRow> {
    val cm = app.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
    val rows = ArrayList<BindRow>()
    for (network in cm.allNetworks) {
        val caps = cm.getNetworkCapabilities(network) ?: continue
        val link = cm.getLinkProperties(network)
        val name = link?.interfaceName ?: ""
        rows.add(
            BindRow(
                interfaceName = name,
                vpnTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                notVpn = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
                internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                networkHandle = network.networkHandle,
            ),
        )
    }
    return rows
}

private fun jsonKey(name: String): String = "\"" + name + "\":"

private fun jsonBool(value: Boolean): String = if (value) "true" else "false"

private fun jsonString(value: String): String = "\"" + escapeJson(value) + "\""

private fun escapeJson(value: String): String {
    val out = StringBuilder(value.length)
    for (ch in value) {
        when (ch) {
            '\\' -> out.append("\\\\")
            '"' -> out.append("\\\"")
            else -> {
                if (ch.code < 0x20) {
                    out.append("\\u")
                    out.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(ch)
                }
            }
        }
    }
    return out.toString()
}
