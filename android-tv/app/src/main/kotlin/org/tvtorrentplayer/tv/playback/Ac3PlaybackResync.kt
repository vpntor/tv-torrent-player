package org.tvtorrentplayer.tv.playback

import org.tvtorrentplayer.tv.diagnostic
import android.util.Log
import android.util.SparseArray
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.DefaultExtractorsFactory
import java.util.ArrayDeque
import androidx.media3.extractor.ts.Ac3Extractor
import androidx.media3.extractor.ts.Ac3Reader
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.H262Reader
import androidx.media3.extractor.ts.PsExtractor
import androidx.media3.extractor.ts.TsExtractor
import androidx.media3.extractor.ts.TsPayloadReader
import java.lang.reflect.Field

@OptIn(UnstableApi::class)
internal object Ac3HeaderCrash {
    const val BITRATE_TABLE_LENGTH = 19
    private const val HEADER_BYTES = 128
    private const val MAX_RESYNCS_PER_PACKET = 8

    internal const val FRAME_DURATION_US = 32_000L

    internal const val REWIND_SLACK_US = 200_000L

    internal const val FORWARD_GAP_ABSORB_US = 300_000L

    fun keepsForwardGap(deltaUs: Long): Boolean =
        deltaUs > REWIND_SLACK_US && deltaUs <= FORWARD_GAP_ABSORB_US

    fun bitrateIndex(frmsizecod: Int): Int = frmsizecod / 2

    fun isOutsideBitrateTable(frmsizecod: Int): Boolean =
        bitrateIndex(frmsizecod) !in 0 until BITRATE_TABLE_LENGTH

    fun isRecoverable(error: Throwable): Boolean {
        if (error !is ArrayIndexOutOfBoundsException) return false
        val top = error.stackTrace.firstOrNull() ?: return false
        return top.className == "androidx.media3.extractor.Ac3Util" &&
            top.methodName == "parseAc3SyncframeInfo"
    }

    fun tableIndex(error: ArrayIndexOutOfBoundsException): Int? {
        val message = error.message ?: return null
        val match = Regex("""(?:index=|Index )(\d+)""").find(message) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    internal const val HEADER_SIZE = HEADER_BYTES
    internal const val MAX_RESYNC = MAX_RESYNCS_PER_PACKET
}

@OptIn(UnstableApi::class)
internal class RecoveringAc3Reader(
    internal val delegateReader: Ac3Reader,
    private val dvdPrivate: Boolean = false,
) : ElementaryStreamReader {
    private val delegate: Ac3Reader get() = delegateReader
    private val elementary = DvdAc3Elementary()
    private var lastTimeUs: Long = C.TIME_UNSET
    private var lastFlags: Int = 0
    private var emittedTimeUs: Long = C.TIME_UNSET
    private var loggedRewind = false
    private var loggedForwardGap = false
    private var loggedJoin = false
    private var pendingTimeUs: Long = C.TIME_UNSET
    private var pendingFlags: Int = 0
    private var hasPendingPacket = false

    fun noteEmitted(timeUs: Long) {
        emittedTimeUs = timeUs
    }

    fun holdClockAtLastEmitted() {
        val emitted = emittedTimeUs
        if (emitted == C.TIME_UNSET) return
        val duration = sampleDurationField.getLong(delegate)
        timeUsField.setLong(delegate, emitted + Ac3HeaderCrash.FRAME_DURATION_US - duration)
    }

    fun sampleTimeForSink(timeUs: Long): Long {
        val emitted = emittedTimeUs
        if (emitted == C.TIME_UNSET) return timeUs
        val delta = timeUs - emitted
        if (!Ac3HeaderCrash.keepsForwardGap(delta)) return timeUs
        val kept = emitted + Ac3HeaderCrash.FRAME_DURATION_US
        timeUsField.setLong(delegate, kept)
        if (!loggedForwardGap) {
            loggedForwardGap = true
            ac3Log("ac3 sample gap kept emitted=$emitted ignored=$timeUs")
        }
        return kept
    }

    fun cancelInflatedDuration(sampleTimeUs: Long) {
        val duration = sampleDurationField.getLong(delegate)
        if (duration > Ac3HeaderCrash.FRAME_DURATION_US * 2) {
            timeUsField.setLong(delegate, sampleTimeUs - duration)
        }
    }

    override fun seek() {
        lastTimeUs = C.TIME_UNSET
        emittedTimeUs = C.TIME_UNSET
        hasPendingPacket = false
        loggedRewind = false
        loggedForwardGap = false
        loggedJoin = false
        AvPresentation.reset()
        delegate.seek()
    }

    override fun createTracks(extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        delegate.createTracks(GuardedExtractorOutput(this, extractorOutput), idGenerator)
    }

    fun guardExistingOutput() {
        val current = outputField.get(delegate) as? TrackOutput ?: return
        if (current is MimeGuardedTrack) return
        outputField.set(delegate, MimeGuardedTrack(this, current))
    }

    override fun packetStarted(pesTimeUs: Long, flags: Int) {
        if (dvdPrivate) {
            pendingTimeUs = pesTimeUs
            pendingFlags = flags
            hasPendingPacket = true
            return
        }
        deliverPacketStarted(pesTimeUs, flags)
    }

    private fun deliverPacketStarted(pesTimeUs: Long, flags: Int) {
        lastFlags = flags
        val emitted = emittedTimeUs
        val stamp = audioPacketStampUs(pesTimeUs, emitted)
        if (stamp == null) {
            if (pesTimeUs == 0L && !loggedRewind) {
                loggedRewind = true
                ac3Log("ac3 timestamp kept emitted=$emitted ignored=$pesTimeUs")
            } else if (
                emitted != C.TIME_UNSET &&
                Ac3HeaderCrash.keepsForwardGap(pesTimeUs - emitted) &&
                !loggedForwardGap
            ) {
                loggedForwardGap = true
                ac3Log("ac3 forward gap kept emitted=$emitted pes=$pesTimeUs")
            }
            return
        }
        if (
            emitted != C.TIME_UNSET &&
            stamp - emitted < -Ac3HeaderCrash.REWIND_SLACK_US &&
            !loggedJoin
        ) {
            loggedJoin = true
            ac3Log("ac3 timeline joined emitted=$emitted pes=$stamp")
        }
        lastTimeUs = stamp
        delegate.packetStarted(stamp, flags)
    }

    override fun packetFinished(isEndOfInput: Boolean) {
        delegate.packetFinished(isEndOfInput)
    }

    override fun consume(data: ParsableByteArray) {
        var pending = data
        if (dvdPrivate) {
            val raw = data.data.copyOfRange(data.position, data.limit())
            val audio = elementary.take(raw)
            if (audio == null) {
                hasPendingPacket = false
                return
            }
            if (hasPendingPacket) {
                deliverPacketStarted(pendingTimeUs, pendingFlags)
                hasPendingPacket = false
            }
            pending = ParsableByteArray(audio)
        }
        var attempt = 0
        while (true) {
            try {
                delegate.consume(pending)
                return
            } catch (error: ArrayIndexOutOfBoundsException) {
                if (!Ac3HeaderCrash.isRecoverable(error)) throw error
                val index = Ac3HeaderCrash.tableIndex(error)
                if (attempt >= Ac3HeaderCrash.MAX_RESYNC) {
                    resyncKeepingTimestamp()
                    pending.setPosition(pending.limit())
                    ac3Log("ac3 header dropped after resync index=$index")
                    return
                }
                attempt++
                ac3Log("ac3 header resync index=$index")
                val scratch = copyHeaderScratch()
                val unreadCount = pending.bytesLeft()
                val unread = ByteArray(unreadCount)
                if (unreadCount > 0) pending.readBytes(unread, 0, unreadCount)
                resyncKeepingTimestamp()
                val tail = if (scratch.size > 1) scratch.copyOfRange(1, scratch.size) else byteArrayOf()
                val replay = tail + unread
                if (replay.isEmpty()) return
                pending = ParsableByteArray(replay)
            }
        }
    }

    private fun resyncKeepingTimestamp() {
        val advanced = timeUsField.getLong(delegate)
        val emitted = emittedTimeUs
        val continued = if (emitted == C.TIME_UNSET) C.TIME_UNSET else emitted + Ac3HeaderCrash.FRAME_DURATION_US
        val restore = when {
            continued != C.TIME_UNSET &&
                (advanced == C.TIME_UNSET || advanced + Ac3HeaderCrash.REWIND_SLACK_US < continued) -> continued
            advanced != C.TIME_UNSET -> advanced
            else -> lastTimeUs
        }
        delegate.seek()
        if (restore != C.TIME_UNSET) {
            delegate.packetStarted(restore, lastFlags)
        }
    }

    private fun copyHeaderScratch(): ByteArray {
        val field = headerScratchField
        val scratch = field.get(delegate) as ParsableByteArray
        return scratch.data.copyOf(Ac3HeaderCrash.HEADER_SIZE.coerceAtMost(scratch.data.size))
    }

    companion object {
        private val headerScratchField: Field =
            Ac3Reader::class.java.getDeclaredField("headerScratchBytes").apply { isAccessible = true }
        private val outputField: Field =
            Ac3Reader::class.java.getDeclaredField("output").apply { isAccessible = true }
        private val timeUsField: Field =
            Ac3Reader::class.java.getDeclaredField("timeUs").apply { isAccessible = true }
        private val formatField: Field =
            Ac3Reader::class.java.getDeclaredField("format").apply { isAccessible = true }
        private val sampleDurationField: Field =
            Ac3Reader::class.java.getDeclaredField("sampleDurationUs").apply { isAccessible = true }

        fun replaceFormat(reader: Ac3Reader, format: Format?) {
            formatField.set(reader, format)
        }
    }
}

@OptIn(UnstableApi::class)
private class MimeGuardedTrack(
    private val recovering: RecoveringAc3Reader,
    private val delegate: TrackOutput,
) : TrackOutput {
    private val reader: Ac3Reader get() = recovering.delegateReader
    private var acceptSamples = false
    private var resumeAfterRejectedSample = false
    private var lastGood: Format? = null
    private var loggedFormatHold = false

    override fun format(format: Format) {
        if (format.sampleMimeType.isNullOrEmpty() || format.sampleRate <= 0) {
            acceptSamples = false
            resumeAfterRejectedSample = false
            val standIn = lastGood ?: Format.Builder()
                .setSampleMimeType(MIME_AC3)
                .setSampleRate(48_000)
                .setChannelCount(2)
                .build()
            RecoveringAc3Reader.replaceFormat(reader, standIn)
            return
        }
        val good = lastGood
        if (good != null && samePlaybackFormat(format, good)) {
            acceptSamples = true
            resumeAfterRejectedSample = false
            return
        }
        if (good != null) {
            acceptSamples = false
            resumeAfterRejectedSample = true
            RecoveringAc3Reader.replaceFormat(reader, good)
            if (!loggedFormatHold) {
                loggedFormatHold = true
                ac3Log(
                    "ac3 format kept rate=${good.sampleRate} ch=${good.channelCount} " +
                        "ignored rate=${format.sampleRate} ch=${format.channelCount}",
                )
            }
            return
        }
        lastGood = format
        acceptSamples = true
        resumeAfterRejectedSample = false
        delegate.format(format)
    }

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        if (!acceptSamples || length < 0) return 0
        return delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        if (!acceptSamples || length <= 0) {
            if (!acceptSamples && length > 0) data.skipBytes(length)
            return
        }
        Ac3DecoderFeed.observe(data, length)
        delegate.sampleData(data, length, sampleDataPart)
    }

    override fun sampleMetadata(
        timeUs: Long,
        flags: Int,
        size: Int,
        offset: Int,
        cryptoData: TrackOutput.CryptoData?,
    ) {
        if (!acceptSamples || size <= 0) {
            recovering.cancelInflatedDuration(timeUs)
            recovering.holdClockAtLastEmitted()
            if (resumeAfterRejectedSample) {
                acceptSamples = true
                resumeAfterRejectedSample = false
            } else {

                RecoveringAc3Reader.replaceFormat(reader, null)
            }
            return
        }
        Ac3DecoderFeed.noteFrame(size)
        val emitUs = recovering.sampleTimeForSink(timeUs)
        recovering.noteEmitted(emitUs)
        AvPresentation.noteAudio(emitUs)
        delegate.sampleMetadata(emitUs, flags, size, offset, cryptoData)
    }

    companion object {
        private const val MIME_AC3 = "audio/ac3"

        private fun samePlaybackFormat(format: Format, good: Format): Boolean =
            format.sampleMimeType == good.sampleMimeType &&
                format.sampleRate == good.sampleRate &&
                format.channelCount == good.channelCount
    }
}

@OptIn(UnstableApi::class)
private class GuardedExtractorOutput(
    private val recovering: RecoveringAc3Reader,
    private val delegate: ExtractorOutput,
) : ExtractorOutput {
    override fun track(id: Int, type: Int): TrackOutput =
        MimeGuardedTrack(recovering, delegate.track(id, type))

    override fun endTracks() {
        delegate.endTracks()
    }

    override fun seekMap(seekMap: androidx.media3.extractor.SeekMap) {
        delegate.seekMap(seekMap)
    }
}

internal fun audioPacketStampUs(pesTimeUs: Long, emittedTimeUs: Long): Long? {
    if (emittedTimeUs == C.TIME_UNSET) return pesTimeUs
    val delta = pesTimeUs - emittedTimeUs
    if (pesTimeUs == 0L && delta < -Ac3HeaderCrash.REWIND_SLACK_US) return null
    if (Ac3HeaderCrash.keepsForwardGap(delta)) return null
    return pesTimeUs
}

internal object AvPresentation {
    private var videoUs: Long = C.TIME_UNSET
    private var audioUs: Long = C.TIME_UNSET
    private var lastLoggedAudioUs: Long = C.TIME_UNSET

    fun reset() {
        videoUs = C.TIME_UNSET
        audioUs = C.TIME_UNSET
        lastLoggedAudioUs = C.TIME_UNSET
    }

    fun noteVideo(timeUs: Long) {
        videoUs = timeUs
        maybeLog()
    }

    fun noteAudio(timeUs: Long) {
        audioUs = timeUs
        maybeLog()
    }

    private fun maybeLog() {
        val video = videoUs
        val audio = audioUs
        if (video == C.TIME_UNSET || audio == C.TIME_UNSET) return
        val logged = lastLoggedAudioUs
        if (logged != C.TIME_UNSET && audio - logged < 1_000_000L && audio >= logged) return
        lastLoggedAudioUs = audio
        ac3Log("av pts video=$video audio=$audio delta=${audio - video}")
    }
}

internal fun ac3Log(message: String) {
    try {
        diagnostic { Log.i("PlaybackVideo", message) }
    } catch (_: Throwable) {

    }
}

@OptIn(UnstableApi::class)
internal class Mpeg2DisplayClock {
    var frameDurationUs: Long = 40_000L

    private var anchorUs: Long = C.TIME_UNSET
    private var anchorTemporal: Int = 0
    private var pendingPesUs: Long = C.TIME_UNSET
    private var pictureOpen: Boolean = false
    private var openUs: Long = C.TIME_UNSET
    private val emits = ArrayDeque<Long>()
    private var logged = false

    fun seek() {
        anchorUs = C.TIME_UNSET
        anchorTemporal = 0
        pendingPesUs = C.TIME_UNSET
        pictureOpen = false
        openUs = C.TIME_UNSET
        emits.clear()
        logged = false
    }

    fun packetStarted(pesTimeUs: Long) {
        if (pesTimeUs == 0L) return
        pendingPesUs = pesTimeUs
    }

    fun setFrameRateCode(code: Int) {
        val index = code - 1
        if (index !in FRAME_RATES.indices) return
        frameDurationUs = (1_000_000.0 / FRAME_RATES[index]).toLong()
    }

    fun onStartCode(type: Int) {
        if (type != 0 && type != 0xB3) return
        if (!pictureOpen) return
        emits.addLast(openUs)
        pictureOpen = false
    }

    fun onPicture(temporal: Int) {
        openUs = timeFor(temporal)
        pictureOpen = true
    }

    fun pollEmittedTime(): Long? {
        if (emits.isEmpty()) return null
        val time = emits.removeFirst()
        return if (time == C.TIME_UNSET) null else time
    }

    private fun timeFor(temporal: Int): Long {
        val pes = pendingPesUs
        if (pes != C.TIME_UNSET) {
            pendingPesUs = C.TIME_UNSET
            anchorUs = pes
            anchorTemporal = temporal
            if (!logged) {
                logged = true
                ac3Log("mpeg2 display clock temporal=$temporal pes=$pes frameUs=$frameDurationUs")
            }
            return pes
        }
        if (anchorUs == C.TIME_UNSET) return C.TIME_UNSET
        return anchorUs + (temporal - anchorTemporal).toLong() * frameDurationUs
    }

    private companion object {
        val FRAME_RATES = doubleArrayOf(
            23.976023976023978,
            24.0,
            25.0,
            29.97002997002997,
            30.0,
            50.0,
            59.94005994005994,
            60.0,
        )
    }
}

internal class Mpeg2PictureScanner(
    private val clock: Mpeg2DisplayClock,
) {
    private var zeros: Int = 0
    private var awaitType: Boolean = false
    private var collecting: Int = NONE
    private var header0: Int = 0
    private var headerBytes: Int = 0
    private var seqBytes: Int = 0

    fun reset() {
        zeros = 0
        awaitType = false
        collecting = NONE
        header0 = 0
        headerBytes = 0
        seqBytes = 0
    }

    fun scan(data: ByteArray, from: Int, to: Int) {
        for (i in from until to) {
            val b = data[i].toInt() and 0xFF
            if (awaitType) {
                awaitType = false
                zeros = 0
                when (b) {
                    0 -> {
                        clock.onStartCode(0)
                        collecting = PICTURE
                        headerBytes = 0
                    }
                    0xB3 -> {
                        clock.onStartCode(0xB3)
                        collecting = SEQUENCE
                        seqBytes = 0
                    }
                    else -> collecting = NONE
                }
                continue
            }
            if (collecting == PICTURE) {
                if (headerBytes == 0) {
                    header0 = b
                    headerBytes = 1
                    zeros = if (b == 0) 1 else 0
                    continue
                }
                clock.onPicture((header0 shl 2) or (b ushr 6))
                collecting = NONE
                zeros = if (b == 0) 1 else 0
                continue
            }
            if (collecting == SEQUENCE) {
                seqBytes++
                if (seqBytes == 4) {
                    clock.setFrameRateCode(b and 0x0F)
                    collecting = NONE
                }
                zeros = if (b == 0) zeros + 1 else 0
                continue
            }
            if (b == 0) {
                zeros++
            } else if (zeros >= 2 && b == 1) {
                awaitType = true
                zeros = 0
            } else {
                zeros = 0
            }
        }
    }

    private companion object {
        const val NONE = 0
        const val PICTURE = 1
        const val SEQUENCE = 2
    }
}

@OptIn(UnstableApi::class)
internal class Mpeg2DisplayTrack(
    private val delegate: TrackOutput,
    private val clock: Mpeg2DisplayClock,
) : TrackOutput {
    private var loggedStamp = false

    override fun format(format: Format) = delegate.format(format)

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
        delegate.sampleData(input, length, allowEndOfInput, sampleDataPart)

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        delegate.sampleData(data, length, sampleDataPart)
    }

    override fun sampleMetadata(
        timeUs: Long,
        flags: Int,
        size: Int,
        offset: Int,
        cryptoData: TrackOutput.CryptoData?,
    ) {
        val corrected = clock.pollEmittedTime() ?: timeUs
        if (!loggedStamp && corrected != timeUs) {
            loggedStamp = true
            ac3Log("mpeg2 display stamp reader=$timeUs used=$corrected")
        }
        AvPresentation.noteVideo(corrected)
        delegate.sampleMetadata(corrected, flags, size, offset, cryptoData)
    }
}

@OptIn(UnstableApi::class)
internal class RecoveringH262Reader(
    private val delegate: H262Reader,
) : ElementaryStreamReader {
    private val clock = Mpeg2DisplayClock()
    private val scanner = Mpeg2PictureScanner(clock)
    private var loggedMissingPes = false

    override fun seek() {
        clock.seek()
        scanner.reset()
        loggedMissingPes = false
        AvPresentation.reset()
        delegate.seek()
    }

    override fun createTracks(extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        delegate.createTracks(DisplayClockOutput(extractorOutput, clock), idGenerator)
    }

    override fun packetStarted(pesTimeUs: Long, flags: Int) {
        if (pesTimeUs == 0L) {
            if (!loggedMissingPes) {
                loggedMissingPes = true
                ac3Log("mpeg2 timestamp kept pes=missing ignored=0")
            }
            return
        }
        clock.packetStarted(pesTimeUs)
        delegate.packetStarted(pesTimeUs, flags)
    }

    override fun packetFinished(isEndOfInput: Boolean) {
        delegate.packetFinished(isEndOfInput)
    }

    override fun consume(data: ParsableByteArray) {
        scanner.scan(data.data, data.position, data.limit())
        Ac3ReaderSwap.wrapH262Output(delegate, clock)
        delegate.consume(data)
    }

    private class DisplayClockOutput(
        private val delegate: ExtractorOutput,
        private val clock: Mpeg2DisplayClock,
    ) : ExtractorOutput {
        override fun track(id: Int, type: Int): TrackOutput =
            Mpeg2DisplayTrack(delegate.track(id, type), clock)

        override fun endTracks() = delegate.endTracks()

        override fun seekMap(seekMap: SeekMap) = delegate.seekMap(seekMap)
    }
}

@OptIn(UnstableApi::class)
internal object Ac3ReaderSwap {
    fun arm(extractor: Extractor, resync: Boolean) {
        when (extractor) {
            is PsExtractor -> armSparse(extractor, "psPayloadReaders", "pesPayloadReader", resync, dvdPrivate = true)
            is TsExtractor -> armSparse(extractor, "tsPayloadReaders", "reader", resync, dvdPrivate = false)
            is Ac3Extractor -> swap(extractor, "reader", resync, dvdPrivate = false)
        }
    }

    private fun armSparse(
        extractor: Extractor,
        arrayField: String,
        readerField: String,
        resync: Boolean,
        dvdPrivate: Boolean,
    ) {
        val readers = readField(extractor, arrayField) as SparseArray<*>
        for (i in 0 until readers.size()) {
            val holder = readers.valueAt(i) ?: continue
            if (holder is PsExtractor || holder is TsExtractor) continue
            if (!holder.javaClass.name.endsWith("PesReader")) continue
            swap(holder, readerField, resync, dvdPrivate)
        }
    }

    fun wrapH262Output(reader: H262Reader, clock: Mpeg2DisplayClock) {
        val field = H262Reader::class.java.getDeclaredField("output")
        field.isAccessible = true
        val current = field.get(reader) as? TrackOutput ?: return
        if (current is Mpeg2DisplayTrack) return
        setField(field, reader, Mpeg2DisplayTrack(current, clock))
    }

    private fun swap(holder: Any, fieldName: String, resync: Boolean, dvdPrivate: Boolean) {
        val field = holder.javaClass.getDeclaredField(fieldName)
        field.isAccessible = true
        when (val current = field.get(holder)) {
            is RecoveringAc3Reader -> if (resync) current.seek()
            is Ac3Reader -> {
                val recovering = RecoveringAc3Reader(current, dvdPrivate)
                recovering.guardExistingOutput()
                if (resync) recovering.seek()
                setField(field, holder, recovering)
            }
            is RecoveringH262Reader -> if (resync) current.seek()
            is H262Reader -> {
                val recovering = RecoveringH262Reader(current)
                if (resync) recovering.seek()
                setField(field, holder, recovering)
            }
        }
    }

    private fun readField(target: Any, name: String): Any? {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        return field.get(target)
    }

    private fun setField(field: Field, target: Any, value: Any) {
        try {
            field.set(target, value)
        } catch (_: IllegalAccessException) {
            putWithUnsafe(field, target, value)
            return
        }
        if (field.get(target) !== value) putWithUnsafe(field, target, value)
    }

    private fun putWithUnsafe(field: Field, target: Any, value: Any) {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val theUnsafe = unsafeClass.getDeclaredField("theUnsafe")
        theUnsafe.isAccessible = true
        val unsafe = theUnsafe.get(null)
        val offset = unsafeClass.getMethod("objectFieldOffset", Field::class.java).invoke(unsafe, field) as Long
        unsafeClass.getMethod("putObject", Any::class.java, java.lang.Long.TYPE, Any::class.java)
            .invoke(unsafe, target, offset, value)
    }
}

@OptIn(UnstableApi::class)
internal class Ac3ResyncExtractor(
    private val delegate: Extractor,
) : Extractor {
    override fun sniff(input: ExtractorInput): Boolean = delegate.sniff(input)

    override fun init(output: ExtractorOutput) {
        delegate.init(output)
    }

    override fun seek(position: Long, timeUs: Long) {
        delegate.seek(position, timeUs)
    }

    override fun release() {
        delegate.release()
    }

    override fun getUnderlyingImplementation(): Extractor = delegate

    override fun read(input: ExtractorInput, positionHolder: PositionHolder): Int {
        runCatching { Ac3ReaderSwap.arm(delegate, resync = false) }
        val before = input.position
        return try {
            delegate.read(input, positionHolder)
        } catch (error: ArrayIndexOutOfBoundsException) {
            if (!Ac3HeaderCrash.isRecoverable(error)) throw error
            val reset = runCatching { Ac3ReaderSwap.arm(delegate, resync = true) }.isSuccess
            if (!reset || input.position == before) throw error
            ac3Log("ac3 source error resumed index=${Ac3HeaderCrash.tableIndex(error)}")
            Extractor.RESULT_CONTINUE
        }
    }
}

@OptIn(UnstableApi::class)
internal object PlaybackExtractors {
    fun factory(): ExtractorsFactory = object : ExtractorsFactory {
        private val delegate = DefaultExtractorsFactory()

        override fun createExtractors(): Array<Extractor> =
            delegate.createExtractors().map { extractor ->
                if (extractor is PsExtractor || extractor is TsExtractor || extractor is Ac3Extractor) {
                    Ac3ResyncExtractor(extractor)
                } else {
                    extractor
                }
            }.toTypedArray()
    }
}
