package org.tvtorrentplayer.tv.vpn

import org.tvtorrentplayer.tv.diagnostic
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.channels.SocketChannel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

fun interface NameLookup {
    fun lookup(host: String): List<String>
}

class RutrackerVpnService : VpnService() {

    private val worker: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, WORKER_NAME)
    }

    private val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "rutracker-vpn-timer")
    }

    private val productionLookup = NameLookup { host -> resolveHost(host) }

    @Volatile
    private var revoked = false

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var refreshFuture: ScheduledFuture<*>? = null

    @Volatile
    private var tunThread: Thread? = null

    @Volatile
    private var upstreamSocket: Socket? = null

    private val generation = AtomicInteger(0)

    private val tunThreadLock = Any()

    private var lastLookup: List<String> = emptyList()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ensureChannel()
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        worker.execute { beginFromSettings() }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        revoked = true
        postTeardown()
    }

    override fun onDestroy() {
        revoked = true
        TorrentBindGate.setTunnelUp(false)
        val liveThread = tunThread?.isAlive == true
        val pending = tunInterface != null || networkCallback != null || refreshFuture != null || liveThread
        if (pending) {
            postTeardown()
        }
        worker.shutdown()
        timer.shutdown()
    }

    fun protectUpstream(socket: java.net.Socket): Boolean = protect(socket)

    private fun beginFromSettings() {
        if (revoked) return
        val settings = runBlocking {
            TvApplication.from(this@RutrackerVpnService).settingsRepository.settings.first()
        }
        if (revoked) return
        val port = settings.upstreamPort
        if (settings.ruTrackerPath != RuTrackerPath.TUN2SOCKS ||
            settings.upstreamHost.isEmpty() ||
            port !in 1..65535
        ) {
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        openTunnel()
    }

    private fun openTunnel(lookup: NameLookup = productionLookup) {
        if (Thread.currentThread().name != WORKER_NAME) {
            worker.execute { openTunnel(lookup) }
            return
        }
        if (revoked) return
        val lookedUp = lookupNames(lookup)
        val routes = RuTrackerRouteBuilder.routesFor(lookedUp)
        if (routes.isEmpty()) {
            if (tunInterface == null) {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                armRefresh()
            }
            return
        }
        if (revoked) return
        val builder = Builder()
        builder.addAddress("10.7.0.2", 32)
        builder.addAllowedApplication("org.tvtorrentplayer.tv")
        for (route in routes) {
            builder.addRoute(route.address, route.prefixLength)
        }
        builder.setSession("RuTracker")
        if (revoked) return
        val established = builder.establish()
        if (established == null) {
            if (tunInterface == null) {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                armRefresh()
            }
            return
        }
        val previous = tunInterface
        tunInterface = established
        TorrentBindGate.setTunnelUp(true)
        if (revoked) {
            TorrentBindGate.setTunnelUp(false)
        }
        retireTunThread(publishDown = false)
        TunnelOrchestrator.stopNative()
        if (previous != null && previous !== established) {
            closeQuietly(previous)
        }
        if (revoked) {
            TunnelStatus.serviceHoldingTun = false
        } else {
            TunnelStatus.serviceHoldingTun = true
            val token = generation.incrementAndGet()
            val thread = Thread({ runTunnelThread(token, established) }, TunnelStatus.THREAD_NAME)
            tunThread = thread
            thread.start()
            lastLookup = lookedUp
            if (networkCallback == null) {
                registerPhysicalCallback()
            }
            armRefresh()
        }
    }

    private fun onLinkRefresh() {
        if (revoked || tunInterface == null) return
        val next = lookupNames(productionLookup)
        if (RuTrackerRouteBuilder.routesFor(next).isEmpty()) return
        if (!RuTrackerRouteBuilder.sameDestinations(lastLookup, next)) {
            openTunnel()
        }
    }

    private fun onRefreshTick() {
        if (revoked || tunInterface == null) return
        val next = lookupNames(productionLookup)
        if (RuTrackerRouteBuilder.routesFor(next).isEmpty()) {
            armRefresh()
            return
        }
        if (!RuTrackerRouteBuilder.sameDestinations(lastLookup, next)) {
            openTunnel()
        } else {
            armRefresh()
        }
    }

    private fun lookupNames(lookup: NameLookup): List<String> {
        return try {
            lookup.lookup(RuTrackerRouteBuilder.HOST)
        } catch (_: IOException) {
            emptyList()
        }
    }

    private fun resolveHost(host: String): List<String> {
        try {
            val network = physicalInternetNetwork()
            val resolved: Array<InetAddress> = if (network != null) {
                network.getAllByName(host)
            } else if (tunInterface == null) {
                InetAddress.getAllByName(host)
            } else {
                return emptyList()
            }
            val ipv4 = ArrayList<String>()
            for (addr in resolved) {
                if (addr is Inet4Address) {
                    val text = addr.hostAddress
                    if (!text.isNullOrEmpty()) {
                        ipv4.add(text)
                    }
                }
            }
            return ipv4
        } catch (_: IOException) {
            return emptyList()
        }
    }

    private fun physicalInternetNetwork(): Network? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            return network
        }
        return null
    }

    private fun registerPhysicalCallback() {
        if (networkCallback != null || revoked) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                postLinkRefresh()
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                postLinkRefresh()
            }
        }
        try {
            cm.registerNetworkCallback(request, callback)
        } catch (_: RuntimeException) {
            return
        }
        networkCallback = callback
    }

    private fun postLinkRefresh() {
        try {
            worker.execute { onLinkRefresh() }
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun armRefresh() {
        refreshFuture?.cancel(false)
        refreshFuture = timer.schedule({
            try {
                worker.execute { onRefreshTick() }
            } catch (_: RejectedExecutionException) {
            }
        }, 60, TimeUnit.SECONDS)
    }

    private fun cancelTimer() {
        refreshFuture?.cancel(false)
        refreshFuture = null
    }

    private fun postTeardown() {
        try {
            worker.execute { teardown() }
        } catch (_: RejectedExecutionException) {
            teardown()
        }
    }

    private fun teardown() {
        TorrentBindGate.setTunnelUp(false)
        cancelTimer()
        retireTunThread(publishDown = true)
        TunnelOrchestrator.stopNative()
        val fd = tunInterface
        tunInterface = null
        if (fd != null) {
            closeQuietly(fd)
        }
        unregisterCallback()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun unregisterCallback() {
        val callback = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        try {
            cm.unregisterNetworkCallback(callback)
        } catch (_: RuntimeException) {
        }
    }

    private fun closeQuietly(fd: ParcelFileDescriptor) {
        try {
            fd.close()
        } catch (_: IOException) {
        }
    }

    private fun retireTunThread(publishDown: Boolean) {
        val thread: Thread?
        synchronized(tunThreadLock) {
            generation.incrementAndGet()
            val socket = upstreamSocket
            upstreamSocket = null
            if (socket != null) {
                try {
                    socket.close()
                } catch (_: IOException) {
                }
            }
            if (publishDown) {
                TunnelStatus.serviceHoldingTun = false
                TunnelStatus.publish { snap ->
                    snap.copy(
                        tun2socksRunning = false,
                        tunIfname = "",
                        tunAddr = "",
                        upstreamReachable = false,
                    )
                }
            }
            thread = tunThread
        }
        if (publishDown) {
            TunnelStatus.write(this)
        }
        if (thread != null) {
            thread.interrupt()
            try {
                thread.join(5_000)
            } catch (_: InterruptedException) {
            }
            synchronized(tunThreadLock) {
                if (tunThread === thread) {
                    tunThread = null
                }
            }
        }
    }

    private fun runTunnelThread(token: Int, established: ParcelFileDescriptor) {
        if (!stillCurrent(token)) return
        val settings = runBlocking {
            TvApplication.from(this@RutrackerVpnService).settingsRepository.settings.first()
        }
        val configDir = File(filesDir, "tun2socks")
        configDir.mkdirs()
        if (!stillCurrent(token)) return
        val started = TunnelOrchestrator.startNative(
            established.fd,
            settings.upstreamHost,
            settings.upstreamPort,
            trimmedOrNull(settings.upstreamUsername),
            trimmedOrNull(settings.upstreamPassword),
            configDir,
        )
        if (!publishIfCurrent(token) { snap -> snap.copy(tun2socksRunning = started) }) return
        TunnelStatus.write(this)
        queueRefresh()
        var wakes = 0
        while (stillCurrent(token)) {
            try {
                Thread.sleep(1_000)
            } catch (_: InterruptedException) {
                return
            }
            if (!stillCurrent(token)) return
            wakes += 1
            if (wakes % 30 == 0) {
                if (!publishTunIdentity(token)) return
                if (!checkUpstream(token)) return
            }
        }
    }

    private fun publishTunIdentity(token: Int): Boolean {
        if (!stillCurrent(token)) return false
        val tun = currentTunIface()
        val published = if (tun.name.isNotEmpty()) {
            publishIfCurrent(token) { snap -> snap.copy(tunIfname = tun.name, tunAddr = "10.7.0.2") }
        } else {
            publishIfCurrent(token) { snap -> snap.copy(tunIfname = "", tunAddr = "") }
        }
        if (!published) return false
        TunnelStatus.write(this)
        queueRefresh()
        return stillCurrent(token)
    }

    private fun currentTunIface(): TunIface {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return TunIface("", "")
        val pairs = ArrayList<Pair<String, String>>()
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val link = cm.getLinkProperties(network) ?: continue
            val name = link.interfaceName ?: ""
            for (linkAddress in link.linkAddresses) {
                val host = linkAddress.address.hostAddress ?: ""
                pairs.add(name to host)
            }
        }
        return matchTun(pairs)
    }

    private fun checkUpstream(token: Int): Boolean {
        if (!stillCurrent(token)) return false
        val settings = runBlocking {
            TvApplication.from(this@RutrackerVpnService).settingsRepository.settings.first()
        }
        val host = settings.upstreamHost.trim()
        val port = settings.upstreamPort
        if (host.isEmpty() || port !in 1..65535) {
            if (!publishIfCurrent(token) { snap -> snap.copy(upstreamReachable = false) }) return false
            TunnelStatus.write(this)
            return stillCurrent(token)
        }
        val typeName = if (settings.upstreamType == UpstreamType.HTTP) "http" else "socks5"
        if (!stillCurrent(token)) return false

        val socket = SocketChannel.open().socket()
        upstreamSocket = socket
        try {
            if (!protectUpstream(socket)) {
                if (!publishIfCurrent(token) { snap -> snap.copy(upstreamReachable = false) }) return false
                TunnelStatus.write(this)
                return stillCurrent(token)
            }
            if (!stillCurrent(token)) return false
            socket.connect(InetSocketAddress(host, port), 5_000)
            if (!publishIfCurrent(token) { snap ->
                    snap.copy(
                        upstreamReachable = true,
                        lastOkEpochMs = System.currentTimeMillis(),
                    )
                }
            ) {
                return false
            }
            TunnelStatus.write(this)
            diagnostic { Log.i(LOG_TAG, "reachable $typeName") }
        } catch (e: Exception) {
            if (!stillCurrent(token)) return false
            diagnostic { Log.i(LOG_TAG, e.javaClass.name + " unreachable") }
            if (!publishIfCurrent(token) { snap -> snap.copy(upstreamReachable = false) }) return false
            TunnelStatus.write(this)
        } finally {
            try {
                socket.close()
            } catch (_: IOException) {
            }
            if (upstreamSocket === socket) {
                upstreamSocket = null
            }
        }
        return stillCurrent(token)
    }

    private fun publishIfCurrent(
        token: Int,
        block: (TunnelStatusSnapshot) -> TunnelStatusSnapshot,
    ): Boolean {
        synchronized(tunThreadLock) {
            if (token != generation.get() || Thread.currentThread().isInterrupted) {
                return false
            }
            TunnelStatus.publish(block)
            return true
        }
    }

    private fun stillCurrent(token: Int): Boolean {
        return token == generation.get() && !Thread.currentThread().isInterrupted
    }

    private fun trimmedOrNull(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            return null
        }
        return trimmed
    }

    private fun queueRefresh() {
        try {
            worker.execute { TunnelOrchestrator.refresh() }
        } catch (_: RejectedExecutionException) {
        }
    }

    private fun ensureChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.settings_rutracker_path),
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentTitle(getString(R.string.settings_rutracker_path))
            .setContentText(getString(R.string.vpn_notification_text))
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 4104
        private const val CHANNEL_ID = "rutracker_vpn"
        private const val WORKER_NAME = "rutracker-vpn"
        private const val LOG_TAG = "RutrackerVpnService"
    }
}
