package com.jubersaleem.mobilegamingstreamer.capture

/**
 * N6 sustainable-throughput governor (pure).
 *
 * The ONLY automatic bitrate control in the app, and it is narrow
 * by construction: it follows MEASURED DELIVERED throughput (bytes
 * the socket actually accepted, reset-aware across reconnects) and
 * nothing else. Capture state, encoder fps, queue depth, and drops
 * only GATE the signal (an invalid signal holds — it never steps).
 *
 * Contract (each rule is pinned by tests):
 * - CEILING: the target never exceeds the user's requested bitrate
 *   (the manual setting is the ceiling; the governor hunts below
 *   it). FLOOR: never below the GLOBAL minimum. The profile minimum
 *   is the PREFERRED floor — it is only crossed when measured
 *   delivery sits under sustained pressure at that rate (device-
 *   reported: a weak uplink could previously get stuck at a floor
 *   the network could never carry, and YouTube never confirmed
 *   LIVE). Every step below the profile minimum says so in its
 *   proof string.
 * - GRADUAL: one ladder rung per change (presets plus the global
 *   floor and the requested value).
 * - MARGIN: step down only while measured throughput sits below
 *   85% of the applied rate; step up only while it covers 125% of
 *   the next rung up.
 * - HYSTERESIS: down needs 3 consecutive pressured samples, up
 *   needs 12 consecutive relieved ones (at the 5s watchdog cadence:
 *   ~15s to shed load, ~60s of stability to add it back).
 * - RAPID DESCENT: while the caller marks the session as not yet
 *   confirmed live and starving ([Sample.rapidDown]), down
 *   hysteresis collapses to ONE sample with a 10s cooldown, so the
 *   rate reaches sustainable ground in about a minute instead of
 *   after YouTube's confirmation window has already failed.
 * - COOLDOWN: 20s after any change before another down-step, 90s
 *   before an up-step. A manual change re-arms the cooldown.
 * - INVALID SIGNAL: unconfirmed session, open reconnect episode,
 *   interrupted capture, or quiet encoder → HOLD, streaks reset,
 *   byte baseline re-armed (recovery never sees a false cliff).
 * - NO RESTARTS: decisions are applied with the encoder's on-the-fly
 *   setter only — the service pins a single call site shared with
 *   the manual path, and no prepare/release appears in the adjust
 *   path (see the N-structure test).
 *
 * Every decision carries a human reason string — the applied-rate
 * proof the UI shows ("6.0 → 4.0 Mbps · low throughput · 12:03").
 *
 * Pure Kotlin with no Android dependencies.
 */
class SustainableAbrPolicy(
    /** Step down while measured < applied × [marginDown]. */
    val marginDown: Double = 0.85,
    /** Step up only while measured ≥ next × [headroomUp]. */
    val headroomUp: Double = 1.25,
    /** Consecutive pressured samples before a down-step. */
    val downTicks: Int = 3,
    /** Consecutive relieved samples before an up-step. */
    val upTicks: Int = 12,
    /** Quiet period after any change before another down-step. */
    val downCooldownMs: Long = 20_000L,
    /** Quiet period after any change before an up-step. */
    val upCooldownMs: Long = 90_000L,
    /** Down cooldown while [Sample.rapidDown] is marked. */
    val rapidDownCooldownMs: Long = 10_000L
) {
    data class Sample(
        val nowMs: Long,
        /** Cumulative library bytes accepted by the socket. */
        val bytesSendTotal: Long,
        /** Bitrate currently applied to the encoder. */
        val appliedBps: Int,
        /** User-requested bitrate (the ceiling). */
        val requestedBps: Int,
        /** Active profile floor (never stepped below). */
        val profileMinBps: Int,
        /** True only when delivery evidence is meaningful this tick. */
        val signalValid: Boolean,
        /**
         * True while the session is still not confirmed live and the
         * upload is starving: down hysteresis collapses to one sample
         * with a short cooldown so the rate reaches sustainable ground
         * before YouTube's confirmation window burns out.
         */
        val rapidDown: Boolean = false
    )

    sealed interface Decision {
        data object Hold : Decision
        data class StepDown(val targetBps: Int, val reason: String) : Decision
        data class StepUp(val targetBps: Int, val reason: String) : Decision
    }

    private var hasBaseline = false
    private var lastBytes = 0L
    private var lastTs = 0L
    private var lastApplied = 0
    /** Smoothed measured throughput (bps) over valid samples. */
    var measuredBps: Double = 0.0
        private set
    private var pressuredRun = 0
    private var relievedRun = 0
    private var lastChangeMs = Long.MIN_VALUE / 2

    /**
     * Ladder: presets plus the GLOBAL floor and the requested ceiling
     * (ascending). The profile minimum is NOT the hard floor any more —
     * the network decides sustainability, and sustained measured
     * pressure may descend below it (down to the global minimum), with
     * the proof string saying so. A floor above the requested value
     * would pin the governor where the network cannot survive
     * (device-reported).
     */
    fun ladder(profileMinBps: Int, requestedBps: Int, quality: String, fps: Int): List<Int> {
        val range = BitratePolicy.rangeFor(quality, fps)
        val floor = BitratePolicy.GLOBAL_MIN_BPS
        val ceiling = minOf(requestedBps, range.maxBps, BitratePolicy.GLOBAL_MAX_BPS)
            .coerceAtLeast(floor)
        val rungs = mutableSetOf(floor, ceiling)
        for (preset in BitratePolicy.PRESETS_MBPS) {
            val bps = preset * 1_000_000
            if (bps in floor..ceiling) rungs.add(bps)
        }
        return rungs.sorted()
    }

    fun update(sample: Sample, quality: String, fps: Int): Decision {
        // An externally moved rate (manual tap, profile fallback)
        // re-arms everything: fresh streaks, fresh cooldown.
        if (hasBaseline && sample.appliedBps != lastApplied) {
            pressuredRun = 0
            relievedRun = 0
            lastChangeMs = sample.nowMs
        }
        lastApplied = sample.appliedBps
        if (!sample.signalValid) {
            rebaseline(sample)
            return Decision.Hold
        }
        if (!hasBaseline) {
            rebaseline(sample)
            return Decision.Hold
        }
        val dtMs = sample.nowMs - lastTs
        val deltaBytes = sample.bytesSendTotal - lastBytes
        lastBytes = sample.bytesSendTotal
        lastTs = sample.nowMs
        // Counter reset (reconnect) or stalled clock: re-arm quietly.
        if (dtMs <= 0L || deltaBytes < 0L) {
            pressuredRun = 0
            relievedRun = 0
            return Decision.Hold
        }
        val instantBps = deltaBytes * 8.0 * 1_000.0 / dtMs.toDouble()
        measuredBps = if (measuredBps <= 0.0) instantBps
        else measuredBps * 0.6 + instantBps * 0.4

        val rungs = ladder(sample.profileMinBps, sample.requestedBps, quality, fps)
        val applied = sample.appliedBps
        val downTarget = rungs.filter { it < applied }.maxOrNull()
        val upTarget = rungs.filter { it > applied }.minOrNull()

        if (measuredBps < applied * marginDown) {
            pressuredRun++
            relievedRun = 0
        } else {
            pressuredRun = 0
            if (upTarget != null && measuredBps >= upTarget * headroomUp) {
                relievedRun++
            } else {
                relievedRun = 0
            }
        }

        val downTicksNeeded = if (sample.rapidDown) 1 else downTicks
        val downWaitMs = if (sample.rapidDown) rapidDownCooldownMs else downCooldownMs
        if (downTarget != null && pressuredRun >= downTicksNeeded &&
            sample.nowMs - lastChangeMs >= downWaitMs
        ) {
            lastChangeMs = sample.nowMs
            pressuredRun = 0
            relievedRun = 0
            val proof = "measured ${mbps(measuredBps)} < ${mbps(applied * marginDown)} " +
                "($downTicksNeeded sample${if (downTicksNeeded == 1) "" else "s"}) → " +
                mbps(downTarget.toDouble())
            val belowMin = if (downTarget < sample.profileMinBps) {
                " · below the ${mbps(sample.profileMinBps.toDouble())} profile minimum"
            } else ""
            return Decision.StepDown(downTarget, proof + belowMin)
        }
        if (upTarget != null && relievedRun >= upTicks &&
            sample.nowMs - lastChangeMs >= upCooldownMs
        ) {
            lastChangeMs = sample.nowMs
            pressuredRun = 0
            relievedRun = 0
            return Decision.StepUp(
                upTarget,
                "measured ${mbps(measuredBps)} ≥ ${mbps(upTarget * headroomUp)} " +
                    "($upTicks samples) → ${mbps(upTarget.toDouble())}"
            )
        }
        return Decision.Hold
    }

    /** Fresh session: forget every baseline, streak, and cooldown. */
    fun startSession() {
        hasBaseline = false
        lastBytes = 0L
        lastTs = 0L
        lastApplied = 0
        measuredBps = 0.0
        pressuredRun = 0
        relievedRun = 0
        lastChangeMs = Long.MIN_VALUE / 2
    }

    private fun rebaseline(sample: Sample) {
        hasBaseline = true
        lastBytes = sample.bytesSendTotal
        lastTs = sample.nowMs
        pressuredRun = 0
        relievedRun = 0
    }

    private fun mbps(bps: Double): String {
        return String.format(java.util.Locale.US, "%.1f Mbps", bps / 1_000_000.0)
    }
}
