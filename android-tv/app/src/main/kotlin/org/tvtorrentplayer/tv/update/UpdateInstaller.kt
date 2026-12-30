package org.tvtorrentplayer.tv.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import okio.ByteString.Companion.toByteString
import org.tvtorrentplayer.tv.TvApplication
import java.io.File
import java.util.zip.ZipFile

internal class UpdateInstaller(private val app: TvApplication) {
    private val manager = app.packageManager
    private val installer = manager.packageInstaller

    fun permitted() = runCatching { manager.canRequestPackageInstalls() }.getOrDefault(false)

    private fun PackageInfo.signers() =
        signingInfo?.apkContentsSigners.orEmpty().map { it.toByteArray().toByteString().sha256().hex() }.toSet()

    @Suppress("DEPRECATION")
    fun inspect(apk: File, release: ReleaseInfo) {
        verifyUpdate(apk.isFile && apk.length() == release.sizeBytes && app.packageName == release.applicationId)
        val current = manager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val archive = manager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            ?: throw UpdateException(UpdateError.INVALID)
        val info = archive.applicationInfo ?: throw UpdateException(UpdateError.INVALID)
        val abis = ZipFile(apk).use { zip ->
            Build.SUPPORTED_ABIS.filter { zip.getEntry("lib/$it/libjlibtorrent.so") != null }.toSet()
        }
        ArchiveIdentity(
            archive.packageName, archive.longVersionCode, archive.versionName, info.minSdkVersion, archive.signers(),
            (info.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0, abis,
        ).verify(release, current.longVersionCode, current.signers(), Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList())
    }

    fun abandon(id: Int) {
        if (id >= 0) runCatching { installer.abandonSession(id) }
    }

    fun cleanAbandoned() {

        runCatching {
            installer.mySessions.filter { it.appPackageName == app.packageName }.forEach { abandon(it.sessionId) }
        }
    }

    fun install(
        apk: File,
        release: ReleaseInfo,
        automatic: Boolean,
        rememberSession: (Int) -> Unit,
        ensureIdle: () -> Unit,
    ) {
        ensureIdle()
        if (!permitted()) throw UpdateException(UpdateError.PERMISSION)
        inspect(apk, release)
        UpdatePolicy.checkSpace(app.localLibrary.unreserved(app.filesDir), release.sizeBytes, downloading = false)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            setSize(release.sizeBytes)
            if (Build.VERSION.SDK_INT >= 31) {
                setRequireUserAction(
                    if (automatic) PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                    else PackageInstaller.SessionParams.USER_ACTION_REQUIRED,
                )
            }
        }
        val id = installer.createSession(params)
        var committed = false
        try {
            rememberSession(id)
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0L, release.sizeBytes).use { output ->
                    apk.inputStream().use { copyVerified(it, output, release) {} }
                    session.fsync(output)
                }

                val result = Intent(app, InstallResultReceiver::class.java).setAction(resultAction(app, id))
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(app, id, result, flags)
                if (!permitted()) throw UpdateException(UpdateError.PERMISSION)
                ensureIdle()
                session.commit(callback.intentSender)
                committed = true
            }
        } finally {
            if (!committed) abandon(id)
        }
    }
}

private fun resultAction(context: Context, id: Int) = "${context.packageName}.UPDATE_STATUS.$id"

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (id < 0 || intent.action != resultAction(context, id)) return
        TvApplication.from(context).updates.onInstallResult(id, intent)
    }
}
