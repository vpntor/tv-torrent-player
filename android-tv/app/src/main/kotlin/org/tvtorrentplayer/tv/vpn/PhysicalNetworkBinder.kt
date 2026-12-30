package org.tvtorrentplayer.tv.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

class PhysicalNetworkBinder(
    context: Context,
    private val onBind: (PhysicalBind) -> Unit,
) {
    private val appContext = context.applicationContext
    private var gateListener: (() -> Unit)? = null
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start() {
        val listener = { onBind(currentBind()) }
        gateListener = listener
        TorrentBindGate.addListener(listener)
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        if (cm != null) {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            val registered = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    onBind(currentBind())
                }

                override fun onLost(network: Network) {
                    onBind(currentBind())
                }

                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                    onBind(currentBind())
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    onBind(currentBind())
                }
            }
            callback = registered
            try {
                cm.registerNetworkCallback(request, registered)
            } catch (_: RuntimeException) {
            }
        }
        onBind(currentBind())
    }

    fun stop() {
        val listener = gateListener
        if (listener != null) {
            TorrentBindGate.removeListener(listener)
            gateListener = null
        }
        val registered = callback
        callback = null
        if (registered != null) {
            val cm = appContext.getSystemService(ConnectivityManager::class.java)
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(registered)
                } catch (_: RuntimeException) {
                }
            }
        }
    }

    fun currentBind(): PhysicalBind {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
            ?: return PhysicalInterfaceResolver.bind(emptyList(), TorrentBindGate.tunnelUp)
        val candidates = ArrayList<PhysicalCandidate>()
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            val link = cm.getLinkProperties(network)
            val name = link?.interfaceName ?: ""
            candidates.add(
                PhysicalCandidate(
                    interfaceName = name,
                    vpnTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                    notVpn = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
                    internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                    ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                    wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                ),
            )
        }
        return PhysicalInterfaceResolver.bind(candidates, TorrentBindGate.tunnelUp)
    }
}
