package org.tvtorrentplayer.tv.cloudflare

import org.tvtorrentplayer.tv.diagnostic
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.ui.UiLocale
import org.tvtorrentplayer.tv.rutracker.OfficialProxyLoopback
import org.tvtorrentplayer.tv.rutracker.OfficialRuTrackerProxy
import org.tvtorrentplayer.tv.rutracker.RuTrackerHttpClient
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.coroutines.resume

class CloudflareClearanceActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(UiLocale.wrap(newBase))
    }

    private lateinit var webView: WebView
    private var loopback: OfficialProxyLoopback? = null
    private var proxyArmStarted = false
    private var pageReady = false
    private var verifying = false
    private var triedToken: String? = null
    private val loginMode get() = intent.getBooleanExtra("forum_login", false)
    private val proxyExecutor = Executors.newSingleThreadExecutor()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            setContentView(R.layout.activity_cloudflare_clearance)
            webView = findViewById(R.id.cf_webview)
        } catch (_: android.view.InflateException) {
            android.widget.Toast.makeText(this, R.string.login_web_unavailable, android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webView.requestFocus()
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                    request.isForMainFrame && (request.url.scheme != "https" || request.url.host != "rutracker.org")

                override fun onPageCommitVisible(view: WebView, url: String) {
                    findViewById<android.view.View>(R.id.cf_loading).visibility = android.view.View.GONE
                }

                override fun onPageFinished(view: WebView, url: String) {
                    findViewById<android.view.View>(R.id.cf_loading).visibility = android.view.View.GONE
                    pageReady = true
                    maybePersist(view)
                }
            }
        val startUrl = RuTrackerHttpClient.DEFAULT_FORUM_BASE + if (loginMode) "login.php" else "index.php"
        lifecycleScope.launch {
            if (isActive) {
                try {
                    armWebViewProxy()
                } catch (_: Exception) {
                    finish()
                    return@launch
                }
            }
            if (!isDestroyed) {
                webView.loadUrl(startUrl)
            }
        }
        lifecycleScope.launch {
            while (isActive) {
                delay(POLL_MS)
                if (pageReady) maybePersist(webView)
            }
        }
    }

    private suspend fun armWebViewProxy() {
        val app = TvApplication.from(this)
        val settings = app.settingsRepository.settings.first()
        val proxyOn = settings.officialProxyEnabled && !OfficialRuTrackerProxy.systemVpnActive(this)
        if (!proxyOn) {
            diagnostic { Log.i(TAG, "WebView proxy loopback skipped") }
            return
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            diagnostic { Log.w(TAG, "WebView PROXY_OVERRIDE unsupported") }
            return
        }
        val bridge = OfficialProxyLoopback(
            openTunnel = { host, port ->
                OfficialRuTrackerProxy.openOriginTunnel(applicationContext, host, port)
            },
            openDirect = { host, port -> Socket(host, port) },
        )
        val listen = bridge.start()
        loopback = bridge
        proxyArmStarted = true
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { bridge.stop() }
            val config = ProxyConfig.Builder().addProxyRule("http://127.0.0.1:$listen").build()
            ProxyController.getInstance().setProxyOverride(config, proxyExecutor) {
                if (isDestroyed) {
                    bridge.stop()
                    ProxyController.getInstance().clearProxyOverride(proxyExecutor) { }
                    return@setProxyOverride
                }
                diagnostic { Log.i(TAG, "WebView proxy loopback ready") }
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        loopback?.stop()
        loopback = null
        if (proxyArmStarted && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            ProxyController.getInstance().clearProxyOverride(proxyExecutor) {
                proxyExecutor.shutdown()
            }
        } else {
            proxyExecutor.shutdown()
        }
        super.onDestroy()
    }

    private fun maybePersist(view: WebView) {
        if (!pageReady || verifying || isFinishing || isDestroyed) return
        val uri = android.net.Uri.parse(view.url ?: return)
        if (uri.scheme != "https" || uri.host != "rutracker.org") return
        val cookieManager = CookieManager.getInstance()
        val jar = cookieManager.getCookie(RuTrackerHttpClient.DEFAULT_FORUM_BASE).orEmpty()
        val token = CfClearanceStore.parseCfClearance(jar)
        val session = jar.split(';').map { it.trim() }.firstOrNull { it.startsWith("bb_session=") }
            ?.substringAfter('=')?.takeIf { it.isNotBlank() && !it.equals("deleted", true) }
        if (loginMode && (session == null || session == triedToken)) return
        if (!loginMode && token == null) return
        val ua = view.settings.userAgentString.orEmpty()
        if (ua.isBlank()) return
        val title = view.title?.lowercase().orEmpty()
        if (title.contains("just a moment")) return
        verifying = true
        lifecycleScope.launch {
            val app = TvApplication.from(this@CloudflareClearanceActivity)
            if (loginMode && session != null) {
                triedToken = session
                if (!runCatching { app.signInInteractor.acceptBrowserSession(session, token, ua) }.getOrDefault(false)) {
                    verifying = false
                    return@launch
                }
            }
            if (token != null) {
                val expires = System.currentTimeMillis() / 1000 + CfClearanceStore.DEFAULT_TTL_SEC
                app.cfClearanceStore.save(token, ua, expires)
            }
            diagnostic { Log.i(TAG, "Browser step complete") }
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    companion object {
        private const val TAG = "CloudflareClearance"
        private const val POLL_MS = 1500L

        fun login(context: Context): Intent = intent(context).putExtra("forum_login", true)
        fun intent(context: Context): Intent =
            Intent(context, CloudflareClearanceActivity::class.java)
    }
}
