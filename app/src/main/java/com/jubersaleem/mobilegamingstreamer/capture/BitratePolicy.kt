package com.jubersaleem.mobilegamingstreamer.capture

/**
 * M3 bitrate safety and guidance (pure).
 *
 * Manual selection stays the clamp authority and the ceiling: this
 * policy clamps manual choices (prepare-time and on-the-fly) into a
 * per-profile safe range and words the guidance lines the UI shows.
 * N6 adds ONE narrow automatic control — the
 * [SustainableAbrPolicy] governor, which hunts at or below the
 * manual setting from measured delivery only (margin + hysteresis
 * + cooldown). Nothing here adjusts anything on its own.
 *
 * Ranges are clarity-first starting points for H.264 gameplay over RTMP
 * across ALL resolution tiers (720p, 1080p and 2K/1440p): each rung has
 * higher default and ceiling headroom than the old conservative table so
 * fast motion stays crisp instead of turning into blocky 1080p-looking
 * output. They are guidance, not measured science, and the UI labels them
 * as such. The 25 Mbps global ceiling matches
 * DestinationProfileRules.MAX_VIDEO_KBPS, so a user-selected bitrate is
 * never silently clamped down to 18 Mbps on the live setter path; the ABR
 * governor still protects weaker uplinks from actual socket pressure.
 *
 * Pure Kotlin with no Android dependencies.
 */
object BitratePolicy {
    data class Range(val minBps: Int, val defaultBps: Int, val maxBps: Int)

    /** Mbps presets shared by the workspace selector and the overlay row. */
    val PRESETS_MBPS = listOf(4, 6, 8, 10, 12, 16, 18, 20, 22, 25)

    const val GLOBAL_MIN_BPS = 500_000
    const val GLOBAL_MAX_BPS = 25_000_000

    fun rangeFor(quality: String, fps: Int): Range {
        val sixty = fps >= 60
        return when (quality) {
            // 720p: real clarity headroom for 60 FPS mobile gameplay.
            "720p" -> if (sixty) Range(3_000_000, 9_000_000, 14_000_000)
            else Range(2_000_000, 6_000_000, 10_000_000)
            // 2K (2560x1440) gameplay needs real bitrate headroom to look sharper
            // than an upscaled 1080p stream; the ceiling reaches the 25 Mbps rail.
            "1440p" -> if (sixty) Range(12_000_000, 22_000_000, 25_000_000)
            else Range(10_000_000, 18_000_000, 22_000_000)
            // 1080p: raised default and ceiling so a 1080p stream looks genuinely
            // sharp rather than over-compressed.
            else -> if (sixty) Range(6_000_000, 16_000_000, 22_000_000)
            else Range(4_000_000, 10_000_000, 18_000_000)
        }
    }

    fun defaultBitrate(quality: String, fps: Int): Int = rangeFor(quality, fps).defaultBps

    /** Clamp a manual choice into the profile range (then the global rails). */
    fun clampBitrate(quality: String, fps: Int, requestedBps: Int): Int {
        val range = rangeFor(quality, fps)
        return requestedBps.coerceIn(range.minBps, range.maxBps)
            .coerceIn(GLOBAL_MIN_BPS, GLOBAL_MAX_BPS)
    }

    /** Live manual targets are ceilings. Never raise a request to the profile
     * floor: the caller must refuse an impossible ceiling instead. Values above
     * the supported maximum can be safely lowered to that maximum. */
    fun manualTargetOrNull(quality: String, fps: Int, requestedBps: Int): Int? {
        val range = rangeFor(quality, fps)
        if (requestedBps < maxOf(range.minBps, GLOBAL_MIN_BPS)) return null
        return minOf(requestedBps, range.maxBps, GLOBAL_MAX_BPS)
    }

    /** Presets inside the profile range (the UI disables the rest). */
    fun presetsFor(quality: String, fps: Int): List<Int> {
        val range = rangeFor(quality, fps)
        return PRESETS_MBPS.filter { (it * 1_000_000) in range.minBps..range.maxBps }
    }

    /** One guidance line for the selected profile. */
    fun guidance(quality: String, fps: Int): String {
        val range = rangeFor(quality, fps)
        return "$quality @ ${fps}fps typically needs ${range.minBps / 1_000_000}–" +
            "${range.maxBps / 1_000_000} Mbps; ${range.defaultBps / 1_000_000} Mbps default. " +
            "Higher needs a stronger network."
    }

    /**
     * Manual step-down suggestion when the network shows pressure
     * (degraded health with drops/congestion). Returns null when there
     * is nothing to suggest: no pressure, or already at/below the
     * lowest in-range preset. The caller displays the text; nobody
     * acts on it automatically.
     */
    fun stepDownSuggestion(
        quality: String,
        fps: Int,
        currentBps: Int,
        pressured: Boolean
    ): String? {
        if (!pressured) return null
        val range = rangeFor(quality, fps)
        val target = PRESETS_MBPS
            .filter { (it * 1_000_000) < currentBps && (it * 1_000_000) >= range.minBps }
            .maxOrNull() ?: return null
        return "Network pressure detected — consider ${target} Mbps " +
            "(profile minimum ${range.minBps / 1_000_000} Mbps). " +
            "Lower VIDEO BITRATE in the floating controls to apply it."
    }
}
