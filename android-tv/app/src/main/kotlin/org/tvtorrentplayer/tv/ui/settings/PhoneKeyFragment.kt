package org.tvtorrentplayer.tv.ui.settings

import org.tvtorrentplayer.tv.diagnostic
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.parse.LanAddress
import org.tvtorrentplayer.tv.parse.LanNic
import org.tvtorrentplayer.tv.parse.PhoneKeyServer

class PhoneKeyFragment : Fragment() {

    private var server: PhoneKeyServer? = null
    private var finished = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = inflater.inflate(R.layout.fragment_phone_key, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val host = lanHost()
        val status = view.findViewById<TextView>(R.id.phone_key_status)
        val urlView = view.findViewById<TextView>(R.id.phone_key_url)
        val pageTitle = arguments?.getString(ARG_TITLE)?.takeIf { it.isNotBlank() }
            ?: getString(R.string.phone_key_title)
        view.findViewById<TextView>(R.id.phone_key_title).text = pageTitle
        if (host == null) {
            status.text = getString(R.string.phone_key_no_network)
            return
        }
        val modelId = arguments?.getString(ARG_MODEL).orEmpty()
        val target = arguments?.getString(ARG_TARGET).orEmpty().ifBlank { TARGET_GEMINI }
        val baseUrl = arguments?.getString(ARG_URL).orEmpty()
        val page = PhoneKeyServer(pageTitle = pageTitle, onSaved = { key ->
            activity?.runOnUiThread { saved(key, target, modelId, baseUrl) }
        })
        server = page
        val port = try {
            page.open(host)
        } catch (_: Exception) {
            status.text = getString(R.string.phone_key_no_network)
            return
        }
        val url = page.pageUrl(host, port)
        urlView.text = url
        val qr = view.findViewById<ImageView>(R.id.phone_key_qr)
        qr.setImageBitmap(qrBitmap(url))
        qr.visibility = View.VISIBLE
        viewLifecycleOwner.lifecycleScope.launch {
            while (isAdded && !finished && page.acceptedKey == null && !page.expired()) {
                val left = page.remainingMs()
                val seconds = ((left + 999) / 1000).toInt()
                status.text = getString(R.string.phone_key_countdown, "%d:%02d".format(seconds / 60, seconds % 60))
                delay(400)
            }
            if (isAdded && !finished && page.acceptedKey == null) {
                status.text = getString(R.string.phone_key_closed)
            }
        }
    }

    override fun onDestroyView() {
        server?.close()
        server = null
        super.onDestroyView()
    }

    private fun saved(key: String, target: String, modelId: String, baseUrl: String) {
        if (finished || !isAdded) return
        finished = true
        val status = view?.findViewById<TextView>(R.id.phone_key_status) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val settings = TvApplication.from(requireContext()).settingsRepository
            if (target == TARGET_OPENAI) {
                settings.setOpenAi(baseUrl, key, modelId)
            } else {
                settings.setGemini(key, modelId)
            }
            diagnostic { android.util.Log.i(TAG, "phone key stored target=$target len=${key.length}") }
            status.text = getString(R.string.phone_key_saved)
            delay(900)
            if (isAdded) parentFragmentManager.popBackStack()
        }
    }

    private fun lanHost(): String? {
        val fromAndroid = ArrayList<LanNic>()
        val cm = requireContext().getSystemService(ConnectivityManager::class.java)
        if (cm != null) {
            for (network in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(network) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                val link = cm.getLinkProperties(network) ?: continue
                val name = link.interfaceName.orEmpty()
                for (address in link.linkAddresses) {
                    val ip = address.address
                    if (ip is Inet4Address) fromAndroid += LanNic(name, ip.hostAddress.orEmpty())
                }
            }
        }
        LanAddress.choose(fromAndroid)?.let { return it }
        val fallback = ArrayList<LanNic>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        while (interfaces.hasMoreElements()) {
            val nic = interfaces.nextElement()
            val addresses = nic.inetAddresses
            while (addresses.hasMoreElements()) {
                val ip = addresses.nextElement()
                if (ip is Inet4Address) fallback += LanNic(nic.name, ip.hostAddress.orEmpty())
            }
        }
        return LanAddress.choose(fallback)
    }

    private fun qrBitmap(text: String): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512)
        val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
        for (x in 0 until matrix.width) {
            for (y in 0 until matrix.height) {
                bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    companion object {
        private const val TAG = "PhoneKey"
        private const val ARG_MODEL = "model"
        private const val ARG_TARGET = "target"
        private const val ARG_URL = "url"
        private const val ARG_TITLE = "title"
        const val TARGET_GEMINI = "gemini"
        const val TARGET_OPENAI = "openai"

        fun newInstance(
            modelId: String,
            target: String = TARGET_GEMINI,
            baseUrl: String = "",
            title: String = "",
        ) = PhoneKeyFragment().apply {
            arguments = bundleOf(
                ARG_MODEL to modelId,
                ARG_TARGET to target,
                ARG_URL to baseUrl,
                ARG_TITLE to title,
            )
        }
    }
}
