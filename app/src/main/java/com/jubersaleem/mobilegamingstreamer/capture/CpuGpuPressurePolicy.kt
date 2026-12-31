package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Intelligent CPU/GPU pressure management — converges on the unified runtime evidence.
 *
 * CPU is observed directly from [RuntimePerformanceEvidence.DeviceSnapshot.cpuPercent]
 * (and its derived [RuntimePerformanceEvidence.Severity]). GPU is deliberately honest
 * about what it cannot measure: no direct GPU telemetry exists on the supported Android
 * API surface, so the GPU leg always reports UNKNOWN and never claims numbers it cannot
 * verify. GPU-side pressure is visible only as indirect evidence (encoder/streaming
 * severity), which is never read as GPU-healthy.
 *
 * Rules:
 *  - sustained CPU pressure (not a single sample) before any rung change;
 *  - one recovery step per 120 s of sustained healthy evidence;
 *  - 30 s cooldown between non-emergency rung changes;
 *  - session-fenced or stale evidence → limited optional work, never recovery;
 *  - never claim GPU capacity: GPU is always UNKNOWN; CPU claims only what the bounded,
 *    as-of evidence supports.
 *
 * Bounded, allocation-light, pure Kotlin. No OS access, no per-frame work.
 */
internal class CpuGpuPressurePolicy(
    private val sustainedMs: Long = 10_000L,
    private val recoverMs: Long = 120_000L,
    private val cooldownMs: Long = 30_000L
) {
    enum class Level { NORMAL, WARNING, CONSTRAINED, CRITICAL }

    data class Decision(
        val level: Level,
        val backgroundOff: Boolean,
        val effectsOff: Boolean,
        val message: String,
        /** GPU reports UNKNOWN by construction; never claimed healthy. */
        val gpuAvailable: Boolean = false
    ) {
        val needsAdaptation: Boolean get() = level != Level.NORMAL
    }

    private var lastLevel: Level = Level.NORMAL
    private var pressureSinceMs: Long? = null
    private var healthySinceMs: Long? = null
    private var lastChangeMs: Long = Long.MIN_VALUE
    private var lastNowMs: Long = 0L

    fun reset() {
        lastLevel = Level.NORMAL; pressureSinceMs = null; healthySinceMs = null
        lastChangeMs = Long.MIN_VALUE; lastNowMs = 0L
    }

    fun update(nowMs: Long, snapshot: RuntimePerformanceEvidence.Snapshot): Decision {
        require(nowMs >= 0)
        if (nowMs < lastNowMs) { reset() }
        lastNowMs = nowMs

        val device = snapshot.device
        val sessionStale = snapshot.sessionStale

        if (sessionStale) {
            return decision(Level.CONSTRAINED, true, true,
                "CPU/GPU evidence stale or session-fenced — limited adaptive work, never claim recovery")
        }

        val cpuSeverity = device.cpuSeverity
        val cpuPercent = device.cpuPercent

        val constrainedEvidence = cpuSeverity == RuntimePerformanceEvidence.Severity.CONSTRAINED
        val warningEvidence = cpuSeverity == RuntimePerformanceEvidence.Severity.WARNING

        if (constrainedEvidence || warningEvidence) {
            if (pressureSinceMs == null) pressureSinceMs = nowMs
            healthySinceMs = null
        } else {
            pressureSinceMs = null
            if (cpuSeverity == RuntimePerformanceEvidence.Severity.OK) {
                if (healthySinceMs == null) healthySinceMs = nowMs
            } else healthySinceMs = null
        }
        val sustained = pressureSinceMs != null && (nowMs - pressureSinceMs!!) >= sustainedMs
        val healthyStreak = healthySinceMs != null && (nowMs - healthySinceMs!!) >= recoverMs

        val target = when {
            constrainedEvidence && sustained -> Level.CRITICAL
            constrainedEvidence -> Level.CONSTRAINED
            warningEvidence && sustained -> Level.CONSTRAINED
            warningEvidence -> Level.WARNING
            healthyStreak && lastLevel != Level.NORMAL -> Level.NORMAL
            else -> lastLevel
        }

        if (target != lastLevel) {
            if (lastChangeMs == Long.MIN_VALUE || (nowMs - lastChangeMs) >= cooldownMs) {
                lastLevel = target
                lastChangeMs = nowMs
            }
        }

        return when (lastLevel) {
            Level.CRITICAL -> Decision(Level.CRITICAL, true, true,
                "CPU pressure critical (${cpuPercent?.let { "%.0f%%".format(it) } ?: "unknown"}): background/effects stopped")
            Level.CONSTRAINED -> Decision(Level.CONSTRAINED, true, true,
                "CPU sustained pressure: preview/effects work reduced")
            Level.WARNING -> Decision(Level.WARNING, false, true,
                "CPU warning: effects work reduced; capture/render/encode untouched")
            Level.NORMAL -> Decision(Level.NORMAL, false, false,
                "CPU evidence healthy")
        }
    }

    private fun decision(level: Level, backgroundOff: Boolean, effectsOff: Boolean, message: String) =
        Decision(level, backgroundOff, effectsOff, message)
}
