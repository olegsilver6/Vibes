package com.vibex.vibes.domain.autoplay

import com.vibex.vibes.data.skip.SkipSegment
import com.vibex.vibes.data.skip.SkipSegmentType

data class ManualIntroPref(
    val durationMs: Long,
    val startMs: Long = -1L // >= 0 only when intro started within first 30s; -1 means floating start
) {
    val hasFixedStart: Boolean
        get() = startMs in 0L..FIXED_START_MAX_MS && durationMs in MIN_INTRO_MS..MAX_INTRO_MS

    fun toFixedSkipSegmentOrNull(): SkipSegment? =
        if (hasFixedStart) SkipSegment(SkipSegmentType.INTRO, startMs, startMs + durationMs) else null

    companion object {
        const val MIN_INTRO_MS = 20_000L
        const val MAX_INTRO_MS = 180_000L
        const val FIXED_START_MAX_MS = 30_000L
        const val LEARN_WINDOW_MAX_MS = 600_000L // first 10 minutes
        const val OSD_BUTTON_WINDOW_MS = 900_000L // first 15 minutes
    }
}

data class ManualIntroCandidate(
    val durationMs: Long,
    val startMs: Long,
    val createdAtMs: Long
)

/**
 * Collapses a burst of forward/backward D-pad seeks within the first 10 minutes
 * of a TV episode (that has NO online intro data) into a single clean intro skip candidate.
 */
class ManualIntroTracker(
    private val burstMergeGapMs: Long = 4_000L,
    private val settleDelayMs: Long = 3_500L
) {
    private var burstOriginMs: Long = -1L
    private var burstTargetMs: Long = -1L
    private var lastSeekAtMs: Long = 0L
    private var promptedThisEpisode: Boolean = false

    fun resetForEpisode() {
        burstOriginMs = -1L
        burstTargetMs = -1L
        lastSeekAtMs = 0L
        promptedThisEpisode = false
    }

    fun markPromptConsumed() {
        promptedThisEpisode = true
        burstOriginMs = -1L
        burstTargetMs = -1L
    }

    fun onUserSeek(fromPosMs: Long, toPosMs: Long, nowMs: Long) {
        if (promptedThisEpisode) return
        if (burstOriginMs < 0L || (nowMs - lastSeekAtMs) > burstMergeGapMs) {
            burstOriginMs = fromPosMs.coerceAtLeast(0L)
        }
        burstTargetMs = toPosMs.coerceAtLeast(0L)
        lastSeekAtMs = nowMs
    }

    fun pollCandidate(nowMs: Long, isPlaying: Boolean, eligible: Boolean): ManualIntroCandidate? {
        if (!eligible || promptedThisEpisode || !isPlaying || burstOriginMs < 0L) return null
        if (nowMs - lastSeekAtMs < settleDelayMs) return null

        val origin = burstOriginMs
        val target = burstTargetMs
        // Consume burst regardless of validity so it doesn't re-evaluate forever
        burstOriginMs = -1L
        burstTargetMs = -1L

        if (origin > ManualIntroPref.LEARN_WINDOW_MAX_MS) return null
        val rawDelta = target - origin
        val roundedDelta = (rawDelta / 1_000L) * 1_000L
        if (roundedDelta !in ManualIntroPref.MIN_INTRO_MS..ManualIntroPref.MAX_INTRO_MS) return null

        promptedThisEpisode = true
        val savedStart = if (origin <= ManualIntroPref.FIXED_START_MAX_MS) origin else -1L
        return ManualIntroCandidate(
            durationMs = roundedDelta,
            startMs = savedStart,
            createdAtMs = nowMs
        )
    }
}
