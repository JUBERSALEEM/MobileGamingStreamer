package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Pure derivation of ONE actionable lower-FPS candidate from the ACTIVE profile.
 *
 * Used by every FPS-step-down production path (classic service step-down and the
 * dual-engine per-group step-down). It never fabricates a candidate from the
 * thermal cap, the network health or the preview budget — the candidate is derived
 * from the active profile and the app's own supported ladder (720p/1080p/1440p at
 * 30/60 fps, same as StreamingProfileSelector and DestinationProfileRules), never
 * from a blind "30 FPS" rule.
 *
 * Rules (never weakened):
 *  - Never RAISES FPS or resolution above the active profile.
 *  - Prefers the same resolution at the next-lower FPS rung (60 -> 30).
 *  - Only then falls back to the next-lower resolution rung at 30 fps.
 *  - Returns null when no lower rung exists or the rung is known unsupported —
 *    the caller must honestly HOLD, never apply a blind 30 FPS.
 *  - Rate is derived from the rung (never forced to 0/default) — never raises the
 *    current rate.
 */
internal data class FpsStepDownCandidate(
    val quality: String,
    val fps: Int,
    val videoBitrateKbps: Int,
    val source: CandidateSource,
    val reason: String
) {
    enum class CandidateSource {
        /** Same resolution, one FPS rung lower (60 -> 30). */
        SAME_RESOLUTION_LOWER_FPS,
        /** Next-lower resolution rung at 30 fps. */
        LOWER_RESOLUTION_30_FPS
    }
}

internal object FpsStepDownCandidateDerivation {

    /**
     * Derive ONE actionable candidate, or null when the ladder has no lower rung.
     *
     * @param activeQuality the active profile's quality ("720p" / "1080p" / "1440p")
     * @param activeFps the ACTIVE profile's FPS (post-snap, not the request)
     * @param explicitBitrateKbps the active profile's effective video rate in kbps (0 = default)
     * @param supported predicate for (quality, fps): true = supported, false = unsupported,
     *        null = unverified (allowed but honestly labeled, never claimed verified)
     * @param lowerQuality defaults to DestinationProfileRules.nextLowerQuality
     */
    fun derive(
        activeQuality: String,
        activeFps: Int,
        explicitBitrateKbps: Int,
        supported: (String, Int) -> Boolean?,
        lowerQuality: (String) -> String? = DestinationProfileRules::nextLowerQuality
    ): FpsStepDownCandidate? {
        if (activeFps <= 0) return null
        // Rung 1: same resolution, next-lower FPS rung (60 -> 30).
        if (activeFps > 30 && supported(activeQuality, 30) != false) {
            val range = BitratePolicy.rangeFor(activeQuality, 30)
            val kbps = explicitBitrateKbps.takeIf { it > 0 }?.let { current ->
                minOf(current, range.defaultBps / 1000).coerceAtLeast(range.minBps / 1000)
            } ?: (range.defaultBps / 1000)
            return FpsStepDownCandidate(
                quality = activeQuality,
                fps = 30,
                videoBitrateKbps = kbps,
                source = FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS,
                reason = "same resolution lower FPS (${activeFps} -> 30)"
            )
        }
        // Rung 2: next-lower resolution rung at 30 fps.
        val targetQuality = lowerQuality(activeQuality)
        if (targetQuality != null && supported(targetQuality, 30) != false) {
            val range = BitratePolicy.rangeFor(targetQuality, 30)
            val kbps = explicitBitrateKbps.takeIf { it > 0 }?.let { current ->
                minOf(current, range.defaultBps / 1000).coerceAtLeast(range.minBps / 1000)
            } ?: (range.defaultBps / 1000)
            return FpsStepDownCandidate(
                quality = targetQuality,
                fps = 30,
                videoBitrateKbps = kbps,
                source = FpsStepDownCandidate.CandidateSource.LOWER_RESOLUTION_30_FPS,
                reason = "next-lower resolution rung ($activeQuality -> $targetQuality) at 30 fps"
            )
        }
        // No actionable lower candidate — never a blind 30 FPS.
        return null
    }
}
