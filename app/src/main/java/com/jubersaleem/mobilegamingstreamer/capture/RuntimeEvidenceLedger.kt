package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded per-configuration frame-production ledger.
 *
 * One entry per exact configuration key ("WxH@fps"). A window is only recorded for
 * the current codec generation of the engine that produced it: a generation change
 * invalidates every prior entry (a window from an old encoder is not evidence for the
 * replacement generation). Session change invalidates the whole ledger.
 *
 * Evidence is honest and local: it counts encoded frames only, never game FPS and never
 * receiver frames. A window counts as healthy when it stays at or above
 * [minFrameRatio] of the expected rate with no stalls; healthy windows accumulate into
 * one rolling runtime window and into a sustained streak, either of which is reset by
 * a single unhealthy or degenerate window. Exactly one quality is reported per key:
 * content from one generation never blends with the next.
 */
internal class RuntimeEvidenceLedger(
    private val maxKeys: Int = 32,
    private val minWindowMs: Long = 1_000L,
    private val minFrameRatio: Double = DeviceCapabilityQualification.RUNTIME_MIN_FRAME_RATIO
) {
    data class Window(
        val configKey: String,
        val targetFps: Int,
        val codecGeneration: Long
    ) {
        /** Rolling healthy-run length in this exact configuration. */
        var runtimeWindowMs: Long = 0L
        var runtimeFrames: Long = 0L
        /** Longest uninterrupted healthy streak, in milliseconds. */
        var sustainedMs: Long = 0L
        var lastAtMs: Long = -1L
        var stalls: Int = 0

        fun expectedFrames(fps: Int): Double =
            if (fps <= 0 || runtimeWindowMs <= 0) 0.0 else fps.toDouble() * runtimeWindowMs / 1000.0

        fun ratio(fps: Int): Double? {
            val expected = expectedFrames(fps)
            if (expected <= 0.0) return null
            return runtimeFrames / expected
        }
    }

    private val byKey = object : LinkedHashMap<String, Window>(maxKeys, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Window>) = size > maxKeys
    }

    /** Last observed encoder generation; a smaller generation is stale. */
    private var lastGeneration: Long = -1L

    /**
     * Record one real encoded-frame window for [configKey].
     *
     * @return the window actually recorded, or null when the sample was dropped as
     *   degenerate, non-monotonic, stale-generation or saturated.
     */
    fun noteWindow(
        configKey: String,
        targetFps: Int,
        windowMs: Long,
        framesEncoded: Long,
        stalls: Int,
        nowMs: Long,
        codecGeneration: Long
    ): Window? {
        if (configKey.isBlank() || targetFps <= 0 || windowMs < minWindowMs || nowMs < 0 || codecGeneration <= 0L) return null
        if (codecGeneration < lastGeneration) return null
        // A new generation starts fresh for every configuration; evidence from the old
        // encoder is not reusable for the replacement.
        if (codecGeneration > lastGeneration) {
            byKey.clear()
            lastGeneration = codecGeneration
        }

        val existing = byKey[configKey]
        if (existing != null && nowMs <= existing.lastAtMs) return null

        val expected = targetFps.toDouble() * windowMs / 1000.0
        val healthy = expected > 0.0 && stalls == 0 && framesEncoded / expected >= minFrameRatio

        val window = existing ?: Window(configKey, targetFps, codecGeneration)
        if (healthy) {
            window.runtimeWindowMs += windowMs
            window.runtimeFrames += framesEncoded
            window.sustainedMs += windowMs
            window.stalls = 0
        } else {
            window.runtimeWindowMs = 0L
            window.runtimeFrames = 0L
            window.sustainedMs = 0L
            window.stalls = stalls
        }
        window.lastAtMs = nowMs
        byKey[configKey] = window
        return window
    }

    fun runtimeMap(): Map<String, RuntimeFrameEvidence> {
        val out = HashMap<String, RuntimeFrameEvidence>()
        for ((key, w) in byKey) {
            if (w.runtimeWindowMs <= 0 || w.runtimeFrames <= 0) continue
            out[key] = RuntimeFrameEvidence(w.configKey, w.runtimeWindowMs, w.runtimeFrames, w.stalls)
        }
        return out
    }

    fun sustainedMap(): Map<String, Long> {
        val out = HashMap<String, Long>()
        for ((key, w) in byKey) {
            if (w.sustainedMs >= DeviceCapabilityQualification.SUSTAINED_WINDOW_MS) out[key] = w.sustainedMs
        }
        return out
    }

    /** Forget everything (session change, engine release). */
    fun invalidate() {
        byKey.clear()
        lastGeneration = -1L
    }

    fun snapshot(): Map<String, Window> = LinkedHashMap(byKey)
}
