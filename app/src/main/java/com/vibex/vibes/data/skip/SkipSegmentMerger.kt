package com.vibex.vibes.data.skip

import kotlin.math.abs

internal data class SkipProviderResult(
    val name: String,
    val segments: List<SkipSegment>,
    val noIntro: Boolean = false,
    val networkError: Boolean = false
)

/**
 * Pure merging and recap validation logic for crowdsourced skip providers.
 *
 * Keeps INTRO/OUTRO priority resolution (respecting IntroDB's `no_intro` flag) while protecting
 * against false RECAP timestamps from mismatched cuts (e.g., BluRay without "Previously on...")
 * or single erroneous crowdsourced submissions.
 */
internal object SkipSegmentMerger {
    const val PROVIDER_INTRODB = "IntroDB"
    const val PROVIDER_SKIPDB = "SkipDB"
    const val PROVIDER_THEINTRODB = "TheIntroDB"
    const val PROVIDER_INTROHATER = "IntroHater"

    private const val RECAP_START_MAX_MS = 15_000L
    private const val OUTRO_OVERFLOW_TOLERANCE_MS = 15_000L
    private const val RECAP_CONSENSUS_TOLERANCE_MS = 10_000L

    fun merge(results: List<SkipProviderResult>, durationSec: Int = 0): List<SkipSegment> {
        val durationMs = if (durationSec > 0) durationSec * 1_000L else 0L
        val nonRecap = mutableListOf<SkipSegment>()
        val existingTypes = mutableSetOf<SkipSegmentType>()
        var introDbNoIntro = false

        for (res in results) {
            if (res.name == PROVIDER_INTRODB && res.noIntro) {
                introDbNoIntro = true
            }
            for (seg in res.segments) {
                if (seg.type == SkipSegmentType.RECAP) continue
                if (seg.type == SkipSegmentType.INTRO && introDbNoIntro && res.name != PROVIDER_INTRODB) {
                    continue
                }
                if (existingTypes.add(seg.type)) {
                    nonRecap.add(seg)
                }
            }
        }

        val validatedRecap = resolveValidatedRecap(results, durationMs)
        return if (validatedRecap != null) {
            buildList(nonRecap.size + 1) {
                add(validatedRecap)
                addAll(nonRecap)
            }
        } else {
            nonRecap
        }
    }

    private fun resolveValidatedRecap(
        results: List<SkipProviderResult>,
        durationMs: Long
    ): SkipSegment? {
        val skipDb = results.firstOrNull { it.name == PROVIDER_SKIPDB }
        val skipDbRecap = skipDb?.segments?.firstOrNull { it.type == SkipSegmentType.RECAP }

        // SkipDB matches release cuts by duration; if it recognizes the file without a recap,
        // do not pull a RECAP from duration-blind providers.
        if (durationMs > 0L && skipDb != null && skipDb.segments.isNotEmpty()) {
            return skipDbRecap?.takeUnless { isCutLongerThanFile(skipDb, it, durationMs) }
        }

        if (skipDbRecap != null && !isCutLongerThanFile(skipDb, skipDbRecap, durationMs)) {
            return skipDbRecap
        }

        // Fall back to duration-blind providers only when at least two independent sources agree.
        val candidates = results
            .filter { it.name != PROVIDER_SKIPDB }
            .mapNotNull { res ->
                val recap = res.segments.firstOrNull { it.type == SkipSegmentType.RECAP }
                    ?: return@mapNotNull null
                if (isCutLongerThanFile(res, recap, durationMs)) return@mapNotNull null
                res.name to recap
            }

        for (i in candidates.indices) {
            val (nameA, segA) = candidates[i]
            val corroborated = candidates.any { (nameB, segB) ->
                nameB != nameA &&
                    abs(segA.startMs - segB.startMs) <= RECAP_CONSENSUS_TOLERANCE_MS &&
                    abs(segA.endMs - segB.endMs) <= RECAP_CONSENSUS_TOLERANCE_MS
            }
            if (corroborated) return segA
        }

        return null
    }

    internal fun isCutLongerThanFile(
        provider: SkipProviderResult,
        recap: SkipSegment,
        durationMs: Long
    ): Boolean {
        if (durationMs <= 0L) return false
        if (recap.endMs > durationMs) return true
        if (recap.startMs <= RECAP_START_MAX_MS) {
            val outro = provider.segments.firstOrNull { it.type == SkipSegmentType.OUTRO }
            if (outro != null) {
                if (outro.startMs >= durationMs) return true
                if (outro.endMs < Long.MAX_VALUE && outro.endMs > durationMs + OUTRO_OVERFLOW_TOLERANCE_MS) {
                    return true
                }
            }
        }
        return false
    }
}
