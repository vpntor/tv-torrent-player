package org.tvtorrentplayer.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.tvtorrentplayer.desktop.download.DownloadPhase
import org.tvtorrentplayer.desktop.download.DownloadsSnapshot

@Composable
fun DownloadsScreen(
    copy: DesktopCopy,
    status: String,
    snapshot: DownloadsSnapshot,
    notice: String?,
    onDelete: (String) -> Unit,
    onSettings: () -> Unit,
    hasTray: Boolean,
    onHide: () -> Unit,
) {
    val ink = MaterialTheme.colors.onSurface
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text(status, color = ink, style = MaterialTheme.typography.h6)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            when (snapshot.phase) {
                DownloadPhase.Stopped -> Text(copy.nodeStopped, color = ink)
                DownloadPhase.Loading -> Unit
                DownloadPhase.Unreachable -> Text(copy.nodeNotResponding, color = ink)
                DownloadPhase.Ready -> ReadyList(copy, snapshot, ink, onDelete)
            }
            if (notice != null) {
                Spacer(Modifier.height(12.dp))
                Text(notice, color = ink)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row {
            Button(onClick = onSettings) { Text(copy.settings) }
            Spacer(Modifier.width(12.dp))
            if (hasTray) Button(onClick = onHide) { Text(copy.hide) }
        }
    }
}

@Composable
private fun ReadyList(
    copy: DesktopCopy,
    snapshot: DownloadsSnapshot,
    ink: Color,
    onDelete: (String) -> Unit,
) {
    if (snapshot.freeText != null) Text(snapshot.freeText, color = ink)
    if (snapshot.storagePath != null) Text(snapshot.storagePath, color = ink)
    if (snapshot.freeText != null || snapshot.storagePath != null) Spacer(Modifier.height(12.dp))
    if (snapshot.rows.isEmpty()) {
        Text(copy.noDownloads, color = ink)
        return
    }
    snapshot.rows.forEach { row ->
        Text(row.title, color = ink)
        Text("${row.progressText} · ${row.stateText}", color = ink)
        Text(row.savePath, color = ink)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onDelete(row.infoHash) }) { Text(copy.deleteDownload) }
        Spacer(Modifier.height(16.dp))
    }
}
