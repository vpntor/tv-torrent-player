package org.tvtorrentplayer.tv.vpn

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.AppSettings
import org.tvtorrentplayer.tv.network.ApiCallResult
import org.tvtorrentplayer.tv.network.NodeApi
import org.tvtorrentplayer.tv.network.NodeUrlBuilder

enum class PathKind { HOME_NODE, TUN2SOCKS, PROXY }

data class OrchestratorInput(
    val path: PathKind,
    val upstreamReady: Boolean,
    val consentGranted: Boolean,
    val serviceHoldingTun: Boolean,
    val tun2SocksRunning: Boolean,
)

data class OrchestratorDecision(
    val requestConsent: Boolean,
    val startService: Boolean,
    val stopService: Boolean,
    val startTun2Socks: Boolean,
    val stopTun2Socks: Boolean,
    val tunnelUp: Boolean,
)

fun upstreamReady(host: String, port: Int, username: String, password: String): Boolean {
    if (host.trim().isEmpty()) {
        return false
    }
    if (port !in 1..65535) {
        return false
    }
    return username.trim().isEmpty() == password.trim().isEmpty()
}

fun orchestratorDecision(input: OrchestratorInput): OrchestratorDecision {
    if (input.path != PathKind.TUN2SOCKS || !input.upstreamReady) {
        return stoppedDecision()
    }
    if (!input.consentGranted) {
        return OrchestratorDecision(
            requestConsent = true,
            startService = false,
            stopService = true,
            startTun2Socks = false,
            stopTun2Socks = true,
            tunnelUp = false,
        )
    }
    if (!input.serviceHoldingTun) {
        return OrchestratorDecision(
            requestConsent = false,
            startService = true,
            stopService = false,
            startTun2Socks = false,
            stopTun2Socks = true,
            tunnelUp = false,
        )
    }
    if (!input.tun2SocksRunning) {
        return OrchestratorDecision(
            requestConsent = false,
            startService = false,
            stopService = false,
            startTun2Socks = true,
            stopTun2Socks = false,
            tunnelUp = false,
        )
    }
    return OrchestratorDecision(
        requestConsent = false,
        startService = false,
        stopService = false,
        startTun2Socks = false,
        stopTun2Socks = false,
        tunnelUp = true,
    )
}

object TunnelOrchestrator {
    private const val TAG = "TunnelOrchestrator"

    private val applyLock = Any()

    @Volatile
    private var application: TvApplication? = null

    @Volatile
    private var lastSettings: AppSettings? = null

    private var consentLauncher: ((Intent) -> Unit)? = null
    private var activityResumed = false
    private var declined = false
    private var consentInFlight = false
    private var startedWant = false

    private val probeExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "rutracker-probe")
        }
    }

    private val mainHandler by lazy {
        Handler(Looper.getMainLooper())
    }

    fun install(app: TvApplication) {
        application = app
        val statusThread = Thread({
            while (true) {
                try {
                    TunnelStatus.write(app)
                    Thread.sleep(30_000)
                } catch (e: InterruptedException) {
                    diagnostic { Log.i(TAG, e.javaClass.name) }
                } catch (e: Exception) {
                    diagnostic { Log.i(TAG, e.javaClass.name) }
                }
            }
        }, "tun-status")
        statusThread.isDaemon = true
        statusThread.start()
        app.applicationScope.launch {
            app.settingsRepository.settings.collect { settings ->
                apply(settings)
            }
        }
    }

    fun attachConsentLauncher(launch: (Intent) -> Unit) {
        synchronized(applyLock) {
            consentLauncher = launch
            activityResumed = true
        }
        val settings = lastSettings ?: return
        apply(settings)
    }

    fun onActivityPaused() {
        synchronized(applyLock) {
            activityResumed = false
        }
    }

    fun onConsentResult(granted: Boolean) {
        synchronized(applyLock) {
            consentInFlight = false
            declined = granted == false
        }
        val settings = lastSettings ?: return
        apply(settings)
    }

    fun retryConsent() {
        val settings = lastSettings ?: return
        synchronized(applyLock) {
            declined = false
            startedWant = false
        }
        apply(settings)
    }

    fun refresh() {
        val settings = lastSettings ?: return
        apply(settings)
    }

    fun startNative(
        tunFd: Int,
        host: String,
        port: Int,
        username: String?,
        password: String?,
        configDir: File,
    ): Boolean {
        return try {
            HevTun2Socks.start(tunFd, host, port, username, password, configDir)
        } catch (e: Exception) {
            diagnostic { Log.e(TAG, e.javaClass.name) }
            false
        }
    }

    fun stopNative(): Boolean {
        return try {
            HevTun2Socks.stop()
        } catch (e: Exception) {
            diagnostic { Log.e(TAG, e.javaClass.name) }
            false
        }
    }

    fun runSearchProbe(onResult: (ProbeResult) -> Unit) {
        val settings = lastSettings
        if (settings != null && settings.ruTrackerPath == RuTrackerPath.PROXY) {
            val proxy = searchProxy(
                settings.ruTrackerPath,
                settings.upstreamType,
                settings.upstreamHost,
                settings.upstreamPort,
            )
            if (proxy == null || proxy.type() == Proxy.Type.DIRECT) {
                mainHandler.post { onResult(ProbeResult(0, 0, 0)) }
                return
            }
            val upstreamType = settings.upstreamType
            val username = settings.upstreamUsername
            val password = settings.upstreamPassword
            probeExecutor.execute {
                val result = RuTrackerSearchProbe.probe(
                    "probe",
                    proxy,
                    upstreamType,
                    username,
                    password,
                )
                mainHandler.post { onResult(result) }
            }
            return
        }
        val snap = TunnelStatus.latest
        if (!snap.tunnelUp || snap.tunIfname.isEmpty()) {
            return
        }
        probeExecutor.execute {
            val result = RuTrackerSearchProbe.probe("probe")
            mainHandler.post { onResult(result) }
        }
    }

    fun runTopicProbe(arm: String, materialUrl: String) {
        val app = application ?: return
        val settings = lastSettings
        val path = settings?.ruTrackerPath ?: RuTrackerPath.HOME_NODE
        val upstreamType = settings?.upstreamType ?: UpstreamType.SOCKS5
        val host = settings?.upstreamHost ?: ""
        val port = settings?.upstreamPort ?: 0
        val username = settings?.upstreamUsername ?: ""
        val password = settings?.upstreamPassword ?: ""
        val safeArm = if (arm == "cookie") "cookie" else "plain"
        probeExecutor.execute {
            val proxy: Proxy?
            if (path == RuTrackerPath.PROXY) {
                val chosen = searchProxy(path, upstreamType, host, port)
                if (chosen == null || chosen.type() == Proxy.Type.DIRECT) {
                    publishTopic(app, skippedTopic(safeArm))
                    return@execute
                }
                proxy = chosen
            } else if (path == RuTrackerPath.TUN2SOCKS) {
                val snap = TunnelStatus.latest
                if (!snap.tunnelUp || snap.tunIfname.isEmpty()) {
                    publishTopic(app, skippedTopic(safeArm))
                    return@execute
                }
                proxy = null
            } else {
                publishTopic(app, skippedTopic(safeArm))
                return@execute
            }
            var cookie = ""
            var userAgent = ""
            if (safeArm == "cookie") {
                val loaded = readMaterial(materialUrl)
                cookie = loaded.first
                userAgent = loaded.second
            }
            val result = probeTopic(
                safeArm,
                proxy,
                upstreamType,
                username,
                password,
                cookie,
                userAgent,
            )
            publishTopic(app, result)
        }
    }

    fun runMeasureBatch() {
        val settings = lastSettings
        if (settings == null) {
            diagnostic { Log.i(TAG, "measure aborted=no-settings") }
            return
        }
        val path = settings.ruTrackerPath
        val upstreamType = settings.upstreamType
        val upstreamHost = settings.upstreamHost
        val upstreamPort = settings.upstreamPort
        val upstreamUsername = settings.upstreamUsername
        val upstreamPassword = settings.upstreamPassword
        val lastWorkingNodeBaseUrl = settings.lastWorkingNodeBaseUrl
        val homeNodeAddressRaw = settings.homeNodeAddressRaw
        val app = application
        if (app == null) {
            diagnostic { Log.i(TAG, "measure aborted=no-settings") }
            return
        }
        val configured = app.nodeRepository.configuredBaseUrl.value
        val baseUrl = when {
            !configured.isNullOrBlank() -> configured
            lastWorkingNodeBaseUrl.isNotBlank() -> lastWorkingNodeBaseUrl
            else -> NodeUrlBuilder.buildBaseUrl(homeNodeAddressRaw).orEmpty()
        }
        val pathName = path.name.lowercase()
        probeExecutor.execute {
            executeMeasureBatch(
                app,
                path,
                pathName,
                upstreamType,
                upstreamHost,
                upstreamPort,
                upstreamUsername,
                upstreamPassword,
                baseUrl,
            )
        }
    }

    fun runTopicTrace(materialUrl: String) {
        val settings = lastSettings
        val path = settings?.ruTrackerPath ?: RuTrackerPath.HOME_NODE
        probeExecutor.execute {
            val snap = TunnelStatus.latest
            if (path != RuTrackerPath.TUN2SOCKS || !snap.tunnelUp || snap.tunIfname.isEmpty()) {
                diagnostic { Log.i(TAG, "trace posted=false") }
                return@execute
            }
            val material = materialUri(materialUrl)
            if (material == null) {
                diagnostic { Log.i(TAG, "trace posted=false") }
                return@execute
            }
            val posted = postTrace(material)
            diagnostic { Log.i(TAG, "trace posted=$posted") }
        }
    }

    private fun skippedTopic(arm: String): TopicProbeResult {
        return TopicProbeResult(
            arm = arm,
            httpStatus = 0,
            bytes = 0,
            latencyMs = 0,
            cfChallenge = false,
            cookieSent = false,
            uaSent = false,
        )
    }

    private fun publishTopic(app: android.content.Context, result: TopicProbeResult) {
        val hdrSent = result.cookieSent
        val uaSent = result.uaSent
        diagnostic {
            Log.i(
                TAG,
                "topic arm=${result.arm} status=${result.httpStatus} bytes=${result.bytes} " +
                    "latencyMs=${result.latencyMs} challenge=${result.cfChallenge} " +
                    "hdr_sent=$hdrSent ua_sent=$uaSent",
            )
        }
        try {
            val dest = File(app.filesDir, "tun2socks/topic-probe.json")
            val parent = dest.parentFile ?: app.filesDir
            parent.mkdirs()
            val tmp = File(parent, "topic-probe.json.tmp")
            tmp.writeText(topicProbeJson(result), Charsets.UTF_8)
            if (!tmp.renameTo(dest)) {
                if (dest.exists() && dest.delete() && tmp.renameTo(dest)) {
                    return
                }
                tmp.delete()
                throw IOException("rename")
            }
        } catch (e: IOException) {
            diagnostic { Log.i(TAG, e.javaClass.name) }
        }
    }

    private fun topicProbeJson(result: TopicProbeResult): String {
        val arm = if (result.arm == "cookie") "cookie" else "plain"
        val challenge = if (result.cfChallenge) "true" else "false"
        val cookieSent = if (result.cookieSent) "true" else "false"
        val uaSent = if (result.uaSent) "true" else "false"
        return "{\"arm\":\"$arm\",\"http_status\":${result.httpStatus},\"bytes\":${result.bytes}," +
            "\"latency_ms\":${result.latencyMs},\"cf_challenge\":$challenge," +
            "\"cookie_sent\":$cookieSent,\"ua_sent\":$uaSent}"
    }

    private fun readMaterial(rawUrl: String): Pair<String, String> {
        val uri = materialUri(rawUrl)
        if (uri == null) {
            diagnostic { Log.i(TAG, "topic material=rejected") }
            return "" to ""
        }
        var connection: HttpURLConnection? = null
        try {
            connection = uri.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            if (connection.responseCode != 200) {
                diagnostic { Log.i(TAG, "topic material=rejected") }
                return "" to ""
            }
            val stream = connection.inputStream ?: run {
                diagnostic { Log.i(TAG, "topic material=rejected") }
                return "" to ""
            }
            val buffer = ByteArray(8192)
            var total = 0
            val out = ByteArrayOutputStream()
            while (total < 8192) {
                val read = stream.read(buffer, 0, minOf(buffer.size, 8192 - total))
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
            stream.close()
            val text = out.toByteArray().toString(Charsets.UTF_8)
            val obj = JSONObject(text)
            return jsonStringField(obj, "cookie") to jsonStringField(obj, "user_agent")
        } catch (_: Exception) {
            diagnostic { Log.i(TAG, "topic material=rejected") }
            return "" to ""
        } finally {
            connection?.disconnect()
        }
    }

    private fun jsonStringField(obj: JSONObject, key: String): String {
        if (!obj.has(key) || obj.isNull(key)) {
            return ""
        }
        val value = obj.get(key)
        return if (value is String) value else ""
    }

    private fun materialUri(raw: String): URI? {
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return null
        }
        if (uri.scheme != "http") return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.port !in 1..65535) return null
        if (!uri.userInfo.isNullOrEmpty()) return null
        if (uri.rawQuery != null) return null
        if (uri.fragment != null) return null
        if (uri.path != "/material") return null
        return uri
    }

    private fun postTrace(material: URI): Boolean {
        var trace: HttpURLConnection? = null
        var egress: HttpURLConnection? = null
        try {
            val url = URL("https://rutracker.org/cdn-cgi/trace")
            trace = url.openConnection() as HttpURLConnection
            trace.requestMethod = "GET"
            trace.connectTimeout = 20_000
            trace.readTimeout = 20_000
            val stream = try {
                trace.inputStream
            } catch (_: IOException) {
                trace.errorStream
            } ?: return false
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(512)
            while (out.size() < 2000) {
                val read = stream.read(buffer, 0, minOf(buffer.size, 2000 - out.size()))
                if (read < 0) break
                out.write(buffer, 0, read)
            }
            stream.close()
            val text = out.toByteArray().toString(Charsets.UTF_8)
            var ip: String? = null
            for (line in text.split('\n')) {
                val one = line.removeSuffix("\r")
                if (one.startsWith("ip=")) {
                    ip = one.substring(3)
                    break
                }
            }
            if (ip == null) {
                return false
            }
            val egressUrl = URL("http", material.host, material.port, "/egress")
            egress = egressUrl.openConnection(Proxy.NO_PROXY) as HttpURLConnection
            egress.requestMethod = "POST"
            egress.doOutput = true
            egress.connectTimeout = 10_000
            egress.readTimeout = 10_000
            val bytes = ip.toByteArray(Charsets.UTF_8)
            egress.setFixedLengthStreamingMode(bytes.size)
            egress.outputStream.use { it.write(bytes) }
            egress.responseCode
            return true
        } catch (_: IOException) {
            return false
        } finally {
            trace?.disconnect()
            egress?.disconnect()
        }
    }

    private class MeasureSample(
        val httpStatus: Int,
        val latencyMs: Long,
        val ok: Boolean,
    )

    private fun allowHomeNodeMeasure(path: RuTrackerPath, baseUrl: String): Boolean {
        if (path != RuTrackerPath.HOME_NODE) {
            diagnostic { Log.i(TAG, "measure aborted=not-home-node") }
            return false
        }
        if (baseUrl.isBlank()) {
            diagnostic { Log.i(TAG, "measure aborted=no-base-url") }
            return false
        }
        return true
    }

    private fun executeMeasureBatch(
        app: Context,
        path: RuTrackerPath,
        pathName: String,
        upstreamType: UpstreamType,
        upstreamHost: String,
        upstreamPort: Int,
        upstreamUsername: String,
        upstreamPassword: String,
        baseUrl: String,
    ) {
        val samples = JSONArray()
        writeMeasure(app, pathName, false, samples)
        val take = when (path) {
            RuTrackerPath.TUN2SOCKS -> {
                val snap = TunnelStatus.latest
                if (!snap.tunnelUp || snap.tunIfname.isEmpty()) {
                    diagnostic { Log.i(TAG, "measure aborted=tunnel-down") }
                    null
                } else {
                    {
                        val result = RuTrackerSearchProbe.probe("probe", null)
                        MeasureSample(result.statusCode, result.latencyMs, result.statusCode != 0)
                    }
                }
            }
            RuTrackerPath.PROXY -> {
                val proxy = searchProxy(path, upstreamType, upstreamHost, upstreamPort)
                if (TunnelStatus.latest.tunnelUp) {
                    diagnostic { Log.i(TAG, "measure aborted=tunnel-up") }
                    null
                } else if (proxy == null || proxy.type() == Proxy.Type.DIRECT) {
                    diagnostic { Log.i(TAG, "measure aborted=no-proxy") }
                    null
                } else {
                    {
                        val result = RuTrackerSearchProbe.probe(
                            "probe",
                            proxy,
                            upstreamType,
                            upstreamUsername,
                            upstreamPassword,
                        )
                        MeasureSample(result.statusCode, result.latencyMs, result.statusCode != 0)
                    }
                }
            }
            RuTrackerPath.HOME_NODE -> {
                if (!allowHomeNodeMeasure(path, baseUrl)) {
                    null
                } else {
                    {
                        val started = SystemClock.elapsedRealtime()
                        val result = try {
                            runBlocking {
                                NodeApi().search(baseUrl, "probe", 1)
                            }
                        } catch (_: Exception) {
                            null
                        }
                        val latencyMs = SystemClock.elapsedRealtime() - started
                        val ok = result is ApiCallResult.Ok
                        MeasureSample(if (ok) 200 else 0, latencyMs, ok)
                    }
                }
            }
        }
        if (take == null) return
        for (index in 1..10) {
            var sample = take()
            if (sample.latencyMs == 0L) {
                sample = take()
            }
            if (sample.latencyMs == 0L) {
                diagnostic { Log.i(TAG, "measure aborted=zero-latency") }
                return
            }
            val row = JSONObject()
            row.put("latency_ms", sample.latencyMs)
            row.put("http_status", sample.httpStatus)
            row.put("ok", sample.ok)
            samples.put(row)
            val done = index == 10
            writeMeasure(app, pathName, done, samples)
            diagnostic {
                Log.i(
                    TAG,
                    "measure path=$pathName n=$index status=${sample.httpStatus} " +
                        "latencyMs=${sample.latencyMs} ok=${sample.ok}",
                )
            }
            if (!done) {
                try {
                    Thread.sleep(2_000)
                } catch (e: InterruptedException) {
                    diagnostic { Log.i(TAG, e.javaClass.name) }
                    return
                }
            }
        }
    }

    private fun writeMeasure(app: Context, pathName: String, done: Boolean, samples: JSONArray) {
        val obj = JSONObject()
        obj.put("path", pathName)
        obj.put("done", done)
        obj.put("samples", samples)
        try {
            val dest = File(app.filesDir, "tun2socks/measure.json")
            val parent = dest.parentFile ?: app.filesDir
            parent.mkdirs()
            val tmp = File(parent, "measure.json.tmp")
            tmp.writeText(obj.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(dest)) {
                tmp.delete()
                throw IOException("rename")
            }
        } catch (e: IOException) {
            diagnostic { Log.i(TAG, e.javaClass.name) }
        }
    }

    private fun apply(settings: AppSettings) {
        val app = application ?: return
        val holding: Boolean
        val running: Boolean
        synchronized(TunnelStatus.lock) {
            holding = TunnelStatus.serviceHoldingTun
            running = TunnelStatus.latest.tun2socksRunning
        }
        synchronized(applyLock) {
            lastSettings = settings
            applyLocked(app, settings, holding, running)
        }
    }

    private fun applyLocked(
        app: TvApplication,
        settings: AppSettings,
        holding: Boolean,
        running: Boolean,
    ) {
        val path = PathKind.valueOf(settings.ruTrackerPath.name)
        if (path != PathKind.TUN2SOCKS) {
            declined = false
        }
        val decision = orchestratorDecision(
            OrchestratorInput(
                path = path,
                upstreamReady = upstreamReady(
                    settings.upstreamHost,
                    settings.upstreamPort,
                    settings.upstreamUsername,
                    settings.upstreamPassword,
                ),
                consentGranted = prepareIntent(app) == null,
                serviceHoldingTun = holding,
                tun2SocksRunning = running,
            ),
        )
        val serviceIntent = Intent(app, RutrackerVpnService::class.java)
        if (decision.stopService && startedWant) {
            app.stopService(serviceIntent)
            startedWant = false
        }
        if (decision.startService && !startedWant) {
            app.startForegroundService(serviceIntent)
            startedWant = true
        }
        if (!decision.stopService && holding) {
            startedWant = true
        }
        if (decision.requestConsent &&
            consentLauncher != null &&
            activityResumed &&
            !declined &&
            !consentInFlight
        ) {
            val intent = prepareIntent(app)
            if (intent == null) {
                apply(settings)
                return
            }
            consentInFlight = true
            consentLauncher?.invoke(intent)
        }
        val typeText = when (settings.upstreamType) {
            UpstreamType.SOCKS5 -> "socks5"
            UpstreamType.HTTP -> "http"
        }
        TunnelStatus.publish { current ->
            current.copy(
                searchPath = path.name.lowercase(),
                upstreamType = typeText,
                tunnelUp = decision.tunnelUp,
            )
        }
        TunnelStatus.write(app)
    }
}

private fun stoppedDecision(): OrchestratorDecision {
    return OrchestratorDecision(
        requestConsent = false,
        startService = false,
        stopService = true,
        startTun2Socks = false,
        stopTun2Socks = true,
        tunnelUp = false,
    )
}
