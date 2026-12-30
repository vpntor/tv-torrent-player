package org.tvtorrentplayer.tv.rutracker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import okhttp3.OkHttpClient
import org.tvtorrentplayer.tv.R
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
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
        return base.newBuilder()
            .proxy(java.net.Proxy.NO_PROXY)
            .socketFactory(HttpsConnectSocketFactory(sslSocketFactory = ssl))
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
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
        private val proxyHost: String = HOST,
        private val proxyPort: Int = PORT,
        private val sslSocketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
    ) : SocketFactory() {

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
            val hostForConnect =
                if (targetHost.matches(Regex("""\d+\.\d+\.\d+\.\d+"""))) {

                    "rutracker.org"
                } else {
                    targetHost
                }

            val tcp = Socket()
            try {
                tcp.connect(InetSocketAddress(proxyHost, proxyPort), timeoutMs)
                tcp.soTimeout = timeoutMs
            } catch (e: Exception) {
                runCatching { tcp.close() }
                throw e
            }
            val proxySsl = sslSocketFactory.createSocket(tcp, proxyHost, proxyPort, true) as SSLSocket
            proxySsl.soTimeout = timeoutMs
            try {
                proxySsl.startHandshake()
            } catch (e: Exception) {
                runCatching { proxySsl.close() }
                throw e
            }
            try {
                val out = proxySsl.outputStream
                val connect =
                    "CONNECT $hostForConnect:$targetPort HTTP/1.1\r\n" +
                        "Host: $hostForConnect:$targetPort\r\n" +
                        "Connection: keep-alive\r\n" +
                        "\r\n"
                out.write(connect.toByteArray(Charsets.US_ASCII))
                out.flush()
                val status = readProxyStatusLine(proxySsl.inputStream)
                if (!status.contains(" 200 ")) {
                    throw java.io.IOException("HTTPS proxy CONNECT failed: $status")
                }
                return proxySsl
            } catch (e: Exception) {
                runCatching { proxySsl.close() }
                throw e
            }
        }

        private class DeferredTunnelSocket(
            private val factory: HttpsConnectSocketFactory,
        ) : Socket() {
            @Volatile private var delegate: Socket? = null
            private var pendingTimeout: Int = 0

            override fun connect(endpoint: SocketAddress?) {
                connect(endpoint, 0)
            }

            override fun connect(endpoint: SocketAddress?, timeout: Int) {
                val addr = endpoint as? InetSocketAddress
                    ?: throw java.io.IOException("endpoint required")
                val host = addr.hostString ?: addr.address?.hostAddress
                    ?: throw java.io.IOException("no host")
                val opened = factory.connectViaHttpsProxy(host, addr.port)
                if (timeout > 0) {
                    opened.soTimeout = timeout
                } else if (pendingTimeout > 0) {
                    opened.soTimeout = pendingTimeout
                }
                delegate = opened
            }

            private fun d(): Socket =
                delegate ?: throw java.io.IOException("socket not connected")

            override fun getInputStream(): InputStream = d().getInputStream()

            override fun getOutputStream(): OutputStream = d().getOutputStream()

            override fun close() {
                delegate?.close()
                delegate = null
            }

            override fun isConnected(): Boolean = delegate?.isConnected == true

            override fun isBound(): Boolean = delegate?.isBound == true

            override fun isClosed(): Boolean {
                val d = delegate
                return d == null || d.isClosed
            }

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
