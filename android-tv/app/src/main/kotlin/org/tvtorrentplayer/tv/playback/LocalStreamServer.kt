package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import com.frostwire.jlibtorrent.TorrentInfo
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class LocalStreamServer(
    private val session: TorrentPlaySession,
) {
    private var engine: ApplicationEngine? = null
    private val stopped = AtomicBoolean(false)
    private val subtitleTokens = ConcurrentHashMap<String, SubtitleRoute>()
    private var slices: List<PlaybackChain.Slice> = emptyList()

    data class SubtitleRoute(
        val fileIndex: Int,
        val mimeType: String,
    )

    fun registerSubtitleFile(fileIndex: Int, mimeType: String): String {
        val token = UUID.randomUUID().toString()
        subtitleTokens[token] = SubtitleRoute(fileIndex, mimeType)
        return token
    }

    fun subtitleUrl(baseStreamUrl: String, token: String): String {
        val root = streamRoot(baseStreamUrl)
        return "$root/subs/$token"
    }

    fun playbackUrls(baseStreamUrl: String): List<String> {
        val root = streamRoot(baseStreamUrl)
        val count = slices.size.coerceAtLeast(1)
        return PlaybackChain.playbackPaths(count).map { path -> root + path }
    }

    private fun streamRoot(baseStreamUrl: String): String =
        baseStreamUrl.substringBefore("/stream").substringBefore("/file/").trimEnd('/')

    fun start(): String {
        val torrentInfo: TorrentInfo = session.torrentInfo
        slices = PlaybackChain.build(
            session.playChain.ifEmpty { listOf(session.selectedFile) },
        ) { index -> torrentInfo.files().fileOffset(index) }
        val saveDir = session.saveDir
        val handle = session.handle

        val probe = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val port = probe.localPort
        probe.close()
        diagnostic { Log.i(TAG, "binding stream server on $port") }
        val started = embeddedServer(CIO, host = "127.0.0.1", port = port) {
            routing {
                get("/stream") {
                    serveSlice(call, 0, torrentInfo, saveDir, handle)
                }
                get("/file/{index}") {
                    val index = call.parameters["index"]?.toIntOrNull()
                    if (index == null) {
                        call.response.status(HttpStatusCode.NotFound)
                        return@get
                    }
                    serveSlice(call, index, torrentInfo, saveDir, handle)
                }
                get("/subs/{token}") {
                    val token = call.parameters["token"] ?: run {
                        call.response.status(HttpStatusCode.NotFound)
                        return@get
                    }
                    val route = subtitleTokens[token] ?: run {
                        call.response.status(HttpStatusCode.NotFound)
                        return@get
                    }
                    val files = torrentInfo.files()
                    val subSize = files.fileSize(route.fileIndex)
                    call.response.headers.append(HttpHeaders.ContentLength, subSize.toString())
                    call.response.headers.append(HttpHeaders.ContentType, route.mimeType)
                    call.respondOutputStream {
                        streamRange(
                            torrentInfo = torrentInfo,
                            fileIndex = route.fileIndex,
                            saveDir = saveDir,
                            handle = handle,
                            start = 0,
                            length = subSize,
                            output = this,
                        )
                    }
                }
            }
        }
        engine = started
        started.start(wait = false)
        val readyDeadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < readyDeadline) {
            val open = runCatching {
                java.net.Socket("127.0.0.1", port).close()
            }.isSuccess
            if (open) break
            Thread.sleep(50)
        }
        val url = "http://127.0.0.1:$port/stream"
        diagnostic { Log.i(TAG, "Stream server started") }
        return url
    }

    fun stop() {
        if (stopped.compareAndSet(false, true)) {
            runBlocking {
                engine?.stop(gracePeriodMillis = 200, timeoutMillis = 2000)
            }
            engine = null
            subtitleTokens.clear()
        }
    }

    private fun parseRange(header: String?, fileSize: Long): Pair<Long, Long> {
        if (header == null || !header.startsWith("bytes=")) {
            return 0L to (fileSize - 1).coerceAtLeast(0)
        }
        val spec = header.removePrefix("bytes=").split("-", limit = 2)
        val start = spec.getOrNull(0)?.toLongOrNull() ?: 0L
        val end = spec.getOrNull(1)?.takeIf { it.isNotBlank() }?.toLongOrNull() ?: (fileSize - 1)
        return start.coerceAtLeast(0) to end.coerceAtMost(fileSize - 1).coerceAtLeast(start)
    }

    private suspend fun serveSlice(
        call: io.ktor.server.application.ApplicationCall,
        index: Int,
        torrentInfo: TorrentInfo,
        saveDir: File,
        handle: com.frostwire.jlibtorrent.TorrentHandle,
    ) {
        val slice = slices.getOrNull(index) ?: run {
            call.response.status(HttpStatusCode.NotFound)
            return
        }
        val range = call.request.headers[HttpHeaders.Range]
        diagnostic { Log.i(TAG, "stream request file=$index bytes=${slice.size} range=$range") }
        val (start, endInclusive) = parseRange(range, slice.size)
        val contentLength = endInclusive - start + 1
        if (range != null) {
            call.response.headers.append(
                HttpHeaders.ContentRange,
                "bytes $start-$endInclusive/${slice.size}",
            )
            call.response.status(HttpStatusCode.PartialContent)
        }
        call.response.headers.append(HttpHeaders.AcceptRanges, "bytes")
        call.response.headers.append(HttpHeaders.ContentLength, contentLength.toString())

        val followsPicture = start == 0L || start < slice.size - PlaybackTuning.STREAM_EDGE_BYTES
        call.respondOutputStream {
            streamRange(
                torrentInfo = torrentInfo,
                fileIndex = slice.index,
                saveDir = saveDir,
                handle = handle,
                start = start,
                length = contentLength,
                output = this,
                logicalOrigin = slice.logicalStart,
                followsPicture = followsPicture,
            )
        }
    }

    private fun streamRange(
        torrentInfo: TorrentInfo,
        fileIndex: Int,
        saveDir: File,
        handle: com.frostwire.jlibtorrent.TorrentHandle,
        start: Long,
        length: Long,
        output: java.io.OutputStream,
        logicalOrigin: Long = 0L,
        followsPicture: Boolean = false,
    ) {
        val files = torrentInfo.files()
        val relativeName = files.filePath(fileIndex)
        var dataFile = File(saveDir, relativeName)
        val partBytes = session.partBytes
        var currentPart = -1
        var reader: RandomAccessFile? = null
        var verifiedPiece = -1
        var remaining = length
        var offset = start
        var shortReadSince = 0L
        var missingSince = 0L
        val chunk = ByteArray(StreamChunks.MAX_CHUNK)
        val pieceLength = torrentInfo.pieceLength()
        val deadline = PlaybackPieceOrder.readDeadlineMs(followsPicture, start, length)
        val lastPiece = ((files.fileOffset(fileIndex) + files.fileSize(fileIndex) - 1) / pieceLength).toInt()
        val lead = minOf(PlaybackSeekPriority.urgentLead(pieceLength).toLong(), session.aheadBytes / (2L * pieceLength)).toInt()
        var lastUrgent = -1
        val ticket = if (followsPicture) session.pictureReads.open() else 0
        if (followsPicture) {
            if (session.pictureReads.superseded(ticket)) return
            val logical = logicalOrigin + start
            if (PlaybackSeekPriority.acceptRange(
                    session.playbackByte, logical, session.seekLockByte, session.pictureReads.superseded(ticket),
                )) {
                diagnostic { Log.i(TAG, "picture read moves window to $logical") }
                session.onPictureRead?.invoke(logical, ticket)
            }
        }
        try {
            while (remaining > 0 && !stopped.get()) {
                if (followsPicture && session.pictureReads.superseded(ticket)) {
                    diagnostic { Log.i(TAG, "dropped superseded read at $offset") }
                    return
                }
                val mapped = torrentInfo.mapFile(fileIndex, offset, 1)
                val piece = mapped.piece()

                if (piece in session.evictedPieces) {
                    verifiedPiece = -1
                    val recheckDeadline = System.currentTimeMillis() + PlaybackTuning.STREAM_READ_TIMEOUT_MS
                    while (piece in session.evictedPieces && !stopped.get()) {
                        if (followsPicture && session.pictureReads.superseded(ticket)) return
                        if (session.claimEvictedRecheck(piece)) diagnostic { Log.i(TAG, "rechecking dropped range at $piece") }
                        if (System.currentTimeMillis() > recheckDeadline) throw java.io.IOException("Recheck timed out at $piece")
                        Thread.sleep(150)
                        session.refreshStatus()
                    }
                    if (stopped.get() || (followsPicture && session.pictureReads.superseded(ticket))) return
                }
                val waitStart = System.currentTimeMillis()
                var lastWaitLog = 0L

                val snapshot = session.publishedStatus?.pieces()
                val verified = piece !in session.evictedPieces && (piece == verifiedPiece ||
                    (snapshot != null && piece in 0 until snapshot.size() && snapshot.getBit(piece)))

                if (followsPicture && piece != lastUrgent && PlaybackSeekPriority.urgentRead(
                        logicalOrigin + offset, session.playbackByte, session.mediaReadByte,
                        session.seekLockByte, session.pictureReads.superseded(ticket),
                    )) {
                    lastUrgent = piece
                    for (p in piece..minOf(lastPiece, piece + lead)) {
                        if (p in session.evictedPieces) continue
                        if (snapshot != null && p in 0 until snapshot.size() && snapshot.getBit(p)) continue
                        handle.setPieceDeadline(p, (p - piece) * 100)
                    }
                }

                if (!verified && !followsPicture && !stopped.get()) handle.setPieceDeadline(piece, deadline)
                while (!verified && !stopped.get() && !handle.havePiece(piece)) {
                    if (followsPicture && session.pictureReads.superseded(ticket)) {
                        diagnostic { Log.i(TAG, "dropped superseded read at $offset") }
                        return
                    }

                    val logical = logicalOrigin + offset
                    val now = System.currentTimeMillis()
                    if (now - lastWaitLog > 5_000) {
                        if (!followsPicture || PlaybackSeekPriority.urgentRead(
                                logical, session.playbackByte, session.mediaReadByte,
                                session.seekLockByte, session.pictureReads.superseded(ticket),
                            )) {
                            handle.setPieceDeadline(piece, deadline)
                        }
                        lastWaitLog = now
                        val st = session.publishedStatus
                        diagnostic { Log.i(TAG, "waiting piece=$piece offset=$offset peers=${st?.numPeers()} rate=${st?.downloadRate()}") }
                    }
                    if (System.currentTimeMillis() - waitStart > PlaybackTuning.STREAM_READ_TIMEOUT_MS) {
                        throw java.io.IOException("Timed out waiting for piece $piece at offset $offset")
                    }
                    Thread.sleep(50)
                }
                if (stopped.get()) return
                if (verifiedPiece != piece && !session.disk.readable(piece)) {

                    if (!handle.isValid) return
                    Thread.sleep(50)
                    continue
                }
                if (followsPicture && session.pictureReads.superseded(ticket)) return
                verifiedPiece = piece
                if (partBytes > 0L) {
                    val part = (offset / partBytes).toInt()
                    if (part != currentPart) {
                        reader?.close()
                        reader = null
                        currentPart = part
                        dataFile = File(saveDir, org.tvtorrentplayer.tv.download.TorrentParts.path(fileIndex, part))
                    }
                }
                val physicalOffset = if (partBytes > 0L) offset % partBytes else offset
                if (reader == null && !dataFile.exists()) {
                    if (missingSince == 0L) missingSince = System.currentTimeMillis()
                    if (followsPicture && session.pictureReads.superseded(ticket)) return
                    if (System.currentTimeMillis() - missingSince > PlaybackTuning.STREAM_READ_TIMEOUT_MS) {
                        throw java.io.IOException("Data file missing for piece $piece at offset $offset")
                    }
                    Thread.sleep(100)
                    continue
                }
                missingSince = 0L

                val inPart = if (partBytes > 0) minOf(remaining, partBytes - physicalOffset) else remaining
                val chunkSize = StreamChunks.verifiedChunk(inPart, pieceLength, mapped.start())
                if (chunkSize == 0) break
                val raf = reader ?: RandomAccessFile(dataFile, "r").also { reader = it }
                val startRead = android.os.SystemClock.elapsedRealtime()
                raf.seek(physicalOffset)
                val read = raf.read(chunk, 0, chunkSize)
                val endRead = android.os.SystemClock.elapsedRealtime()

                if (followsPicture && endRead - startRead >= PlaybackReadBudget.SLOW_READ_MS) {
                    session.slowReadAtMs = endRead
                }
                if (piece in session.evictedPieces) continue

                if (read > 0) {
                    shortReadSince = 0L
                    try {
                        output.write(chunk, 0, read)
                    } catch (e: java.io.IOException) {
                        diagnostic { Log.i(TAG, "Reader closed: ${e.javaClass.simpleName}") }
                        return
                    }
                    remaining -= read
                    offset += read
                    if (followsPicture && !session.pictureReads.superseded(ticket)) {
                        session.noteMediaRead(logicalOrigin + offset)
                    }
                } else {
                    val now = System.currentTimeMillis()
                    if (shortReadSince == 0L) {
                        shortReadSince = now
                        diagnostic {
                            Log.i(
                                TAG,
                                "piece $piece offset $offset read $read fileLen=${dataFile.length()} not ready",
                            )
                        }
                    }
                    if (followsPicture && session.pictureReads.superseded(ticket)) return
                    if (now - shortReadSince > PlaybackTuning.STREAM_READ_TIMEOUT_MS) {
                        throw java.io.IOException("Piece $piece at offset $offset is not readable")
                    }
                    Thread.sleep(50)
                }
            }
        } finally {
            reader?.close()
        }
    }

    companion object {
        private const val TAG = "LocalStreamServer"
    }
}
