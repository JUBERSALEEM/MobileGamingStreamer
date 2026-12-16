package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded, session-aware cache for platform codec evidence.
 *
 * The platform codec-list reader is expensive and must never run per frame. This cache
 * reads it at most once per orientation per invalidation or explicit forceRefresh, and
 * returns the same evidence bundle to selection, admission and recovery decisions for
 * the rest of the session. Callers invalidate it on session change or when the recorded
 * init results change (real encoder-init verdicts are re-read from the probe snapshot on
 * every refresh, so history never sticks).
 */
internal class ProductionCapabilityCache(
    private val readEvidence: () -> DeviceEncoderEvidence,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    class Bundle(val portrait: Boolean, val evidence: DeviceEncoderEvidence, val refreshedAtMs: Long) {
        /** Honest one-liner for a review card; the evidence stays honest about layers. */
        fun summary(): String =
            if (evidence.codecListReadable)
                "Codec list readable; ${evidence.hardwareAvcEncoders.size} hardware AVC encoder(s), " +
                    if (evidence.softwareAvcEncoders.isNotEmpty()) "${evidence.softwareAvcEncoders.size} software fallback(s); init results: ${evidence.initResults.size}" else "no software fallback"
            else "Codec list unreadable; every configuration is UNKNOWN"
    }

    /** Bounded: at most two entries (portrait/landscape) in the session. */
    @Volatile
    private var cached = java.util.HashMap<Boolean, Bundle>()

    private val lock = Any()

    /** Returns the session's evidence for [portrait]. Never blocks a frame loop: a miss
     * runs the platform reader; a hit returns immediately. */
    fun bundle(portrait: Boolean, forceRefresh: Boolean = false): Bundle = synchronized(lock) {
        val current = cached[portrait]
        if (!forceRefresh && current != null) return current
        val evidence = try { readEvidence() } catch (_: Exception) {
            DeviceEncoderEvidence(codecListReadable = false, hardwareAvcEncoders = emptyList())
        }
        val bundle = Bundle(portrait, evidence, nowMs())
        cached[portrait] = bundle
        // Bounded: never keep more orientations than the platform can produce.
        if (cached.size > 2) cached.remove(!portrait)
        bundle
    }

    /** Platform codec evidence only; same semantics as [bundle] but for the caller that
     * needs the [DeviceEncoderEvidence] object itself. */
    fun evidence(portrait: Boolean, forceRefresh: Boolean = false): DeviceEncoderEvidence =
        bundle(portrait, forceRefresh).evidence

    /** Session change / codec change: drop the cached bundles so the next read is fresh. */
    fun invalidate() { synchronized(lock) { cached = java.util.HashMap<Boolean, Bundle>() } }

    /** Snapshot for a status card: the latest refresh across all orientations. */
    fun lastRefreshedAtMs(): Long? = synchronized(lock) { cached.values.maxOfOrNull { it.refreshedAtMs } }
}
