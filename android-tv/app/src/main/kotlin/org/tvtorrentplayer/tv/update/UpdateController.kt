package org.tvtorrentplayer.tv.update

import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.UpdateSettings
import java.io.File
import java.io.IOException

internal enum class Phase { DISABLED, IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, WAITING, READY, INSTALLING, ERROR }
internal data class UpdateState(
    val phase: Phase,
    val release: ReleaseInfo? = null,
    val progress: Int = 0,
    val error: UpdateError? = null,
)

internal enum class Notice { READY, PERMISSION, CONFIRM, INSTALLED, ERROR }
private class Busy : Exception()

internal class UpdateController(private val app: TvApplication) {
    private val scope = app.applicationScope
    private val client = app.getString(R.string.update_repository).takeIf { it.isNotBlank() }?.let { ReleaseClient(it) }
    private val installer = UpdateInstaller(app)
    private val journal = UpdateJournal(app)
    private val directory = File(app.cacheDir, "release-update")
    private val apk = File(directory, "verified.apk")
    private val ui = MutableStateFlow(UpdateState(if (client == null) Phase.DISABLED else Phase.IDLE))
    val state = ui.asStateFlow()
    val options = MutableStateFlow(UpdateSettings())
    val notice = MutableStateFlow<Notice?>(null)
    private var worker: Job? = null
    private var whenIdle: Job? = null
    private var watchdog: Job? = null
    private var confirmation: Intent? = null
    private var confirmationOpened = false
    private var started = false
    private var manualDownload = false
    @Volatile private var foreground = false
    @Volatile private var lastInput = 0L

    fun userInput() { lastInput = SystemClock.elapsedRealtime() }

    fun background() {
        foreground = false
        whenIdle?.cancel()
        if (notice.value == Notice.READY) notice.value = null
    }

    fun foreground() {
        foreground = true
        userInput()
        if (client == null) return
        if (confirmationOpened) {

            watchSession(3_000L)
            return
        }
        if (ui.value.phase == Phase.INSTALLING) {
            if (confirmation == null && journal.sessionId >= 0) watchSession(120_000L)
            return
        }
        if (worker?.isCompleted == false) return
        work {
            if (!started) {
                options.value = app.settingsRepository.updateSettings.first()
                restore()
                started = true
            }
            val candidate = ui.value.release
            if (journal.takePermissionRequest() && candidate != null && apk.isFile) {
                if (installer.permitted()) install(candidate, automatic = false)
                else installFailed(UpdateError.PERMISSION)
            } else if (options.value.automaticChecks && journal.checkDue()) {
                discover()
            }
        }
    }

    private suspend fun restore() {
        val replaced = journal.installed()
        val candidate = journal.candidate()
        val interrupted = journal.sessionId
        withContext(Dispatchers.IO) {
            installer.cleanAbandoned()
            File(directory, "download.part.apk").delete()
            if (candidate == null || apk.length() != candidate.sizeBytes) apk.delete()
        }
        journal.clearSession()
        if (candidate != null) {
            ui.value = UpdateState(if (apk.isFile) Phase.READY else Phase.AVAILABLE, candidate)
            if (interrupted >= 0) installFailed(UpdateError.CANCELLED)
        }
        if (replaced) notice.value = Notice.INSTALLED
    }

    fun changeOptions(next: UpdateSettings) {
        val previous = options.value
        options.value = next
        scope.launch {
            try {
                app.settingsRepository.setUpdateSettings(next)
            } catch (_: IOException) {

                if (options.value == next) {
                    options.value = previous
                    ui.value = ui.value.copy(error = UpdateError.SPACE)
                    schedule()
                }
            }
        }
        if (!next.automaticChecks || !next.backgroundDownload) {
            if (!manualDownload && ui.value.phase in listOf(Phase.DOWNLOADING, Phase.WAITING)) cancel()
            if (!next.automaticChecks && notice.value == Notice.READY) notice.value = null
        }
        schedule()
    }

    fun check() = work { discover() }

    fun download() = work {
        val candidate = ui.value.release ?: return@work
        manualDownload = true
        fetch(candidate)
    }

    fun later() {
        ui.value.release?.let { journal.defer(it.versionCode) }
        whenIdle?.cancel()
        notice.value = null
    }

    fun cancel() {
        if (ui.value.phase !in listOf(Phase.CHECKING, Phase.DOWNLOADING, Phase.WAITING)) return
        later()
        worker?.cancel()
        client?.cancel()
        manualDownload = false
        val release = ui.value.release
        ui.value = UpdateState(when {
            release == null -> Phase.IDLE
            apk.isFile -> Phase.READY
            else -> Phase.AVAILABLE
        }, release)
    }

    fun updateNow() {
        if (ui.value.phase != Phase.READY) return
        later()
        if (!installer.permitted()) {
            notice.value = Notice.PERMISSION
        } else {
            work { ui.value.release?.let { install(it, automatic = false) } }
        }
    }

    fun openingSettings() {
        notice.value = null
        journal.requestPermission()
    }

    fun settingsUnavailable() {
        journal.takePermissionRequest()
        installFailed(UpdateError.PERMISSION)
    }

    private fun work(block: suspend () -> Unit) {
        if (client == null || worker?.isCompleted == false || ui.value.phase == Phase.INSTALLING) return
        whenIdle?.cancel()
        worker = scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Busy) {
                val release = ui.value.release
                if (apk.isFile) {
                    ui.value = UpdateState(Phase.READY, release, error = UpdateError.BUSY)
                    if (foreground && !options.value.installWhenIdle) notice.value = Notice.ERROR
                } else ui.value = UpdateState(Phase.WAITING, release)
                journal.clearSession()
            } catch (e: Exception) {
                val installing = ui.value.phase == Phase.INSTALLING
                if (ui.value.phase == Phase.CHECKING) withContext(Dispatchers.IO) { journal.checkFailed() }

                if (ui.value.phase == Phase.DOWNLOADING) withContext(Dispatchers.IO) { journal.downloadFailed() }
                val error = when {
                    e is UpdateException -> e.problem
                    installing -> UpdateError.INSTALL
                    e is IOException -> UpdateError.NETWORK
                    else -> UpdateError.INVALID
                }
                if (installing) installFailed(error)
                else ui.value = UpdateState(Phase.ERROR, ui.value.release, error = error)
            } finally {
                schedule()
            }
        }
    }

    private suspend fun discover() {
        val cached = ui.value.release
        ui.value = UpdateState(Phase.CHECKING, cached)
        val result = withContext(Dispatchers.IO) {
            journal.checking()
            client!!.latest(app.packageName, BuildConfig.VERSION_CODE.toLong(), Build.VERSION.SDK_INT)
        }
        withContext(Dispatchers.IO) {
            if (result != cached) apk.delete()
            journal.remember(result)
        }
        manualDownload = false
        ui.value = when {
            result == null -> UpdateState(Phase.CURRENT)
            apk.isFile -> UpdateState(Phase.READY, result)
            else -> UpdateState(Phase.AVAILABLE, result)
        }
    }

    private suspend fun fetch(release: ReleaseInfo) {
        ui.value = UpdateState(Phase.DOWNLOADING, release)
        for (attempt in 0..2) {
            try {
                withContext(Dispatchers.IO) {
                    val context = currentCoroutineContext()
                    if (app.busyForUpdate()) throw Busy()
                    var nextProbe = 0L
                    client!!.download(release, directory, { app.localLibrary.unreserved(app.filesDir) }, {
                        context.ensureActive()
                        installer.inspect(it, release)
                        context.ensureActive()
                    }) { percent ->
                        context.ensureActive()
                        val now = SystemClock.elapsedRealtime()
                        if (app.playbackInProgress.get() || (now >= nextProbe && app.busyForUpdate())) throw Busy()
                        if (now >= nextProbe) nextProbe = now + 1_000L

                        ui.update { state ->
                            if (state.phase == Phase.DOWNLOADING) state.copy(progress = percent) else state
                        }
                    }
                }
                ui.value = UpdateState(Phase.READY, release)
                return
            } catch (e: IOException) {
                if (e is UpdateException || attempt == 2) throw e
                delay(if (attempt == 0) 2_000L else 8_000L)
            }
        }
    }

    private fun schedule() {
        whenIdle?.cancel()
        if (!foreground || !started || notice.value != null) return
        val current = ui.value
        val release = current.release ?: return
        val settings = options.value
        val background = settings.automaticChecks && settings.backgroundDownload
        val resume = current.phase == Phase.WAITING && manualDownload
        if (!resume && (!settings.automaticChecks || journal.deferred(release.versionCode))) return
        val download = resume || (background && current.phase in listOf(Phase.AVAILABLE, Phase.WAITING))
        if (!download && current.phase != Phase.READY) return
        val automatic = UpdatePolicy.automatic(Build.VERSION.SDK_INT, settings.installWhenIdle, installer.permitted())
        whenIdle = scope.launch {
            do {
                delay(if (current.phase == Phase.WAITING) 5_000L else 500L)
                val busy = withContext(Dispatchers.IO) { runCatching { app.busyForUpdate() }.getOrDefault(true) }
                if (busy) delay(5_000L)
            } while (busy && isActive)
            if (!foreground || ui.value != current || worker?.isCompleted == false) return@launch
            when {
                download -> work { fetch(release) }
                automatic -> {
                    while (!idleLongEnough()) delay(2_000L)
                    work { install(release, automatic = true) }
                }
                else -> notice.value = Notice.READY
            }
        }
    }

    private fun idleLongEnough() = SystemClock.elapsedRealtime() - lastInput >= 60_000L

    private suspend fun install(release: ReleaseInfo, automatic: Boolean) {
        ui.value = UpdateState(Phase.INSTALLING, release)
        withContext(Dispatchers.IO) {
            installer.install(apk, release, automatic, { journal.sessionCreated(it, release.versionCode) }) {
                if (app.busyForUpdate() || !foreground ||
                    automatic && (!options.value.automaticChecks || !options.value.installWhenIdle ||
                        !idleLongEnough())) throw Busy()
            }
        }
        if (ui.value.phase == Phase.INSTALLING) watchSession(120_000L)
    }

    private fun watchSession(timeout: Long) {
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(timeout)
            if (foreground && journal.sessionId >= 0) installFailed(UpdateError.CANCELLED)
        }
    }

    @Suppress("DEPRECATION")
    fun onInstallResult(id: Int, intent: Intent) {
        if (id != journal.sessionId) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirmation == null) return installFailed(UpdateError.INSTALL)
                ui.value = UpdateState(Phase.INSTALLING, journal.candidate())
                notice.value = Notice.CONFIRM
            }
            PackageInstaller.STATUS_SUCCESS -> {

                journal.clearSession()
                apk.delete()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> installFailed(UpdateError.CANCELLED)
            PackageInstaller.STATUS_FAILURE_STORAGE -> installFailed(UpdateError.SPACE)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> installFailed(UpdateError.PERMISSION)
            else -> installFailed(UpdateError.INSTALL)
        }
    }

    suspend fun takeConfirmation(): Intent? {
        if (!foreground || notice.value != Notice.CONFIRM) return null
        val busy = withContext(Dispatchers.IO) { runCatching { app.busyForUpdate() }.getOrDefault(true) }
        if (!foreground || notice.value != Notice.CONFIRM) return null
        if (busy) {
            installFailed(UpdateError.CANCELLED)
            return null
        }
        confirmationOpened = true
        notice.value = null
        return confirmation.also { confirmation = null }
    }

    fun installFailed(error: UpdateError) {
        watchdog?.cancel()
        val id = journal.sessionId
        journal.clearSession()
        if (id >= 0) scope.launch(Dispatchers.IO) { installer.abandon(id) }
        confirmationOpened = false
        confirmation = null
        val candidate = ui.value.release ?: journal.candidate()
        if (error == UpdateError.INVALID) apk.delete()
        candidate?.let { journal.defer(it.versionCode) }
        ui.value = UpdateState(if (candidate != null && apk.isFile) Phase.READY else Phase.ERROR, candidate, error = error)
        notice.value = Notice.ERROR
    }
}
