package org.tvtorrentplayer.tv.rutracker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.tvtorrentplayer.tv.R
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.SocketChannel
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory

object OfficialRuTrackerProxy {
    const val HOST = "ps1.blockme.site"
    const val PORT = 443
    private const val ROUTE_TIMEOUT_MS = 4_000
    private val routes = ProxyRoutes()

    internal class ProxyRoutes(
        val host: String = HOST,
        private val resolver: Dns = Dns.SYSTEM,
    ) : Dns {
        @Volatile private var preferred: InetAddress? = null

        override fun lookup(hostname: String): List<InetAddress> {
            if (!shouldProxyHost(hostname)) throw UnknownHostException("Unsupported proxy destination")
            val first = preferred
            return resolver.lookup(host).distinct()
                .sortedBy { it != first }
                .map { InetAddress.getByAddress(hostname, it.address) }
                .ifEmpty { throw UnknownHostException("No proxy addresses") }
        }

        fun connected(address: InetAddress) {
            preferred = address
        }
    }

    val PROXIED_DOMAINS: Set<String> = setOf(
        "rutracker.org",
        "rutracker.wiki",
        "api.rutracker.cc",
        "rep.rutracker.cc",
        "static.rutracker.cc",
    )

    fun shouldProxyHost(host: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.')
        return PROXIED_DOMAINS.any { d -> h == d || h.endsWith(".$d") }
    }

    fun systemVpnActive(context: Context): Boolean {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    fun maybeWrapClient(
        base: OkHttpClient,
        officialProxyEnabled: Boolean,
        systemVpnActive: Boolean,
        appContext: Context? = null,
    ): OkHttpClient {
        if (!officialProxyEnabled || systemVpnActive) {
            return base
        }
        val ssl =
            if (appContext != null) {
                proxySslSocketFactory(appContext.applicationContext)
            } else {
                SSLSocketFactory.getDefault() as SSLSocketFactory
            }
        return tunnelClient(base, HttpsConnectSocketFactory(sslSocketFactory = ssl))
    }

    internal fun tunnelClient(base: OkHttpClient, factory: HttpsConnectSocketFactory): OkHttpClient {
        val builder = base.newBuilder()
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(factory.proxyRoutes)
            .socketFactory(factory)
            .connectTimeout(ROUTE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->

                val response = chain.proceed(chain.request())
                chain.connection()?.route()?.socketAddress?.address?.let(factory.proxyRoutes::connected)
                response
            }
        if (base.callTimeoutMillis == 0) builder.callTimeout(30, TimeUnit.SECONDS)
        return builder.build()
    }

    @Volatile private var cachedProxySsl: SSLSocketFactory? = null

    fun proxySslSocketFactory(context: Context): SSLSocketFactory {
        cachedProxySsl?.let { return it }
        return synchronized(this) {
            cachedProxySsl?.let { return@synchronized it }
            buildProxySslSocketFactory(context).also { cachedProxySsl = it }
        }
    }

    private fun buildProxySslSocketFactory(context: Context): SSLSocketFactory {
        val cf = CertificateFactory.getInstance("X.509")
        val extras = listOf(R.raw.sectigo_psa_root_r46, R.raw.sectigo_psa_dv_r36).map { resId ->
            context.resources.openRawResource(resId).use { cf.generateCertificate(it) }
        }
        val merged = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
        runCatching {
            val androidStore = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            val aliases = androidStore.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = androidStore.getCertificate(alias) ?: continue
                merged.setCertificateEntry(alias, cert)
            }
        }
        extras.forEachIndexed { index, cert ->
            merged.setCertificateEntry("sectigo_psa_$index", cert)
        }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(merged)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, tmf.trustManagers, null)
        return ctx.socketFactory
    }

    fun openOriginTunnel(context: Context, host: String, port: Int): Socket {
        val factory = HttpsConnectSocketFactory(sslSocketFactory = proxySslSocketFactory(context))
        return factory.connectViaHttpsProxy(host, port)
    }

    internal class HttpsConnectSocketFactory(
        val proxyRoutes: ProxyRoutes = routes,
        private val proxyPort: Int = PORT,
        private val sslSocketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
    ) : SocketFactory() {
        private val proxyHost get() = proxyRoutes.host

        override fun createSocket(): Socket = DeferredTunnelSocket(this)

        override fun createSocket(host: String, port: Int): Socket = connectViaHttpsProxy(host, port)

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            connectViaHttpsProxy(host, port)

        override fun createSocket(address: InetAddress, port: Int): Socket =
            connectViaHttpsProxy(preferredHost(address), port)

        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress,
            localPort: Int,
        ): Socket = connectViaHttpsProxy(preferredHost(address), port)

        private fun preferredHost(address: InetAddress): String {
            val name = address.hostName
            return when {
                name.isNullOrBlank() -> address.hostAddress ?: HOST
                name.matches(Regex("""\d+\.\d+\.\d+\.\d+""")) -> address.hostAddress ?: name
                else -> name
            }
        }

        fun connectViaHttpsProxy(targetHost: String, targetPort: Int, timeoutMs: Int = 20_000): Socket {

            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs.toLong())
            var failure: IOException? = null
            for (address in proxyRoutes.lookup(targetHost)) {
                val remaining = millisLeft(deadline)
                try {
                    val socket = connectRoute(address, targetHost, targetPort, minOf(ROUTE_TIMEOUT_MS, remaining))
                    socket.soTimeout = timeoutMs
                    return socket
                } catch (e: IOException) {
                    failure = e
                }
            }
            throw failure ?: UnknownHostException("No proxy addresses")
        }

        private fun millisLeft(deadline: Long): Int {
            val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
            if (left <= 0) throw SocketTimeoutException("Proxy connection timed out")
            return left.toInt()
        }

        private fun connectRoute(
            address: InetAddress,
            hostForConnect: String,
            targetPort: Int,
            timeoutMs: Int,
            onConnecting: (Socket) -> Unit = {},
        ): Socket {
            if (!shouldProxyHost(hostForConnect)) throw UnknownHostException("Unsupported proxy destination")
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs.toLong())
            val tcp = Socket()
            try {
                onConnecting(tcp)
                tcp.connect(InetSocketAddress(address, proxyPort), millisLeft(deadline))
                tcp.soTimeout = millisLeft(deadline)
                val proxySsl = sslSocketFactory.createSocket(tcp, proxyHost, proxyPort, true) as SSLSocket
                proxySsl.sslParameters = proxySsl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                proxySsl.soTimeout = millisLeft(deadline)
                proxySsl.startHandshake()
                proxySsl.soTimeout = millisLeft(deadline)
                val out = proxySsl.outputStream
                val connect =
                    "CONNECT $hostForConnect:$targetPort HTTP/1.1\r\n" +
                        "Host: $hostForConnect:$targetPort\r\n" +
                        "Connection: keep-alive\r\n" +
                        "\r\n"
                out.write(connect.toByteArray(Charsets.US_ASCII))
                out.flush()
                val status = readProxyStatusLine(proxySsl.inputStream)
                if (status.split(' ').getOrNull(1) != "200") {
                    throw IOException("HTTPS proxy CONNECT failed")
                }
                proxySsl.soTimeout = millisLeft(deadline)
                return proxySsl
            } catch (e: Exception) {
                runCatching { tcp.close() }
                throw e
            }
        }

        private class DeferredTunnelSocket(
            private val factory: HttpsConnectSocketFactory,
        ) : Socket() {
            @Volatile private var delegate: Socket? = null
            @Volatile private var closed = false
            private var pendingTimeout: Int = 0

            override fun connect(endpoint: SocketAddress?) {
                connect(endpoint, 0)
            }

            override fun connect(endpoint: SocketAddress?, timeout: Int) {
                val addr = endpoint as? InetSocketAddress
                    ?: throw java.io.IOException("endpoint required")
                val route = addr.address ?: throw UnknownHostException("Unresolved proxy route")
                val budget = if (timeout > 0) timeout else ROUTE_TIMEOUT_MS

                val opened = factory.connectRoute(route, addr.hostString, addr.port, budget, ::attach)
                attach(opened)
            }

            @Synchronized private fun attach(socket: Socket) {
                if (closed) {
                    socket.close()
                    throw SocketException("Socket closed")
                }
                delegate = socket
            }

            private fun d(): Socket =
                delegate ?: throw java.io.IOException("socket not connected")

            override fun getInputStream(): InputStream = d().getInputStream()

            override fun getOutputStream(): OutputStream = d().getOutputStream()

            @Synchronized override fun close() {
                closed = true
                delegate?.close()
                delegate = null
            }

            override fun isConnected(): Boolean = delegate?.isConnected == true

            override fun isBound(): Boolean = delegate?.isBound == true

            override fun isClosed(): Boolean = closed || delegate?.isClosed == true

            override fun isInputShutdown(): Boolean = delegate?.isInputShutdown == true

            override fun isOutputShutdown(): Boolean = delegate?.isOutputShutdown == true

            override fun shutdownInput() {
                d().shutdownInput()
            }

            override fun shutdownOutput() {
                d().shutdownOutput()
            }

            override fun setSoTimeout(timeout: Int) {
                pendingTimeout = timeout
                delegate?.soTimeout = timeout
            }

            override fun getSoTimeout(): Int = delegate?.soTimeout ?: pendingTimeout

            override fun setTcpNoDelay(on: Boolean) {
                delegate?.tcpNoDelay = on
            }

            override fun getTcpNoDelay(): Boolean = delegate?.tcpNoDelay ?: false

            override fun setKeepAlive(on: Boolean) {
                delegate?.keepAlive = on
            }

            override fun getKeepAlive(): Boolean = delegate?.keepAlive ?: false

            override fun setReuseAddress(on: Boolean) {
                delegate?.reuseAddress = on
            }

            override fun getReuseAddress(): Boolean = delegate?.reuseAddress ?: false

            override fun setReceiveBufferSize(size: Int) {
                delegate?.receiveBufferSize = size
            }

            override fun getReceiveBufferSize(): Int = delegate?.receiveBufferSize ?: 0

            override fun setSendBufferSize(size: Int) {
                delegate?.sendBufferSize = size
            }

            override fun getSendBufferSize(): Int = delegate?.sendBufferSize ?: 0

            override fun setTrafficClass(tc: Int) {
                delegate?.trafficClass = tc
            }

            override fun getTrafficClass(): Int = delegate?.trafficClass ?: 0

            override fun setSoLinger(on: Boolean, linger: Int) {
                delegate?.setSoLinger(on, linger)
            }

            override fun getSoLinger(): Int = delegate?.soLinger ?: -1

            override fun getInetAddress(): InetAddress? = delegate?.inetAddress

            override fun getLocalAddress(): InetAddress? = delegate?.localAddress

            override fun getPort(): Int = delegate?.port ?: 0

            override fun getLocalPort(): Int = delegate?.localPort ?: -1

            override fun getRemoteSocketAddress(): SocketAddress? = delegate?.remoteSocketAddress

            override fun getLocalSocketAddress(): SocketAddress? = delegate?.localSocketAddress

            override fun getChannel(): SocketChannel? = null
        }

        private fun readProxyStatusLine(input: InputStream): String {
            val buf = ByteArrayOutputStream()
            var prev = 0
            while (true) {
                val b = input.read()
                if (b < 0) break
                buf.write(b)
                if (prev == '\r'.code && b == '\n'.code) {
                    val bytes = buf.toByteArray()
                    if (bytes.size >= 4 &&
                        bytes[bytes.size - 4] == '\r'.code.toByte() &&
                        bytes[bytes.size - 3] == '\n'.code.toByte() &&
                        bytes[bytes.size - 2] == '\r'.code.toByte() &&
                        bytes[bytes.size - 1] == '\n'.code.toByte()
                    ) {
                        break
                    }
                }
                prev = b
                if (buf.size() > 8192) {
                    throw java.io.IOException("HTTPS proxy response too large")
                }
            }
            val text = buf.toString(Charsets.US_ASCII.name())
            return text.lineSequence().firstOrNull()?.trim().orEmpty()
        }
    }
}
