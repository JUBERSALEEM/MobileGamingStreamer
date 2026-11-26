package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session-to-session network memory (pure).
 *
 * The ABR governor measures the delivered uplink every session; the
 * smoothed value from the previous session is persisted here so the
 * NEXT session's profile selection can start at a sustainable rate
 * instead of the top of the capability ladder. Device-reported: on a
 * ~0.5 Mbps uplink the old start starved YouTube's ingest and the
 * broadcast never confirmed LIVE.
 *
 * The stored value is a hint, never an authority: 0 / missing / corrupt
 * means "no memory" and selection behaves exactly as before. CUSTOM
 * profiles ignore it entirely (the user's explicit values stay exactly
 * as saved; the runtime governor still protects the session).
 */
object NetworkMemory {
    const val KEY = "direct_uplink_kbps_v1"
    const val PREFS = "mgs_preferences"

    /** kbps, always ≥ 0; the floor matches [BitratePolicy.GLOBAL_MIN_BPS]. */
    fun encodeKbps(kbps: Int): String = kbps.coerceAtLeast(0).toString()

    fun decode(raw: String?): Int {
        val parsed = raw?.trim()?.toIntOrNull() ?: return 0
        return if (parsed > 0) parsed else 0
    }

    /**
     * The highest bitrate (kbps) selection should assume the uplink can
     * carry: 90% of the measured value, never below the global minimum,
     * and unbounded (Int.MAX_VALUE) when there is no memory.
     */
    fun capKbps(measuredKbps: Int): Int {
        if (measuredKbps <= 0) return Int.MAX_VALUE
        val nineTenths = (measuredKbps * 9L / 10L).toInt()
        return nineTenths.coerceAtLeast(BitratePolicy.GLOBAL_MIN_BPS / 1000)
    }
}
