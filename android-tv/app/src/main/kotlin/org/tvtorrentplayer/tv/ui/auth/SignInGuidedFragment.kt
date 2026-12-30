package org.tvtorrentplayer.tv.ui.auth

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.auth.*
import org.tvtorrentplayer.tv.cloudflare.CloudflareClearanceActivity
import java.net.Inet4Address
import java.util.Locale

class SignInGuidedFragment : Fragment(R.layout.fragment_sign_in) {
    private val app get() = TvApplication.from(requireContext())
    private var server: PhoneSignInServer? = null
    private var timer: Job? = null
    private var formJob: Job? = null
    private var captchaImage: String? = null
    private var loading = false
    private var captcha: RuTrackerCaptcha? = null
    private var completed = false
    private var busy = false
    private var webLogin = false
    private var generation = 0
    private val browser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK && webLogin) finishLogin()
        else if (isResumed && view != null) loadForm()
    }

    private fun message(text: Int) {
        view?.findViewById<TextView>(R.id.login_message)?.setText(text)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.findViewById<Button>(R.id.login_renew).apply {
            setOnClickListener {
                if (!busy && !loading) {
                    if (retryPage || (captcha != null && captchaImage == null)) loadForm() else refreshQr()
                }
            }
            requestFocus()
        }
        view.findViewById<Button>(R.id.login_submit).setOnClickListener {
            val secret = view.findViewById<EditText>(R.id.login_password)
            val data = PhoneInput(
                view.findViewById<EditText>(R.id.login_user).text.toString().trim(),
                secret.text.toString(),
                view.findViewById<EditText>(R.id.login_code).text.toString().trim(),
            )
            if (!busy && !loading && !requiresCheck && data.username.isNotBlank() &&
                data.password.isNotEmpty() && (captcha == null || data.captcha.isNotBlank())) secret.text.clear()
            submit(data)
        }
        view.findViewById<Button>(R.id.login_web).setOnClickListener {
            if (!busy) {
                cancelForm()
                closeQr()
                webLogin = !requiresCheck
                browser.launch(if (webLogin) CloudflareClearanceActivity.login(requireContext())
                    else CloudflareClearanceActivity.intent(requireContext()))
            }
        }
    }

    private var requiresCheck = false
    private var retryPage = false

    override fun onStart() {
        super.onStart()
        if (!completed && !busy) loadForm()
    }

    private fun loadForm() {
        cancelForm()
        closeQr()
        val id = generation
        loading = true
        message(R.string.sign_in_captcha_loading)
        formJob = viewLifecycleOwner.lifecycleScope.launch {
            val page = try {
                app.signInInteractor.loadLoginPage()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                RuTrackerLoginPage.Unavailable
            }
            if (id != generation) return@launch
            retryPage = page == RuTrackerLoginPage.Unavailable
            requiresCheck = page == RuTrackerLoginPage.Challenge
            showCaptcha((page as? RuTrackerLoginPage.CaptchaPresent)?.captcha)
            if (id != generation) return@launch
            loading = false
            when (page) {
                RuTrackerLoginPage.Challenge -> challenge()
                RuTrackerLoginPage.Unavailable -> message(R.string.login_connection)
                is RuTrackerLoginPage.CaptchaPresent -> message(R.string.login_captcha)
                RuTrackerLoginPage.Ready -> message(R.string.sign_in_desc)
            }
            if (!requiresCheck) refreshQr()
        }
    }

    private fun challenge() {
        requiresCheck = true
        closeQr()
        message(R.string.login_challenge)
        view?.findViewById<Button>(R.id.login_web)?.requestFocus()
    }

    private fun cancelForm() {
        generation++
        formJob?.cancel()
        formJob = null
        loading = false
    }

    private suspend fun showCaptcha(next: RuTrackerCaptcha?) {
        captcha = next
        captchaImage = null
        val root = view ?: return
        root.findViewById<View>(R.id.login_challenge).visibility = if (next == null) View.GONE else View.VISIBLE
        root.findViewById<EditText>(R.id.login_code).text.clear()
        val image = root.findViewById<ImageView>(R.id.login_image)
        image.setImageDrawable(null)
        if (next == null) return
        val bytes = try {
            app.signInInteractor.captchaImage(next)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { null } ?: return
        if (captcha != next) return
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..2048 || bounds.outHeight !in 1..1024) return
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        image.setImageBitmap(bitmap)
        val png = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)
        captchaImage = android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP)
    }

    private fun submit(data: PhoneInput) {
        if (busy || completed || loading) return
        if (requiresCheck) return challenge()
        if (retryPage) return loadForm()
        if (data.username.isBlank() || data.password.isEmpty()) return message(R.string.sign_in_missing_fields)
        if (captcha != null && data.captcha.isBlank()) {
            message(R.string.login_captcha)
            refreshQr()
            return
        }
        busy = true
        closeQr()
        message(R.string.login_sending)
        formJob = viewLifecycleOwner.lifecycleScope.launch {
            val result = try {
                app.signInInteractor.signIn(data.username, data.password, captcha, data.captcha)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                RuTrackerLoginAttemptResult.Failure("network")
            }
            busy = false
            loading = true
            when (result) {
                is RuTrackerLoginAttemptResult.Success -> return@launch finishLogin()
                is RuTrackerLoginAttemptResult.WrongCredentials -> {
                    showCaptcha(result.captcha)
                    message(R.string.sign_in_wrong_credentials)
                }
                is RuTrackerLoginAttemptResult.CaptchaRequired -> {
                    showCaptcha(result.captcha)
                    message(R.string.login_captcha)
                }
                is RuTrackerLoginAttemptResult.Failure -> when (result.reason) {
                    "cloudflare" -> {
                        loading = false
                        return@launch challenge()
                    }
                    "network" -> message(R.string.login_connection)
                    "encoding" -> message(R.string.login_encoding)
                    else -> message(R.string.login_try_web)
                }
            }
            loading = false
            if (isResumed) refreshQr()
        }
    }

    private fun finishLogin() {
        if (completed || !isAdded) return
        completed = true
        closeQr()
        val application = app
        Toast.makeText(requireContext(), R.string.login_success, Toast.LENGTH_SHORT).show()
        parentFragmentManager.popBackStack()
        application.playbackGate.onAuthFinished()
        application.applicationScope.launch { application.searchRepository.onSignInCompleted() }
    }

    private fun closeQr() {
        timer?.cancel()
        server?.close()
        server = null
        view?.findViewById<ImageView>(R.id.login_qr)?.setImageDrawable(null)
        view?.findViewById<Button>(R.id.login_renew)?.setText(R.string.phone_new)
    }

    private fun refreshQr() {
        closeQr()
        if (requiresCheck) return challenge()
        if (retryPage || (captcha != null && captchaImage == null)) return
        val root = view ?: return
        val cm = requireContext().getSystemService(ConnectivityManager::class.java)
        val host = cm.allNetworks.asSequence().filter { network ->
            val caps = cm.getNetworkCapabilities(network)
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        }.flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
            .map { it.address }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
        if (host == null) return message(R.string.phone_key_no_network)
        val text = requireContext().assets.open("phone/keyboard.html").bufferedReader().use { it.readText() }
            .replace("@lang", resources.configuration.locales[0].language)
            .replace("@expired", getString(R.string.phone_expired))
            .replace("@sent", getString(R.string.phone_sent))
            .replace("@title", getString(R.string.sign_in_title))
            .replace("@note", getString(R.string.phone_login_note))
            .replace("@username", getString(R.string.sign_in_username))
            .replace("@password", getString(R.string.sign_in_secret))
            .replace("@submit", getString(R.string.sign_in_submit))
            .replace("@captcha", getString(R.string.phone_code))
            .replace("@hidden", if (captcha == null) "hidden" else "")
            .replace("@required", if (captcha == null) "" else "required")
            .replace("@image", captchaImage?.let { """<img alt="" src="data:image/png;base64,$it">""" }.orEmpty())
        val script = requireContext().assets.open("phone/keyboard.js").use { it.readBytes() }
        timer = viewLifecycleOwner.lifecycleScope.launch {
            lateinit var input: PhoneSignInServer
            input = PhoneSignInServer(text.toByteArray(), script) { data ->
                root.post { if (isResumed && server === input) submit(data) }
            }
            server = input
            try {
                val qr = withContext(Dispatchers.IO) {
                    val url = input.open(host)
                    val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 512, 512)
                    val pixels = IntArray(512 * 512) { if (matrix[it % 512, it / 512]) 0xff000000.toInt() else -1 }
                    Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
                }
                root.findViewById<ImageView>(R.id.login_qr).setImageBitmap(qr)
                for (seconds in 180 downTo 1) {
                    val clock = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
                    root.findViewById<Button>(R.id.login_renew).text = getString(R.string.phone_renew, clock)
                    delay(1000)
                }
                closeQr()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                input.close()
                message(R.string.phone_key_no_network)
            }
        }
    }

    override fun onStop() {
        cancelForm()
        busy = false
        closeQr()
        super.onStop()
    }

    override fun onDestroyView() {
        generation++
        busy = false
        closeQr()
        super.onDestroyView()
    }

    override fun onDestroy() {
        if (!completed && isRemoving) context?.let { TvApplication.from(it).playbackGate.onAuthCancelled() }
        super.onDestroy()
    }

    companion object {
        fun newInstance() = SignInGuidedFragment()
    }
}
