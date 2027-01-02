package org.tvtorrentplayer.tv.ui.search

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.download.PhoneTorrentLink

internal class PhoneSearch(
    private val context: Context,
    private val scope: CoroutineScope,
    private val enqueue: (PhoneTorrentLink) -> String?,
    private val submit: (String) -> Boolean,
) {
    private val prefs = context.getSharedPreferences("phone_search", Context.MODE_PRIVATE)
    private var dialog: Dialog? = null
    private var job: Job? = null

    fun resume() {
        prefs.getString("token", null)?.let(::start)
    }

    fun pause() {
        job?.cancel()
        job = null
        dialog?.dismiss()
        dialog = null
    }

    fun show() {
        val token = prefs.getString("token", null) ?: PhoneSearchServer.newToken().also {
            prefs.edit().putString("token", it).apply()
        }
        val panel = Dialog(context, android.R.style.Theme_Material_Dialog_NoActionBar)
        panel.requestWindowFeature(Window.FEATURE_NO_TITLE)
        panel.setContentView(R.layout.dialog_phone_search)
        panel.setOnDismissListener { if (dialog === panel) dialog = null }
        panel.findViewById<View>(R.id.search_phone_close).setOnClickListener { panel.dismiss() }
        panel.findViewById<View>(R.id.search_phone_revoke).setOnClickListener {
            prefs.edit().remove("token").apply()
            pause()
        }
        dialog = panel
        panel.show()
        val width = context.resources.displayMetrics.widthPixels
        panel.window?.setLayout(width * 4 / 5, ViewGroup.LayoutParams.WRAP_CONTENT)
        panel.findViewById<View>(R.id.search_phone_close).requestFocus()
        start(token)
    }

    private fun start(token: String) {
        job?.cancel()
        job = scope.launch {

            portLock.withLock {
                var server: PhoneSearchServer? = null
                val session = coroutineContext[Job]!!
                try {
                    val url = withContext(Dispatchers.IO) {
                        val host = homeAddress() ?: error("No home network")
                        fun asset(name: String) = context.assets.open("phone/$name").use { it.readBytes() }
                        val input = PhoneSearchServer(
                            host, token, asset("search.html"), asset("search.js"),
                            download = { link ->
                                withContext(Dispatchers.Main) {
                                    if (!session.isActive) null else enqueue(link)?.also { dialog?.dismiss() }
                                }
                            },
                            status = { ticket ->
                                withContext(Dispatchers.Main) {
                                    if (session.isActive) TvApplication.from(context).phoneDownloads.status(ticket) else null
                                }
                            },
                        ) { query ->
                            withContext(Dispatchers.Main) {
                                if (!session.isActive || !submit(query)) false else {
                                    dialog?.dismiss()
                                    true
                                }
                            }
                        }
                        server = input
                        input.start()
                        input.url
                    }
                    if (dialog != null) {
                        val qr = withContext(Dispatchers.Default) { qrCode(url) }
                        dialog?.findViewById<ImageView>(R.id.search_qr)?.setImageBitmap(qr)
                    }
                    awaitCancellation()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    dialog?.findViewById<TextView>(R.id.search_phone_help)?.setText(R.string.search_phone_failure)
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { server?.stop() }
                }
            }
        }
    }

    private fun homeAddress(): Inet4Address? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.asSequence().filter { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        }.flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
            .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
    }

    private fun qrCode(url: String): Bitmap {
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 512, 512)
        val pixels = IntArray(512 * 512) { if (matrix[it % 512, it / 512]) 0xff000000.toInt() else -1 }
        return Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        val portLock = Mutex()
    }
}
