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
 * Phase-1 correction (T02/T03): the sustained-severe cap scales with the request
 * (at most half the requested FPS, floored at 15) so it reduces low-FPS streams too.
 *
 * Crispness/60 FPS correction: battery temperature, process CPU share, thermal
 * forecast and multi-stream pixel aggregate are heat PROXIES, not proof that the
 * encoder cannot sustain the requested FPS. They drive the cheap optional-work
 * rungs (preview, effects, background, mailbox slots) but no longer halve a
 * healthy 60 FPS encoder. Encoded admission steps down only on proven codec /
 * transport underperformance ([backpressured] or [Signal.encoderBelowBand]) or a
 * fresh OS severe/critical thermal status, and recovers in bounded steps once
 * that evidence clears. Resolution, bitrate and audio are never changed here.
 */
internal class EncodedWorkloadGovernor {
    enum class Tier { NORMAL, WARNING, CONSTRAINED, CRITICAL, RECOVERING }
    /** [aggregatePixelsPerSecond] and [multiStreamSustainedExcess] carry session-wide
     * multi-stream heat pressure for the optional-work and mailbox-slot policies. */
    data class Signal(val id: String, val requestedFps: Int, val backpressured: Boolean,
        val aggregatePixelsPerSecond: Long = 0L, val multiStreamSustainedExcess: Boolean = false,
        /** Demand-gated, sustained local codec/handoff deficit (never static-scene FPS). */
        val encoderBelowBand: Boolean = false)
    data class Decision(val fps: Int, val tier: Tier, val message: String)
    private data class History(var fps: Int, var pressureAt: Long? = null,
        var coolAt: Long? = null, var thermal: Boolean = false)
    private val history = HashMap<String, History>()
    private var lastMs = 0L
    fun update(nowMs: Long, status: Int?, observedAtMs: Long?, headroom: Float?, signals: List<Signal>,
        deviceHeat: Boolean = false): Map<String, Decision> {
        require(nowMs >= 0 && signals.map { it.id }.distinct().size == signals.size)
        if (nowMs < lastMs) history.clear()
        lastMs = nowMs
        val os = status?.takeIf { it in 0..6 && observedAtMs != null && nowMs - observedAtMs in 0..15_000 }
        // Forecast headroom is reported in diagnostics and drives cheaper optional-work
        // rungs; a heat proxy never constrains a proven-healthy encoded cadence here.
        val forecast = headroom?.takeIf { it.isFinite() && it >= 0f }?.let { it >= 0.9f } == true
        history.keys.retainAll(signals.map { it.id }.toSet())
        return signals.associate { signal ->
            val requested = signal.requestedFps.coerceIn(1, 120)
            val h = history.getOrPut(signal.id) { History(requested) }
            h.fps = minOf(h.fps, requested)
            val codecPressure = signal.backpressured || signal.encoderBelowBand
            val osThermalPressure = os != null && os >= 3
            // Heat proxies never halve a proven-healthy 60 FPS encoder; they are
            // handled by optional-work, preview and mailbox-slot policies instead.
            val pressure = codecPressure || osThermalPressure
            if (pressure) { if (h.pressureAt == null) h.pressureAt = nowMs; h.coolAt = null }
            else h.pressureAt = null
            val critical = os != null && os >= 4
            val sustained = h.pressureAt?.let { nowMs - it >= 10_000 } == true
            var tier = if (pressure) Tier.WARNING else Tier.NORMAL
            if (critical || sustained) {
                h.thermal = h.thermal || osThermalPressure
                // Severe cap: at most half the requested FPS, floored at 15, so it
                // reduces a 30 FPS stream (30→15) instead of clamping at a flat 30.
                // Critical OS pressure keeps the hard 15 FPS floor.
                val cap = if (critical) 15 else minOf(requested, maxOf(15, requested / 2))
                h.fps = minOf(h.fps, requested, cap)
                tier = if (critical) Tier.CRITICAL else Tier.CONSTRAINED
            } else if (h.fps < requested) {
                tier = Tier.RECOVERING
                val cool = !pressure && (!h.thermal || os == null || os <= 1)
                if (cool) {
                    if (h.coolAt == null) h.coolAt = nowMs
                    // OS-confirmed thermal recovery keeps the cautious 120 s step;
                    // a proven codec-pressure step-down recovers in 30 s once
                    // measured output is back in band (60→45→60 in one minute).
                    val coolWindowMs = if (h.thermal && os != null) 120_000L else 30_000L
                    if (nowMs - h.coolAt!! >= coolWindowMs) {
                        h.fps = minOf(requested, h.fps + 15)
                        h.coolAt = nowMs
                        if (h.fps == requested) { tier = Tier.NORMAL; h.thermal = false }
                    }
                } else h.coolAt = null
            }
            signal.id to Decision(h.fps, tier,
                if (h.fps < requested) "Encoded workload safety: ${h.fps} FPS admission cap (requested $requested); $tier, " +
                    "OS=${os ?: "unavailable"}, forecastPressure=$forecast, consumerPressure=${signal.backpressured}, " +
                    "deviceHeatPressure=$deviceHeat, multiStreamAggregatePressure=${signal.multiStreamSustainedExcess}. " +
                    "Resolution/bitrate/audio unchanged."
                else "Encoded admission target $requested FPS; $tier. " +
                    "deviceHeatPressure=$deviceHeat, multiStreamAggregatePressure=${signal.multiStreamSustainedExcess}. " +
                    "Actual delivered FPS must be measured.")
        }
    }
}
