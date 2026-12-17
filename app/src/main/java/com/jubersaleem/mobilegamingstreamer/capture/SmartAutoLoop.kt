package com.jubersaleem.mobilegamingstreamer.capture

/**
 * The ONE owned Smart Auto evaluation loop for an active session.
 *
 * Wraps the existing advisory surface ([RuntimeAdaptationBridge] via
 * [AsiCoordinator]) so a single authoritative evaluation exists per session —
 * never a second controller. It is bounded:
 *  - at most one full evaluation per [minIntervalMs] unless the caller forces;
 *  - depth-aware: a cached decision produced from shallow (device-only) inputs
 *    is never reused for a caller that supplied full (streaming/multistream/
 *    transaction) inputs — the deeper inputs always drive a fresh evaluation;
 *  - session-fenced: [retire] drops the cached decision so nothing downstream
 *    acts on stale evidence; a session handover creates a fresh loop instance.
 *
 * No OS access, no threads, no per-frame work. Pure Kotlin.
 */
internal class SmartAutoLoop(
    private val minIntervalMs: Long,
    private val evaluateNow: (Long, RuntimeAdaptationBridge.Inputs) -> RuntimeAdaptationCoordinator.Decision?
) {
    private var lastRealMs: Long = Long.MIN_VALUE
    private var lastDepth: InputDepth = InputDepth.SHALLOW
    private var lastDecision: RuntimeAdaptationCoordinator.Decision? = null
    private var retired: Boolean = false

    enum class InputDepth { SHALLOW, FULL }

    private fun depthOf(inputs: RuntimeAdaptationBridge.Inputs): InputDepth =
        if (inputs.measuredFps != null || inputs.targetFps > 0 || inputs.backpressured ||
            inputs.multistreamHasEvidence || inputs.transactionInFlight) InputDepth.FULL
        else InputDepth.SHALLOW

    val isRetired: Boolean get() = retired

    /** Retire the loop (session teardown). All cached state is dropped; callers get null. */
    @Synchronized
    fun retire() {
        retired = true
        lastDecision = null
        lastRealMs = Long.MIN_VALUE
    }

    /** Reset for a new explicit evaluation cycle (caller-controlled). */
    @Synchronized
    fun reset() {
        retired = false
        lastDecision = null
        lastRealMs = Long.MIN_VALUE
    }

    /**
     * Evaluate the unified arbitration. Returns the most recent decision within
     * the interval (cheap, no recompute) or a fresh one when the cadence
     * elapsed / input depth deepened / force requested.
     *
     * @return null when retired or when evaluation is impossible. Backwards
     *         timestamps are refused WITHOUT invoking the evaluator and WITHOUT
     *         mutating the cached decision — an invalid request never refreshes
     *         the cadence clock or overwrites a valid prior decision.
     *         Callers must treat null as "no authoritative advisory" and keep
     *         their existing behavior — never claim recovery from nothing.
     */
    @Synchronized
    fun evaluate(nowMs: Long, inputs: RuntimeAdaptationBridge.Inputs, force: Boolean = false): RuntimeAdaptationCoordinator.Decision? {
        if (retired || nowMs < 0) return null
        if (lastRealMs != Long.MIN_VALUE && nowMs < lastRealMs) {
            // Backwards-moving clock after a valid evaluation: refuse; the
            // evaluator must not run on untrusted evidence and the cache stands.
            return null
        }
        val depth = depthOf(inputs)
        val cached = lastDecision
        // Reuse the cached decision when it satisfies the caller's depth:
        //  - same depth (shallow rides shallow, full rides full), or
        //  - a shallow caller riding a cached FULL decision.
        // A full request never reuses a shallow cached decision.
        if (!force && cached != null && nowMs - lastRealMs in 0 until minIntervalMs &&
            (lastDepth == depth || (lastDepth == InputDepth.FULL && depth == InputDepth.SHALLOW))) {
            return cached
        }
        val decision = evaluateNow(nowMs, inputs) ?: return null
        lastRealMs = nowMs
        lastDecision = decision
        lastDepth = depth
        return decision
    }
}
