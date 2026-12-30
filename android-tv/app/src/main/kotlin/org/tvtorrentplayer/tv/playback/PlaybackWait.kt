package org.tvtorrentplayer.tv.playback

object PlaybackWait {
    enum class Kind {
        UnknownTiming,
        Ready,
        Countdown,
        DoesNotFit,
    }

    data class Decision(
        val kind: Kind,
        val waitSeconds: Long = 0L,
        val stockpileBytes: Long = 0L,
        val bitrateBytesPerSec: Long = 0L,
    )

    fun remainingSeconds(durationSeconds: Long, fileSize: Long, playByte: Long): Long {
        if (durationSeconds <= 0L || fileSize <= 0L) return 0L
        val left = fileSize - playByte.coerceIn(0L, fileSize)
        return durationSeconds * left / fileSize
    }

    fun evaluate(
        durationSeconds: Long?,
        fileSize: Long,
        playByte: Long,
        rateBytesPerSec: Long,
        aheadBudget: Long,
    ): Decision {
        if (durationSeconds == null || durationSeconds <= 0L || fileSize <= 0L) {
            return Decision(Kind.UnknownTiming)
        }
        val bitrate = fileSize / durationSeconds
        if (bitrate <= 0L) return Decision(Kind.UnknownTiming)
        if (rateBytesPerSec >= bitrate) {
            return Decision(Kind.Ready, bitrateBytesPerSec = bitrate)
        }
        if (rateBytesPerSec <= 0L) {
            return Decision(Kind.DoesNotFit, bitrateBytesPerSec = bitrate)
        }
        val remaining = remainingSeconds(durationSeconds, fileSize, playByte)
        val deficit = bitrate - rateBytesPerSec
        val stockpile = remaining * deficit
        val wait = stockpile / rateBytesPerSec
        if (stockpile > aheadBudget) {
            return Decision(
                Kind.DoesNotFit,
                waitSeconds = wait,
                stockpileBytes = stockpile,
                bitrateBytesPerSec = bitrate,
            )
        }
        return Decision(
            Kind.Countdown,
            waitSeconds = wait,
            stockpileBytes = stockpile,
            bitrateBytesPerSec = bitrate,
        )
    }

    fun diskWaitSeconds(
        fileSize: Long,
        durationMs: Long,
        fromByte: Long,
        contiguous: Long,
        rate: Long,
        aheadBudget: Long,
    ): Long {
        if (rate <= 0 || durationMs <= 0 || fileSize <= 0 || aheadBudget <= 0) return 0L
        val remaining = (fileSize - fromByte.coerceIn(0, fileSize)).coerceAtLeast(0L)
        if (contiguous >= remaining) return 0L
        val required = fileSize.toDouble() * 1000 / durationMs
        if (rate >= required * 1.05) return 0L
        val deficit = (remaining * (1.0 - rate * 0.85 / required)).toLong()
        val target = minOf(deficit, aheadBudget - aheadBudget / 4, (required * 90).toLong())
        val missing = (target - contiguous).coerceAtLeast(0L)
        return if (missing <= 0) 0L else 1L + (missing - 1) / rate
    }

    fun canPrepare(headerPresent: Boolean, resumeBytes: Long, peers: Int, probeDone: Boolean): Boolean =
        headerPresent || (probeDone && (peers > 0 || resumeBytes > 0))

    fun extraWaitSeconds(diskWait: Long, elapsedMs: Long, queuedMs: Long, recovering: Boolean): Long {
        if (queuedMs >= 2L * PlaybackTuning.START_BUFFER_SECONDS * 1000) return 0L
        val limitMs = if (recovering) 30_000L else 8_000L
        val remaining = (limitMs - elapsedMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        return minOf(diskWait.coerceAtLeast(0L), (remaining + 999L) / 1000L)
    }

    data class HeldRate(val rateBytesPerSec: Long, val heldBytesPerSec: Long?)

    fun holdRate(
        liveAverage: Long,
        heldAverage: Long?,
        downloadedBytes: Long,
        wantedBytes: Long,
        aheadBudget: Long,
    ): HeldRate {
        val windowFull = aheadBudget > 0L && downloadedBytes >= aheadBudget
        val requestedDone = wantedBytes > 0L && downloadedBytes >= wantedBytes
        if (!windowFull && !requestedDone) return HeldRate(liveAverage, null)
        val held = heldAverage ?: liveAverage
        return HeldRate(held, held)
    }

    fun remainingWaitSeconds(
        stockpileBytes: Long,
        contiguousBytes: Long,
        rateBytesPerSec: Long,
    ): Long {
        if (rateBytesPerSec <= 0L) return 0L
        val left = (stockpileBytes - contiguousBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
        return left / rateBytesPerSec
    }

    fun remainderIsLocal(contiguousFromPlay: Long, fileSize: Long, playByte: Long): Boolean {
        if (fileSize <= 0L) return false
        val from = playByte.coerceIn(0L, fileSize)
        return contiguousFromPlay >= fileSize - from
    }

    fun formatWaitClock(waitSeconds: Long): String {
        if (waitSeconds <= 0L) return "00:00"
        val totalMin = ((waitSeconds + 30L) / 60L).coerceAtLeast(1L)
        val hours = totalMin / 60L
        val minutes = totalMin % 60L
        return "%02d:%02d".format(hours, minutes)
    }
}
