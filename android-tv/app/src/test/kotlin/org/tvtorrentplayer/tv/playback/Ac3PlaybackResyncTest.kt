package org.tvtorrentplayer.tv.playback

import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Ac3Util
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.Ac3Reader
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.TsPayloadReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class Ac3PlaybackResyncTest {

    @Test
    fun frmsizecodThatCrashedPlaybackIsOutsideTheBitrateTable() {
        assertEquals(29, Ac3HeaderCrash.bitrateIndex(58))
        assertTrue(Ac3HeaderCrash.isOutsideBitrateTable(58))
        assertTrue(Ac3HeaderCrash.isOutsideBitrateTable(38))
        assertFalse(Ac3HeaderCrash.isOutsideBitrateTable(0))
        assertFalse(Ac3HeaderCrash.isOutsideBitrateTable(37))
    }

    @Test
    fun stockReaderThrowsTheRecoverableBitrateCrash() {
        val reader = Ac3Reader()
        val output = CollectingOutput()
        start(reader, output)
        try {
            reader.consume(ParsableByteArray(syncframe(frmsizecod = 58)))
            throw AssertionError("out-of-range frmsizecod must not parse")
        } catch (error: ArrayIndexOutOfBoundsException) {
            assertTrue(error.toString(), Ac3HeaderCrash.isRecoverable(error))
            assertEquals(error.toString(), 29, Ac3HeaderCrash.tableIndex(error))
        }
    }

    @Test
    fun unrelatedIndexCrashIsNotRecoverable() {
        val error = ArrayIndexOutOfBoundsException(3)
        assertFalse(Ac3HeaderCrash.isRecoverable(error))
    }

    @Test
    fun badHeaderThenValidFrameKeepsTheAudioSample() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        val bytes = syncframe(frmsizecod = 58) + syncframe(frmsizecod = 2)
        reader.consume(ParsableByteArray(bytes))
        assertEquals("audio/ac3", output.mime)
        assertEquals(listOf(VALID_FRAME_BYTES), output.sampleSizes)
    }

    @Test
    fun nullMimeHeaderDoesNotStopTheFollowingFrame() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        val bytes = syncframe(frmsizecod = 0, fscod = 3) + syncframe(frmsizecod = 2)
        reader.consume(ParsableByteArray(bytes))
        assertEquals(listOf("audio/ac3"), output.mimes)
        assertEquals(listOf(VALID_FRAME_BYTES), output.sampleSizes)
    }

    @Test
    fun sinkGapJustOverTwoHundredMillisecondsIsOneFramePlusTheSampleJump() {
        val sinkDiffs = longArrayOf(202_666L, 207_999L, 213_333L)
        for (sinkDiff in sinkDiffs) {
            assertTrue(Ac3HeaderCrash.keepsForwardGap(sinkDiff + Ac3HeaderCrash.FRAME_DURATION_US))
            assertTrue(Ac3HeaderCrash.keepsForwardGap(sinkDiff))
        }
    }

    @Test
    fun sampleJumpTheSinkReportsIsPulledBackToOneFrame() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        val jumped = output.sampleTimes[0] + Ac3HeaderCrash.FRAME_DURATION_US + 202_666L
        assertEquals(
            output.sampleTimes[0] + Ac3HeaderCrash.FRAME_DURATION_US,
            reader.sampleTimeForSink(jumped),
        )
    }

    @Test
    fun forwardGapJustOverTheSinkLimitKeepsTheRunningClock() {
        assertTrue(Ac3HeaderCrash.keepsForwardGap(213_333L))
        assertTrue(Ac3HeaderCrash.keepsForwardGap(203_000L))
        assertTrue(Ac3HeaderCrash.keepsForwardGap(219_000L))
        assertTrue(Ac3HeaderCrash.keepsForwardGap(Ac3HeaderCrash.FORWARD_GAP_ABSORB_US))
        assertFalse(Ac3HeaderCrash.keepsForwardGap(Ac3HeaderCrash.REWIND_SLACK_US))
        assertFalse(Ac3HeaderCrash.keepsForwardGap(Ac3HeaderCrash.FORWARD_GAP_ABSORB_US + 1))
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        reader.packetStarted(213_333L, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        reader.packetStarted(output.sampleTimes[1] + 234_666L, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        assertEquals(listOf(VALID_FRAME_BYTES, VALID_FRAME_BYTES, VALID_FRAME_BYTES), output.sampleSizes)
        assertTrue(output.sampleTimes[1] - output.sampleTimes[0] <= Ac3HeaderCrash.REWIND_SLACK_US)
        assertTrue(output.sampleTimes[2] - output.sampleTimes[1] <= Ac3HeaderCrash.FRAME_DURATION_US)
    }

    @Test
    fun aMultiSecondForwardJumpStillReachesTheSink() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        reader.packetStarted(5_000_000L, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        assertEquals(5_000_000L, output.sampleTimes[1])
    }

    @Test
    fun discRestartJoinsThePictureClock() {

        val running = 12_688_000L
        val pictureUs = 600_000L
        val restartedAudioUs = 536_022L
        assertNull(audioPacketStampUs(0L, running))
        assertNull(audioPacketStampUs(running + 213_333L, running))
        val joined = audioPacketStampUs(restartedAudioUs, running)
        assertEquals(restartedAudioUs, joined)
        assertTrue(kotlin.math.abs(joined!! - pictureUs) <= 200_000L)
        assertEquals(0L, audioPacketStampUs(0L, C.TIME_UNSET))

        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.packetStarted(running, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        reader.packetStarted(restartedAudioUs, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        assertEquals(listOf(running, restartedAudioUs), output.sampleTimes)
    }

    @Test
    fun missingPesTimestampDoesNotRewindTheClock() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.packetStarted(5_000_000L, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        reader.packetStarted(0L, 0)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 58) + syncframe(frmsizecod = 2)))
        assertEquals(listOf(VALID_FRAME_BYTES, VALID_FRAME_BYTES), output.sampleSizes)
        assertEquals(5_000_000L, output.sampleTimes[0])
        assertTrue(output.sampleTimes[1] >= 5_000_000L)
    }

    @Test
    fun differentSampleRateDoesNotReplaceThePlayingFormat() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        val header = syncframe(frmsizecod = 2, fscod = 2)
        val frameSize = Ac3Util.parseAc3SyncframeSize(header)
        assertTrue("32 kHz header must parse to a frame", frameSize > header.size)
        val other = ByteArray(frameSize)
        header.copyInto(other)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2) + other + syncframe(frmsizecod = 2)))
        assertEquals(listOf(48_000), output.sampleRates)
        assertEquals(2, output.sampleSizes.size)
    }

    @Test
    fun dvdDialogueKeepsTheFirstAc3SubstreamAndDropsTheRest() {
        val film = syncframe(frmsizecod = 2)
        val other = syncframe(frmsizecod = 2)
        val elementary = DvdAc3Elementary()
        assertNull(elementary.take(byteArrayOf(0x20, 0x06, 0x00, 0x00, 0x0B, 0x77) + ByteArray(8)))
        assertNull(elementary.take(byteArrayOf(0x00, 0x00, 0x01, 0xE0.toByte()) + ByteArray(12)))
        assertArrayEquals(film, elementary.take(dvdPacket(0x80, film)))
        assertEquals(0x80, elementary.streamId)
        assertNull(elementary.take(dvdPacket(0x81, other)))
        assertArrayEquals(film, elementary.take(dvdPacket(0x80, film, nframes = 0, pointer = 0)))
    }

    @Test
    fun aDiscWithOnlyTheSecondAc3SubstreamUsesThatStream() {
        val film = syncframe(frmsizecod = 2)
        val elementary = DvdAc3Elementary()
        assertArrayEquals(film, elementary.take(dvdPacket(0x81, film)))
        assertEquals(0x81, elementary.streamId)
    }

    @Test
    fun splitDvdFrameReachesTheDecoderAligned() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader(), dvdPrivate = true)
        start(reader, output)
        val frame = syncframe(frmsizecod = 2)
        val other = syncframe(frmsizecod = 2)
        reader.packetStarted(1_000_000L, 0)
        reader.consume(ParsableByteArray(dvdPacket(0x80, frame.copyOfRange(0, 60))))
        reader.packetStarted(0L, 0)
        reader.consume(ParsableByteArray(dvdPacket(0x81, other)))
        reader.packetStarted(0L, 0)
        reader.consume(ParsableByteArray(byteArrayOf(0x20, 1, 0, 0, 0x0B, 0x77) + ByteArray(40)))
        reader.packetStarted(1_032_000L, 0)
        reader.consume(ParsableByteArray(dvdPacket(0x80, frame.copyOfRange(60, frame.size), nframes = 0, pointer = 0)))
        assertEquals(listOf(VALID_FRAME_BYTES), output.sampleSizes)
        assertArrayEquals(frame, output.sampleBytes.single())
        assertEquals(0x0B, output.sampleBytes.single()[0].toInt() and 0xFF)
        assertEquals(0x77, output.sampleBytes.single()[1].toInt() and 0xFF)
    }

    @Test
    fun validFrameStillEmitsOneSample() {
        val output = CollectingOutput()
        val reader = RecoveringAc3Reader(Ac3Reader())
        start(reader, output)
        reader.consume(ParsableByteArray(syncframe(frmsizecod = 2)))
        assertEquals(listOf(VALID_FRAME_BYTES), output.sampleSizes)
    }

    @Test
    fun androidAndDesktopMessagesBothNameTheBitrateSlot() {
        assertEquals(29, Ac3HeaderCrash.tableIndex(ArrayIndexOutOfBoundsException("length=19; index=29")))
        assertEquals(29, Ac3HeaderCrash.tableIndex(ArrayIndexOutOfBoundsException("Index 29 out of bounds for length 19")))
    }

    private fun start(reader: ElementaryStreamReader, output: CollectingOutput) {
        reader.createTracks(output, TsPayloadReader.TrackIdGenerator(0xBD, 0))
        reader.packetStarted(0L, 0)
    }

    private fun dvdPacket(sub: Int, audio: ByteArray, nframes: Int = 1, pointer: Int = 1): ByteArray {
        return byteArrayOf(
            sub.toByte(),
            nframes.toByte(),
            (pointer shr 8).toByte(),
            (pointer and 0xFF).toByte(),
        ) + audio
    }

    private fun syncframe(frmsizecod: Int, fscod: Int = 0): ByteArray {
        val length = if (fscod != 0 || Ac3HeaderCrash.isOutsideBitrateTable(frmsizecod)) 128 else VALID_FRAME_BYTES
        val frame = ByteArray(length)
        frame[0] = 0x0B
        frame[1] = 0x77
        frame[4] = ((fscod shl 6) or frmsizecod).toByte()
        frame[5] = 0x40
        return frame
    }

    private companion object {
        const val VALID_FRAME_BYTES = 160
    }

    private class CollectingOutput : ExtractorOutput {
        val sampleSizes = mutableListOf<Int>()
        val sampleTimes = mutableListOf<Long>()
        val sampleBytes = mutableListOf<ByteArray>()
        val sampleRates = mutableListOf<Int>()
        val mimes = mutableListOf<String?>()
        var mime: String? = null
        private val pending = java.io.ByteArrayOutputStream()
        private val track = object : TrackOutput {
            override fun format(format: Format) {
                mimes.add(format.sampleMimeType)
                mime = format.sampleMimeType
                sampleRates.add(format.sampleRate)
            }

            override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int = 0

            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                val start = data.position
                pending.write(data.data, start, length)
                data.skipBytes(length)
            }

            override fun sampleMetadata(
                timeUs: Long,
                flags: Int,
                size: Int,
                offset: Int,
                cryptoData: TrackOutput.CryptoData?,
            ) {
                sampleBytes.add(pending.toByteArray())
                pending.reset()
                sampleSizes.add(size)
                sampleTimes.add(timeUs)
            }
        }

        override fun track(id: Int, type: Int): TrackOutput = track

        override fun endTracks() = Unit

        override fun seekMap(seekMap: SeekMap) = Unit
    }
}
