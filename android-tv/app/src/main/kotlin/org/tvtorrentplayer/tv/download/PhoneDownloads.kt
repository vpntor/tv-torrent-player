package org.tvtorrentplayer.tv.download

import android.widget.Toast
import androidx.lifecycle.Lifecycle
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.series.SeriesMetadataReader
import org.tvtorrentplayer.tv.series.TorrentMetadata

internal enum class PhoneDownloadStatus(val message: Int) {
    PREPARING(R.string.phone_download_preparing),
    ADDED(R.string.phone_download_added),
    EXISTS(R.string.phone_download_exists),
    BUFFER(R.string.details_download_using_space),
    NO_METADATA(R.string.phone_download_metadata),
    NO_VIDEO(R.string.phone_download_video),
    BAD_FILE(R.string.phone_download_link),
    SPACE(R.string.details_download_space),
    USB(R.string.storage_missing),
    LARGE(R.string.storage_large),
    FAILED(R.string.details_download_failed),
}

internal class PhoneDownloads(private val app: TvApplication) {
    private val results = linkedMapOf<String, PhoneDownloadStatus>()
    private var active: Pair<PhoneTorrentLink, String>? = null

    fun status(ticket: String) = results[ticket]

    fun enqueue(link: PhoneTorrentLink): String? {

        active?.let { (previous, ticket) ->
            val same = when (link) {
                is PhoneTorrentLink.Magnet -> (previous as? PhoneTorrentLink.Magnet)?.hash == link.hash
                is PhoneTorrentLink.Direct -> (previous as? PhoneTorrentLink.Direct)?.url == link.url
            }
            return ticket.takeIf { same }
        }
        val ticket = UUID.randomUUID().toString()
        val hash = (link as? PhoneTorrentLink.Magnet)?.hash
        val work = TransferWork(
            hash?.let(::downloadUrl) ?: "tvtp://import/$ticket", null, deleting = false, fromPhone = true,
        )
        val job = app.transferQueue.submitBatch(setOf(work)) {
            try {
                withContext(Dispatchers.IO) { prepare(link) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PhoneDownloadStatus.FAILED
            }
        } ?: return null
        active = link to ticket
        if (results.size >= 8) results.remove(results.keys.first())
        results[ticket] = PhoneDownloadStatus.PREPARING
        app.applicationScope.launch {
            val result = job.await()
            results[ticket] = result
            active = null
            val activity = app.activityTracker.currentMainActivity()
            if (activity?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
                Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
            }
        }
        return ticket
    }

    private suspend fun prepare(link: PhoneTorrentLink): PhoneDownloadStatus {
        val reader = SeriesMetadataReader(app)
        val metadata: TorrentMetadata
        val magnet: String
        when (link) {
            is PhoneTorrentLink.Magnet -> {
                magnet = link.uri

                val saved = app.localLibrary.entryWithMetadata(link.hash)
                metadata = try {
                    saved?.let { reader.saved(link.hash, File(it.torrentPath)) }
                } catch (_: IOException) {
                    null
                } ?: reader.read(magnet) ?: return PhoneDownloadStatus.NO_METADATA
                if (metadata.infoHash != link.hash) return PhoneDownloadStatus.FAILED
            }
            is PhoneTorrentLink.Direct -> {
                val bytes = DirectTorrentFile.fetch(link.url) ?: return PhoneDownloadStatus.BAD_FILE
                val parsed = reader.fromFile(bytes) ?: return PhoneDownloadStatus.BAD_FILE
                metadata = parsed.first
                magnet = parsed.second
            }
        }
        val hash = metadata.infoHash
        val name = (link as? PhoneTorrentLink.Magnet)?.name
        val title = phoneVideoTitle(metadata.files, name) ?: return PhoneDownloadStatus.NO_VIDEO
        val copies = app.localLibrary.catalog().forHash(hash)
        if (app.storageChoice != "home_node" && copies.isNotEmpty()) {
            val saved = app.localLibrary.savedIndexes(hash)
            if (metadata.files.all { it.index in saved }) return PhoneDownloadStatus.EXISTS
        }

        val url = copies.firstOrNull { it.releaseUrl.isNotBlank() }?.releaseUrl ?: downloadUrl(hash)
        val started = ReleaseTransfers(app).download(
            magnet, hash, title, metadata.torrentBytes, metadata.files, emptyList(),
            DownloadScopeKind.ALL, season = null, episodeFileIndex = null, releaseUrl = url,
        )
        return when (started.failure) {
            null -> if (started.usingFreeSpace) PhoneDownloadStatus.BUFFER else PhoneDownloadStatus.ADDED
            TransferFailure.SPACE, TransferFailure.USB_SPACE -> PhoneDownloadStatus.SPACE
            TransferFailure.LARGE_FILE -> PhoneDownloadStatus.LARGE
            TransferFailure.USB_MISSING -> PhoneDownloadStatus.USB
            else -> PhoneDownloadStatus.FAILED
        }
    }
}
