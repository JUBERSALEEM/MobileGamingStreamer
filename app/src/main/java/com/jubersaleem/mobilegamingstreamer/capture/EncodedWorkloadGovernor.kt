package com.jubersaleem.mobilegamingstreamer.capture

/** Only fresh, finite forecast samples may inform workload decisions. */
internal fun freshThermalHeadroom(nowMs: Long, value: Float?, sampledAtMs: Long?): Float? {
    if (sampledAtMs == null || sampledAtMs < 0L || nowMs < sampledAtMs || nowMs - sampledAtMs > 15_000L) return null
    return value?.takeIf { it.isFinite() && it >= 0f }
}

/** Safety policy, not a sustainable-device certification. OS status is not Celsius.
 * Only actual codec/render backpressure or fresh OS evidence can constrain work.
 * Audio, bitrate, resolution and destinations are never retuned here.
 *
 * Phase-1 correction (T02/T03): the sustained-severe cap was a flat 30 FPS, which is a
 * no-op for any stream requested at or below 30 FPS (min(30,30)=30) — so a default 30 FPS
 * stream received no encoded-workload reduction under sustained severe pressure. The cap now
 * scales with the request (at most half the requested FPS, floored at 15) so it bites low-FPS
 * streams while preserving the existing 60→30 reduction. The forecast thermal headroom is now
 * accepted and treated as pressure at the same threshold the preview policy uses (>=0.9f), so
 * a rising forecast constrains the encoded target instead of only the local monitor. Reductions
 * remain visible through the published decision message and never change resolution/bitrate/audio.
 */
internal class EncodedWorkloadGovernor {
    enum class Tier { NORMAL, WARNING, CONSTRAINED, CRITICAL, RECOVERING }
    /** [aggregatePixelsPerSecond] and [multiStreamSustainedExcess] carry session-wide
     * multi-stream pressure; no single destination is blamed for a device-wide thermal budget. */
    data class Signal(val id: String, val requestedFps: Int, val backpressured: Boolean,
        val aggregatePixelsPerSecond: Long = 0L, val multiStreamSustainedExcess: Boolean = false)
    data class Decision(val fps: Int, val tier: Tier, val message: String)
    private data class History(var fps: Int, var pressureAt: Long? = null,
        var coolAt: Long? = null, var thermal: Boolean = false, var forecastConstrained: Boolean = false)
    private val history = HashMap<String, History>()
    private var lastMs = 0L
    fun update(nowMs: Long, status: Int?, observedAtMs: Long?, headroom: Float?, signals: List<Signal>,
        deviceHeat: Boolean = false): Map<String, Decision> {
        require(nowMs >= 0 && signals.map { it.id }.distinct().size == signals.size)
        if (nowMs < lastMs) history.clear()
        lastMs = nowMs
        val os = status?.takeIf { it in 0..6 && observedAtMs != null && nowMs - observedAtMs in 0..15_000 }
        // Forecast pressure mirrors ThermalWorkloadPolicy: a finite headroom >= 0.9f is treated
        // like OS severe status. A forecast never escalates to CRITICAL (that is an OS-only signal).
        val forecast = headroom?.takeIf { it.isFinite() && it >= 0f }?.let { it >= 0.9f } == true
        history.keys.retainAll(signals.map { it.id }.toSet())
        return signals.associate { signal ->
            val requested = signal.requestedFps.coerceIn(1, 120)
            val h = history.getOrPut(signal.id) { History(requested) }
            h.fps = minOf(h.fps, requested)
            val pressure = signal.backpressured || os != null && os >= 3 || forecast ||
                deviceHeat || signal.multiStreamSustainedExcess
            if (pressure) { if (h.pressureAt == null) h.pressureAt = nowMs; h.coolAt = null }
            else h.pressureAt = null
            val critical = os != null && os >= 4
            // Aggregate excess already passed MultiStreamThermalPressure's 10 s
            // sustained-device window; do not impose a second 10 s group streak.
            val sustained = signal.multiStreamSustainedExcess ||
                h.pressureAt?.let { nowMs - it >= 10_000 } == true
            var tier = if (pressure) Tier.WARNING else Tier.NORMAL
            if (critical || sustained) {
                h.thermal = h.thermal || (os != null && os >= 3) || forecast ||
                    deviceHeat || signal.multiStreamSustainedExcess
                h.forecastConstrained = h.forecastConstrained || forecast
                // Severe (non-critical) cap: at most half the requested FPS, floored at 15, so it
                // actually reduces a 30 FPS stream (30→15) instead of clamping at a flat 30. Critical
                // OS pressure keeps the hard 15 FPS floor. A request already at/below 15 is unchanged.
                val cap = if (critical) 15 else minOf(requested, maxOf(15, requested / 2))
                h.fps = minOf(h.fps, requested, cap)
                tier = if (critical) Tier.CRITICAL else Tier.CONSTRAINED
            } else if (h.fps < requested) {
                tier = Tier.RECOVERING
                // Once a forecast has constrained a group, missing/stale headroom
                // cannot itself justify restoring quality. Callers pass null when
                // the original headroom sample is stale or unsupported.
                val forecastRecovered = !h.forecastConstrained ||
                    headroom?.let { it.isFinite() && it >= 0f && it < .7f } == true
                val cool = !pressure && forecastRecovered && (!h.thermal || os != null && os <= 1)
                if (cool) {
                    if (h.coolAt == null) h.coolAt = nowMs
                    if (nowMs - h.coolAt!! >= 120_000) {
                        // One gradual restoration step per stable two minutes.
                        h.fps = minOf(requested, h.fps + 15)
                        h.coolAt = nowMs
                        if (h.fps == requested) { tier = Tier.NORMAL; h.thermal = false; h.forecastConstrained = false }
                    }
                } else h.coolAt = null
            }
            signal.id to Decision(h.fps, tier,
                if (h.fps < requested) "Encoded workload safety: ${h.fps} FPS admission cap (requested $requested); $tier, " +
                    "OS=${os ?: "unavailable"}, forecastPressure=$forecast, consumerPressure=${signal.backpressured}, " +
                    "deviceHeatPressure=$deviceHeat, multiStreamAggregatePressure=${signal.multiStreamSustainedExcess}. " +
                    "Resolution/bitrate/audio unchanged."
                else "Encoded admission target $requested FPS; $tier. Actual delivered FPS must be measured.")
        }
    }
}
