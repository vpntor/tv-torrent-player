package org.tvtorrentplayer.tv.playback

object SeekScrub {
    const val COMMIT_QUIET_MS = 600L
    const val STEP_MS = 10_000L
    const val STEP_MEDIUM_MS = 30_000L
    const val STEP_LARGE_MS = 60_000L

    const val BURST_GAP_MS = 400L

    enum class Direction { Forward, Back }

    enum class Phase { Scrubbing, Buffering, Idle, Ended, Ready }

    enum class PlayKey { Ok, Play, PlayPause, Pause }

    enum class PlayResult { CommitAndPlay, StayAtTarget, TogglePause, Pause, Play }

    data class Preview(
        val active: Boolean,
        val targetMs: Long,
        val durationMs: Long,
        val burst: Int,
        val lastInputAtMs: Long,
    ) {
        companion object {
            fun idle(): Preview = Preview(
                active = false,
                targetMs = 0L,
                durationMs = 0L,
                burst = 0,
                lastInputAtMs = 0L,
            )
        }
    }

    fun step(
        preview: Preview,
        direction: Direction,
        nowMs: Long,
        positionMs: Long,
        durationMs: Long,
        repeatCount: Int,
    ): Preview {
        val duration = durationMs.coerceAtLeast(0L)
        val continuing = preview.active && nowMs - preview.lastInputAtMs <= BURST_GAP_MS
        val burst = when {
            repeatCount > 0 && preview.active -> preview.burst + repeatCount
            continuing -> preview.burst + 1
            else -> 1
        }
        val base = if (preview.active) preview.targetMs else positionMs.coerceAtLeast(0L)
        val delta = if (direction == Direction.Forward) stepMs(burst, repeatCount) else -stepMs(burst, repeatCount)
        val upper = if (duration > 0L) duration else Long.MAX_VALUE
        val target = (base + delta).coerceIn(0L, upper)
        return Preview(
            active = true,
            targetMs = target,
            durationMs = duration,
            burst = burst,
            lastInputAtMs = nowMs,
        )
    }

    fun stepMs(burst: Int, repeatCount: Int): Long = when {
        burst >= 3 || repeatCount >= 5 -> STEP_LARGE_MS
        burst >= 2 || repeatCount >= 2 -> STEP_MEDIUM_MS
        else -> STEP_MS
    }

    fun shouldCommit(preview: Preview, nowMs: Long): Boolean =
        preview.active && nowMs - preview.lastInputAtMs >= COMMIT_QUIET_MS

    fun onPlayKey(phase: Phase, key: PlayKey): PlayResult {
        if (phase == Phase.Scrubbing) return PlayResult.CommitAndPlay
        if (phase == Phase.Buffering || phase == Phase.Idle || phase == Phase.Ended) {
            return if (key == PlayKey.Pause) PlayResult.Pause else PlayResult.StayAtTarget
        }
        return when (key) {
            PlayKey.Pause -> PlayResult.Pause
            PlayKey.Play -> PlayResult.Play
            PlayKey.Ok, PlayKey.PlayPause -> PlayResult.TogglePause
        }
    }
}
