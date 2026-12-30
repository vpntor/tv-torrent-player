package org.tvtorrentplayer.tv.playback

import androidx.media3.common.util.ParsableByteArray
import java.io.File
import java.io.FileOutputStream

internal class DvdAc3Elementary {
    var streamId: Int = UNSET
        private set

    fun take(payload: ByteArray): ByteArray? {
        if (payload.size >= 2 && payload[0] == SYNC_0 && payload[1] == SYNC_1) return payload
        if (payload.isEmpty()) return null
        val sub = payload[0].toInt() and 0xFF
        if (sub in AC3_FIRST..AC3_LAST && payload.size >= HEADER_BYTES) {
            if (streamId == UNSET) {
                if (!hasDialogueSync(payload)) return null
                streamId = sub
                Ac3DecoderFeed.streamId = sub
                ac3Log("ac3 dialogue stream=0x${sub.toString(16)}")
            }
            if (sub != streamId) return null
            return payload.copyOfRange(HEADER_BYTES, payload.size)
        }
        if (sub in SUBPICTURE_FIRST..SUBPICTURE_LAST ||
            sub in DTS_FIRST..DTS_LAST ||
            sub in LPCM_FIRST..LPCM_LAST
        ) {
            return null
        }
        return null
    }

    private fun hasDialogueSync(payload: ByteArray): Boolean {
        val pointer = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
        val at = pointer + HEADER_BYTES - 1
        if (at + 5 >= payload.size) return false
        if (payload[at] != SYNC_0 || payload[at + 1] != SYNC_1) return false
        val fscod = (payload[at + 4].toInt() and 0xC0) ushr 6
        val frmsizecod = payload[at + 4].toInt() and 0x3F
        val bsid = (payload[at + 5].toInt() and 0xF8) ushr 3
        return fscod != 3 && frmsizecod <= 37 && bsid <= 16
    }

    private companion object {
        const val UNSET = -1
        const val HEADER_BYTES = 4
        const val SYNC_0: Byte = 0x0B
        const val SYNC_1: Byte = 0x77
        const val AC3_FIRST = 0x80
        const val AC3_LAST = 0x87
        const val SUBPICTURE_FIRST = 0x20
        const val SUBPICTURE_LAST = 0x3F
        const val DTS_FIRST = 0x88
        const val DTS_LAST = 0x8F
        const val LPCM_FIRST = 0xA0
        const val LPCM_LAST = 0xA7
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object Ac3DecoderFeed {
    var streamId: Int = -1
    private var logged = 0
    private var captured = 0
    private var head0 = -1
    private var head1 = -1
    private var stream: FileOutputStream? = null

    fun arm(file: File?) {
        streamId = -1
        logged = 0
        captured = 0
        head0 = -1
        head1 = -1
        runCatching { stream?.close() }
        stream = null
        if (file == null) return
        stream = runCatching {
            file.parentFile?.mkdirs()
            FileOutputStream(file, false)
        }.getOrNull()
    }

    fun observe(data: ParsableByteArray, length: Int) {
        if (length <= 0) return
        val pos = data.position
        val bytes = data.data
        if (head0 < 0 && pos < bytes.size) head0 = bytes[pos].toInt() and 0xFF
        if (head1 < 0 && pos + 1 < bytes.size && length >= 2) head1 = bytes[pos + 1].toInt() and 0xFF
        val out = stream ?: return
        if (captured >= CAPTURE_LIMIT) return
        val n = minOf(length, CAPTURE_LIMIT - captured)
        runCatching {
            out.write(bytes, pos, n)
            out.flush()
            captured += n
        }
    }

    fun noteFrame(size: Int) {
        val sync0 = head0
        val sync1 = head1
        head0 = -1
        head1 = -1
        if (logged >= FRAME_LOG_LIMIT) return
        logged++
        val id = if (streamId < 0) "unset" else "0x${streamId.toString(16)}"
        ac3Log("ac3 frame stream=$id size=$size sync=%02x%02x".format(sync0, sync1))
    }

    private const val CAPTURE_LIMIT = 64 * 1536
    private const val FRAME_LOG_LIMIT = 5
}
