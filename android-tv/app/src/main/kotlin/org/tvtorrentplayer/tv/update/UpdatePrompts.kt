package org.tvtorrentplayer.tv.update

import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.databinding.DialogUpdateBinding
import org.tvtorrentplayer.tv.ui.settings.UpdatesFragment

internal val installedLabel get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

internal val UpdateError.message: Int get() = when (this) {
    UpdateError.NETWORK -> R.string.update_offline
    UpdateError.UNAVAILABLE -> R.string.update_missing
    UpdateError.INVALID -> R.string.update_invalid
    UpdateError.SPACE -> R.string.update_space
    UpdateError.PERMISSION -> R.string.update_denied
    UpdateError.CANCELLED -> R.string.update_cancelled
    UpdateError.INSTALL -> R.string.update_failed
    UpdateError.BUSY -> R.string.update_busy
}

internal class UpdatePrompts(private val host: MainActivity) {
    private val controller = TvApplication.from(host).updates
    private var dialog: Dialog? = null

    fun bind() {
        host.lifecycleScope.launch {
            host.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                controller.foreground()
                try {
                    controller.notice.collect { notice ->
                        dialog?.dismiss()
                        dialog = null
                        if (notice != null) handle(notice)
                    }
                } finally {
                    dialog?.dismiss()
                    dialog = null
                    controller.background()
                }
            }
        }
    }

    private suspend fun handle(notice: Notice) {
        val state = controller.state.value
        val inSettings = host.supportFragmentManager.findFragmentById(R.id.content_frame) is UpdatesFragment
        when (notice) {
            Notice.CONFIRM -> controller.takeConfirmation()?.let {
                try {
                    host.startActivity(it)
                } catch (_: RuntimeException) {
                    controller.installFailed(UpdateError.INSTALL)
                }
            }
            Notice.INSTALLED -> {
                controller.notice.value = null
                Toast.makeText(host, host.getString(R.string.update_installed, installedLabel), Toast.LENGTH_LONG).show()
            }
            Notice.READY -> {
                val info = state.release
                if (info == null || state.phase != Phase.READY || inSettings ||
                    host.findViewById<View>(R.id.overlay_frame).isShown) {
                    controller.notice.value = null
                    return
                }
                show(
                    host.getString(R.string.update_available, info.label),
                    listOf(host.getString(R.string.update_ready), info.notesFor(host.resources.configuration.locales[0].language))
                        .filter(String::isNotBlank).joinToString("\n\n"),
                    R.string.update_now, controller::updateNow,
                )
            }
            Notice.PERMISSION -> show(
                host.getString(R.string.update_allow_title), host.getString(R.string.update_allow),
                R.string.update_open_settings, ::openPermission,
            )
            Notice.ERROR -> {
                controller.notice.value = null
                if (!inSettings) {
                    Toast.makeText(host, state.error?.message ?: R.string.update_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openPermission() {
        controller.openingSettings()
        val settings = Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
        val choices = listOf(
            Intent(settings, Uri.fromParts("package", host.packageName, null)),
            Intent(settings),
            Intent(Settings.ACTION_SECURITY_SETTINGS),
        )
        for (intent in choices) {
            try {
                host.startActivity(intent)
                return
            } catch (_: RuntimeException) {

            }
        }
        controller.settingsUnavailable()
    }

    private fun show(title: String, description: String, action: Int, accept: () -> Unit) {
        val view = DialogUpdateBinding.inflate(host.layoutInflater)
        val window = Dialog(host)
        dialog = window
        window.requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setContentView(view.root)
        window.window?.setBackgroundDrawable(ColorDrawable(host.getColor(R.color.tv_bg_elevated)))
        view.updateTitle.text = title
        view.updateMessage.text = description
        view.updateAction.setText(action)
        view.updateAction.setOnClickListener { window.dismiss(); accept() }
        view.updateLater.setOnClickListener { window.cancel() }
        window.setOnCancelListener { controller.later() }
        window.show()
        val metrics = host.resources.displayMetrics
        window.window?.setLayout(minOf((metrics.widthPixels * .9).toInt(), (620 * metrics.density).toInt()),
            ViewGroup.LayoutParams.WRAP_CONTENT)
        view.updateAction.requestFocus()
    }
}
