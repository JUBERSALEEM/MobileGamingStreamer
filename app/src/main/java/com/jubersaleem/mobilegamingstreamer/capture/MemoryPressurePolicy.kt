package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Intelligent memory-pressure protection — optional-work-first, never destructive.
 *
 * Detects sustained memory pressure (low-memory events, low available headroom,
 * queue occupancy) and forces optional work off — preview rendering, overlay/scene
 * animation, nonessential effects — BEFORE touching capture/encoding/transport. Never
 * triggers unsafe codec or EGL teardown and never releases resources that may still be in
 * use; all retirement goes through the existing generation/retirement fences.
 *
 * Replaces nothing; composes over the existing memory-observation path (the service's
 * heartbeat reads ActivityManager.MemoryInfo + DeviceVitals). Sustained pressure needs
 * [sustainedPressureMs] before it is reported, so a one-shot allocation spike cannot
 * oscillate the policy. Recovery restores optional work only after [recoverEvidenceMs]
 * of sustained healthy evidence. Unknown memory evidence never reports healthy.
 *
 * Pure Kotlin, caller-injected timestamps, identity fenced via the caller.
 */
internal class MemoryPressurePolicy(
    private val sustainedPressureMs: Long = 10_000L,
    private val recoverEvidenceMs: Long = 120_000L,
    private val queuePressureBytesHigh: Long = 256_000_000L
) {
    enum class Level { OK, WARNING, CONSTRAINED }

    data class Decision(
        val level: Level,
        val previewLimited: Boolean,
        val overlayLimited: Boolean,
        val effectsLimited: Boolean,
        val memoryEmergency: Boolean,
        val message: String
    ) {
        val active: Boolean get() = level != Level.OK
    }

    private var pressureSinceMs: Long? = null
    private var coolSinceMs: Long? = null
    private var limited: Boolean = false
    private var emergencySinceMs: Long? = null
    private var lastNowMs: Long = 0L

    fun reset() {
        pressureSinceMs = null; coolSinceMs = null; limited = false
        emergencySinceMs = null; lastNowMs = 0L
    }

    /**
     * Update from one bounded as-of snapshot.
     *
     * @param nowMs current time (elapsed-realtime ms)
     * @param snapshot the unified evidence snapshot (session-fenced)
     * @param queueBytes optional queue-occupancy evidence (bounded, caller-measured; not read here)
     */
    fun update(nowMs: Long, snapshot: RuntimePerformanceEvidence.Snapshot, queueBytes: Long? = null): Decision {
        require(nowMs >= 0)
        if (nowMs < lastNowMs) { reset() }
        lastNowMs = nowMs

        if (snapshot.sessionStale) {
            return decision(Level.CONSTRAINED, true, true, true, true, "memory evidence stale or session-fenced; optional work limited, never release live resources")
        }

        val memorySeverity = snapshot.device.memorySeverity
        if (memorySeverity == RuntimePerformanceEvidence.Severity.UNKNOWN) {
            // UNKNOWN is never healthy: hold optional work limited, never release live resources.
            return decision(Level.WARNING, true, true, false, false,
                "memory evidence unknown or stale: optional work limited; live codec/capture/transport untouched")
        }
        val headroomFraction = snapshot.device.headroomFraction
        val queueHigh = queueBytes != null && queueBytes >= queuePressureBytesHigh
        val critical = memorySeverity == RuntimePerformanceEvidence.Severity.CRITICAL || headroomFraction != null && headroomFraction < 0.08f
        val constrained = memorySeverity == RuntimePerformanceEvidence.Severity.CONSTRAINED || queueHigh || headroomFraction != null && headroomFraction < 0.15f
        val warning = memorySeverity == RuntimePerformanceEvidence.Severity.WARNING || headroomFraction != null && headroomFraction < 0.25f

        val pressure = critical || constrained || warning || queueHigh
        if (pressure) {
            if (pressureSinceMs == null) pressureSinceMs = nowMs
            coolSinceMs = null
            if (critical) { if (emergencySinceMs == null) emergencySinceMs = nowMs } else emergencySinceMs = null
        } else {
            pressureSinceMs = null
            emergencySinceMs = null
            if (coolSinceMs == null) coolSinceMs = nowMs
        }

        if (critical) {
            // Immediate emergency — optional work off, never release live resources.
            return decision(Level.CONSTRAINED, true, true, true, true,
                "critical memory pressure (headroom ${headroomFraction?.let { "%.0f%%".format(it * 100) } ?: "unknown"}): optional work stopped; live codec/capture/transport/retirement untouched")
        }

        if (pressure) {
            val sustained = pressureSinceMs != null && (nowMs - pressureSinceMs!!) >= sustainedPressureMs
            if (sustained || constrained) {
                // Sustained pressure or explicit constrained reading: optional work down.
                limited = true
            }
        } else {
            // Healthy — restore after the evidence window.
            if (coolSinceMs?.let { nowMs - it >= recoverEvidenceMs } == true) {
                limited = false
                coolSinceMs = null
            }
        }

        return if (limited) {
            val headroom = headroomFraction?.let { "%.0f%%".format(it * 100) } ?: "unknown"
            decision(Level.CONSTRAINED, true, true, limited && constrained, false,
                "memory pressure ($headroom headroom): optional preview/overlay/effects limited; live resources protected")
        } else {
            decision(Level.OK, false, false, false, false,
                "memory evidence healthy (${headroomFraction?.let { "%.0f%%".format(it * 100) } ?: "unknown"} headroom); optional work available")
        }
    }

    private fun decision(level: Level, previewLimited: Boolean, overlayLimited: Boolean,
                         effectsLimited: Boolean, memoryEmergency: Boolean, message: String): Decision =
        Decision(level, previewLimited, overlayLimited, effectsLimited, memoryEmergency, message)
}
