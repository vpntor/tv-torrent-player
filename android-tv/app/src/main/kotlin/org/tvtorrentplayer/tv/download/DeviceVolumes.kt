package org.tvtorrentplayer.tv.download

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File

data class LocalSpace(val tv: Long, val usb: Long?, val usbMounted: Boolean = usb != null)

internal data class MediaDestination(val target: SaveTarget, val root: File?) {
    companion object {

        fun choose(
            stored: String?,
            playback: Boolean,
            tv: File,
            usb: File?,
            usbMounted: Boolean,
            tvWindowFits: Boolean = true,
        ): MediaDestination {
            val mounted = usb != null || usbMounted
            val target = if (playback) SaveTargetChoice.playback(stored, mounted, tvWindowFits)
                else SaveTargetChoice.resolve(stored, mounted)
            val root = when (target) {
                SaveTarget.TV -> tv
                SaveTarget.USB -> usb
                SaveTarget.HOME_NODE -> null
            }
            return MediaDestination(target, root)
        }
    }
}

object DeviceVolumes {
    suspend fun space(context: Context): LocalSpace = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val usb = usbRoot(context)
        LocalSpace(freeBytes(tvRoot(context)), usb?.let(::freeBytes), usb != null || hasMountedUsb(context))
    }

    fun tvRoot(context: Context): File = context.filesDir

    fun usbRoot(context: Context): File? = runCatching {
        context.getExternalFilesDirs(null).filterNotNull()
            .filter { dir ->
                Environment.isExternalStorageRemovable(dir) &&
                    Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED &&
                    dir.isDirectory && dir.canWrite()
            }
            .maxByOrNull(::freeBytes)
    }.getOrNull()

    private fun hasMountedUsb(context: Context): Boolean =
        context.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty().any {
            it.isRemovable && (it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY)
        }

    internal fun destination(
        context: Context,
        stored: String?,
        playback: Boolean,
        tvWindowFits: Boolean = true,
    ): MediaDestination {
        val choice = stored?.trim()
        val probeUsb = choice != "tv" && (choice != "home_node" || (playback && !tvWindowFits))
        val usb = if (probeUsb) usbRoot(context) else null
        return MediaDestination.choose(
            choice, playback, tvRoot(context), usb,
            usbMounted = probeUsb && usb == null && hasMountedUsb(context),
            tvWindowFits = tvWindowFits,
        )
    }

    fun writable(root: File): Boolean = runCatching {
        val probe = File.createTempFile("tvtp-", ".probe", root)
        try {
            probe.writeBytes(byteArrayOf(1))
            probe.length() == 1L
        } finally {
            probe.delete()
        }
    }.getOrDefault(false)

    fun allowsLargeFiles(context: Context, root: File): Boolean {
        if (root == context.filesDir) return true
        val volume = context.getSystemService(StorageManager::class.java)?.getStorageVolume(root)
        return volume?.uuid?.length?.let { it > 9 } == true
    }

    fun partBytes(context: Context, root: File, largest: Long, totalBytes: Long, v2: Boolean): Long? {
        if (root == context.filesDir || allowsLargeFiles(context, root)) return 0L
        return TorrentParts.fatLayout(largest, totalBytes, v2)
    }

    fun freeBytes(root: File): Long = runCatching {
        if (!root.isDirectory) return 0L
        StatFs(root.absolutePath).availableBytes
    }.getOrDefault(0L)
}
