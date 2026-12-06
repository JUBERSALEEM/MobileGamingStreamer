package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.roundToInt

/**
 * N6 sustainable-throughput governor (pure).
 *
 * The coordinator's per-encoder bitrate proposal policy. It uses local
 * socket writes, queue pressure and codec/capture gates; socket writes are
 * not a measurement of receiver delivery or available network capacity.
 * Invalid or stale signals hold rather than authorizing a proposal.
 *
 * Contract (each rule is pinned by tests):
 * - CEILING: the target never exceeds the user's requested bitrate
 *   (the manual setting is the ceiling; the governor hunts below
 *   it). FLOOR: never below the profile minimum.
 * - GRADUAL: decrease at most one rung (or undo the last upward probe);
 *   increase by at most 15% and never past the next rung or user ceiling.
 * - MARGIN: step down only with fresh queue/drop pressure AND measured throughput below
 *   85% of the applied rate. Gradual upward probes require sustained clear queues
 *   and measured writes near the current target, not fictitious spare capacity.
 * - HYSTERESIS: down needs 3 consecutive pressured samples, up
 *   needs 12 consecutive relieved ones (at the 5s watchdog cadence:
 *   ~15s to shed load, ~60s of stability to add it back).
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
    /** A probe only when measured local writes sustain this fraction of the current target. */
    val recoveryFraction: Double = 0.90,
    /** Limit each exploratory increase; accepted socket writes do not prove headroom. */
    val maxProbeFraction: Double = 0.15,
    /** Consecutive pressured samples before a down-step. */
    val downTicks: Int = 3,
    /** Consecutive relieved samples before an up-step. */
    val upTicks: Int = 12,
    /** Quiet period after any change before another down-step. */
    val downCooldownMs: Long = 20_000L,
    /** Quiet period after any change before an up-step. */
    val upCooldownMs: Long = 90_000L
) {
    init {
        require(marginDown in 0.0..1.0 && recoveryFraction > 0.0 && recoveryFraction <= 1.0 &&
            maxProbeFraction > 0.0 && maxProbeFraction <= 0.25 && downTicks > 0 && upTicks > 0 &&
            downCooldownMs >= 0 && upCooldownMs >= 0)
    }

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
        /** Fresh queue, congestion or drop evidence; low encoded content rate alone is not congestion. */
        val queuePressure: Boolean = false,
        /** Optional same-window, per-destination socket-write rate; never capacity. */
        val socketWriteBps: Double? = null,
        /** Stable local output slot for this rate; a change resets its smoothing. */
        val socketSource: Int? = null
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
    private var probeOrigin: Int? = null
    private var lastSocketSource: Int? = null
    /** Smoothed measured throughput (bps) over valid samples. */
    var measuredBps: Double = 0.0
        private set
    private var pressuredRun = 0
    private var relievedRun = 0
    private var lastChangeMs = Long.MIN_VALUE / 2

    /** Ladder: in-range presets plus floor and ceiling (ascending). */
    fun ladder(profileMinBps: Int, requestedBps: Int, quality: String, fps: Int): List<Int> {
        val range = BitratePolicy.rangeFor(quality, fps)
        val floor = maxOf(profileMinBps, range.minBps, BitratePolicy.GLOBAL_MIN_BPS)
        val ceiling = minOf(requestedBps, range.maxBps, BitratePolicy.GLOBAL_MAX_BPS)
        if (ceiling < floor) return emptyList()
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
            probeOrigin = null
        }
        lastApplied = sample.appliedBps
        if (!sample.signalValid || sample.socketWriteBps?.let { !it.isFinite() || it < 0.0 } == true) {
            rebaseline(sample)
            return Decision.Hold
        }
        if (sample.socketSource != lastSocketSource) {
            lastSocketSource = sample.socketSource
            measuredBps = 0.0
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
        if (dtMs <= 0L || dtMs > 15_000L || (sample.socketWriteBps == null && deltaBytes < 0L)) {
            measuredBps = 0.0
            pressuredRun = 0
            relievedRun = 0
            return Decision.Hold
        }
        val instantBps = sample.socketWriteBps ?: (deltaBytes * 8.0 * 1_000.0 / dtMs.toDouble())
        measuredBps = if (measuredBps <= 0.0) instantBps
        else measuredBps * 0.6 + instantBps * 0.4

        val rungs = ladder(sample.profileMinBps, sample.requestedBps, quality, fps)
        val applied = sample.appliedBps
        val ladderDown = rungs.filter { it < applied }.maxOrNull()
        val downTarget = listOfNotNull(ladderDown, probeOrigin?.takeIf { it < applied }).maxOrNull()
        val nextRung = rungs.filter { it > applied }.minOrNull()
        val upTarget = nextRung?.let { minOf(it, (applied * (1.0 + maxProbeFraction)).roundToInt().coerceAtLeast(applied + 1)) }

        if (sample.queuePressure && measuredBps < applied * marginDown) {
            pressuredRun++
            relievedRun = 0
        } else {
            pressuredRun = 0
            if (!sample.queuePressure && upTarget != null && measuredBps >= applied * recoveryFraction) {
                relievedRun++
            } else {
                relievedRun = 0
            }
        }

        if (downTarget != null && pressuredRun >= downTicks &&
            sample.nowMs - lastChangeMs >= downCooldownMs
        ) {
            // A proposal is not a successful command: the coordinator may reject it
            // or the setter may fail. Do not start a change cooldown here.
            pressuredRun = 0
            relievedRun = 0
            return Decision.StepDown(
                downTarget,
                "queue pressure and measured ${mbps(measuredBps)} < ${mbps(applied * marginDown)} " +
                    "($downTicks samples) → ${mbps(downTarget.toDouble())}"
            )
        }
        if (upTarget != null && relievedRun >= upTicks &&
            sample.nowMs - lastChangeMs >= upCooldownMs
        ) {
            pressuredRun = 0
            relievedRun = 0
            return Decision.StepUp(
                upTarget,
                "cautious recovery probe: clear queues and local writes ${mbps(measuredBps)} " +
                    "for $upTicks samples; capacity and receiver remain unverified → ${mbps(upTarget.toDouble())}"
            )
        }
        return Decision.Hold
    }

    /** A setter returned successfully; this is a submitted target, not observed output.
     * Rejected proposals and failed setters must not consume a successful-change cooldown. */
    fun onCommandSubmitted(nowMs: Long, targetBps: Int) {
        require(nowMs >= 0 && targetBps > 0)
        lastChangeMs = nowMs
        probeOrigin = if (lastApplied > 0 && targetBps > lastApplied) lastApplied else null
        lastApplied = targetBps
        pressuredRun = 0
        relievedRun = 0
    }

    /** A reconnect or missing input invalidates evidence, not a recent user/auto cooldown. */
    fun resetEvidence() {
        hasBaseline = false
        lastBytes = 0L
        lastTs = 0L
        lastSocketSource = null
        measuredBps = 0.0
        pressuredRun = 0
        relievedRun = 0
    }

    /** Fresh session: forget every baseline, streak, and cooldown. */
    fun startSession() {
        hasBaseline = false
        lastBytes = 0L
        lastTs = 0L
        lastApplied = 0
        lastSocketSource = null
        measuredBps = 0.0
        pressuredRun = 0
        relievedRun = 0
        probeOrigin = null
        lastChangeMs = Long.MIN_VALUE / 2
    }

    private fun rebaseline(sample: Sample) {
        hasBaseline = true
        lastBytes = sample.bytesSendTotal
        lastTs = sample.nowMs
        measuredBps = 0.0
        pressuredRun = 0
        relievedRun = 0
    }

    private fun mbps(bps: Double): String {
        return String.format(java.util.Locale.US, "%.1f Mbps", bps / 1_000_000.0)
    }
}
