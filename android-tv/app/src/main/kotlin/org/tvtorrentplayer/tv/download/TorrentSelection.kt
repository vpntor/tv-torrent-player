package org.tvtorrentplayer.tv.download

import com.frostwire.jlibtorrent.AddTorrentParams
import com.frostwire.jlibtorrent.Priority
import com.frostwire.jlibtorrent.SessionManager
import com.frostwire.jlibtorrent.TorrentHandle
import com.frostwire.jlibtorrent.TorrentInfo
import com.frostwire.jlibtorrent.swig.torrent_flags_t
import java.io.File

internal object TorrentSelection {
    fun add(
        manager: SessionManager,
        info: TorrentInfo,
        destination: File,
        files: Array<Priority>,
        flags: torrent_flags_t,
        checkpoint: File? = null,
    ) {
        require(files.size == info.numFiles())
        val params = checkpoint?.let { runCatching { AddTorrentParams.readResumeData(it.readBytes()) }.getOrNull() }
            ?: AddTorrentParams.createInstance()
        params.torrentInfo(info)
        params.savePath(destination.absolutePath)
        params.filePriorities(files)
        params.flags(params.flags().or_(flags))
        manager.swig().async_add_torrent(params.swig())
    }

    fun update(handle: TorrentHandle, files: Array<Priority>) {
        val current = handle.filePriorities()
        if (current.size != files.size || files.indices.any { (current[it] == Priority.IGNORE) != (files[it] == Priority.IGNORE) }) {
            handle.prioritizeFiles(files)
        }
    }
}
