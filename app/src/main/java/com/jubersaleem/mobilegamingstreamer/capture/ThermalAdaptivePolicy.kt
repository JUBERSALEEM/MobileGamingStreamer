package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Intelligent thermal adaptation ladder — the production thermal-adaptive decision layer.
 *
 * Composed ON TOP of the existing thermal machinery ([ThermalWorkloadPolicy] preview cap,
 * [EncodedWorkloadGovernor] encoded-admission cap, [PerOutputThermalPolicy] safe slots),
 * never replacing them. This policy decides WHICH rung to sit on and WHEN to sit on it,
 * with the adaptation order the device actually wants — background work first, preview next,
 * nonessential rendering third, stream FPS only when device pressure outlasts the cheap rungs,
 * resolution/bitrate only when the FPS step is insufficient and the encoder is genuinely unable
 * to sustain the active stream.
 *
 * Honest constraints:
 *  - OS / forecast thermal evidence is an observation, never a Celsius claim.
 *  - Sustained-trend detection: a single sample never triggers a rung change; sustained
 *    warning-class evidence must persist for [sustainedPressureMs] before escalation.
 *  - Hysteresis: recovery restores ONE rung per [recoverEvidenceMs] of sustained healthy
 *    evidence; cooldown between any two non-critical rung changes.
 *  - Unknown thermal evidence never reads as healthy and never claims recovery.
 *  - Emergency: critical OS status takes effect immediately (not cooldown-gated) and stops
 *    background/preview/effects work; the encoded floor stays at the hard floor.
 *
 * Pure Kotlin. No OS access. Identity passed via `nowMs`; session fence via [RuntimePerformanceEvidence.Snapshot.sessionStale].
 */
internal class ThermalAdaptivePolicy(
    private val sustainedPressureMs: Long = 10_000L,
    private val recoverEvidenceMs: Long = 120_000L,
    private val levelChangeCooldownMs: Long = 30_000L,
    private val defaultPreviewCap: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS,
    private val constrainedPreviewCap: Int = 30,
    private val emergencyPreviewCap: Int = 15,
    private val emergencyEncodedCap: Int = 15,
    /** Session-wide encoded admission cap when sustained aggregate multi-stream heat is proven. */
    private val sustainedHeatEncodedCap: Int = 24
) {
    enum class Level { NORMAL, WARNING, CONSTRAINED, CRITICAL }

    data class Decision(
        val level: Level,
        val previewCapFps: Int,
        /** Encoded-admission cap; null = leave the existing admission path alone. */
        val encodedCapFps: Int?,
        val backgroundOff: Boolean,
        val effectsOff: Boolean,
        val message: String
    ) {
        val needsAdaptation: Boolean get() = level != Level.NORMAL
    }

    private var lastLevel: Level = Level.NORMAL
    private var pressureSinceMs: Long? = null
    private var coolSinceMs: Long? = null
    private var lastChangeMs: Long = Long.MIN_VALUE
    private var lastNowMs: Long = 0L

    fun reset() {
        lastLevel = Level.NORMAL; pressureSinceMs = null; coolSinceMs = null
        lastChangeMs = Long.MIN_VALUE; lastNowMs = 0L
    }

    /**
     * Update from one bounded as-of snapshot. Identity/staleness are carried inside the
     * snapshot; this policy degrades (never recovers) when evidence is session-fenced.
     */
    fun update(nowMs: Long, snapshot: RuntimePerformanceEvidence.Snapshot): Decision {
        require(nowMs >= 0)
        if (nowMs < lastNowMs) { // non-monotonic — reset history
            lastLevel = Level.NORMAL; pressureSinceMs = null; coolSinceMs = null; lastChangeMs = 0L
        }
        lastNowMs = nowMs

        if (snapshot.sessionStale) {
            // UNKNOWN — never claims recovery, keeps the conservative rung.
            return decision(Level.CONSTRAINED, true, true, constrainedPreviewCap, 20,
                "thermal evidence stale or session-fenced: limited adaptive work, never claim recovery")
        }

        val thermal = snapshot.device.thermalSeverity
        val headroom = snapshot.device.headroom
        val critical = thermal == RuntimePerformanceEvidence.Severity.CRITICAL
        val constrainedEvidence = thermal == RuntimePerformanceEvidence.Severity.CONSTRAINED
        val sustainedHeat = snapshot.device.sustainedHeatPressure
        val warningEvidence = thermal == RuntimePerformanceEvidence.Severity.WARNING || sustainedHeat
        val healthy = thermal == RuntimePerformanceEvidence.Severity.OK &&
            (headroom == null || headroom < 0.7f) && !sustainedHeat

        if (critical) {
            if (lastLevel != Level.CRITICAL) lastChangeMs = nowMs
            lastLevel = Level.CRITICAL
            pressureSinceMs = null; coolSinceMs = null
        } else {
            if (constrainedEvidence || warningEvidence) {
                if (pressureSinceMs == null) pressureSinceMs = nowMs
                coolSinceMs = null
            } else {
                pressureSinceMs = null
                if (healthy) { if (coolSinceMs == null) coolSinceMs = nowMs } else coolSinceMs = null
            }
            val sustained = pressureSinceMs != null && (nowMs - pressureSinceMs!!) >= sustainedPressureMs

            val target = when {
                constrainedEvidence && sustained -> Level.CONSTRAINED
                constrainedEvidence -> Level.WARNING            // fresh constrained evidence cools down before escalation
                warningEvidence && sustained -> Level.WARNING
                warningEvidence -> Level.WARNING
                healthy && lastLevel != Level.NORMAL && coolSinceMs?.let { nowMs - it >= recoverEvidenceMs } == true -> Level.NORMAL
                else -> lastLevel
            }

            if (target != lastLevel) {
                val cooldownPassed = lastChangeMs == Long.MIN_VALUE ||
                    (nowMs - lastChangeMs) >= levelChangeCooldownMs
                if (cooldownPassed) {
                    lastLevel = target
                    lastChangeMs = nowMs
                    if (target == Level.NORMAL) coolSinceMs = null
                }
            }
        }

        val encodedCap = if (sustainedHeat) sustainedHeatEncodedCap else constrainedEncodedCap
        return when (lastLevel) {
            Level.CRITICAL -> decision(Level.CRITICAL, true, true, emergencyPreviewCap, emergencyEncodedCap,
                "CRITICAL thermal pressure: background/preview/effects stopped; encoded cap ${emergencyEncodedCap} FPS; no automatic restore")
            Level.CONSTRAINED -> decision(Level.CONSTRAINED, true, true, constrainedPreviewCap, encodedCap,
                if (headroom != null) "constrained thermal pressure (${(headroom * 100).toInt()}% headroom): preview ${constrainedPreviewCap} FPS cap; background/effects stopped"
                else "constrained thermal pressure: preview ${constrainedPreviewCap} FPS cap; background/effects stopped")
            Level.WARNING -> decision(Level.WARNING, false, true, constrainedPreviewCap, encodedCap,
                if (sustainedHeat) "sustained aggregate multi-stream heat (device heat proxies): preview limited to ${constrainedPreviewCap} FPS and optional effects stopped; encoded FPS preserved while measured output is healthy"
                else "thermal warning: preview limited to ${constrainedPreviewCap} FPS and optional effects stopped; encoded FPS preserved while measured output is healthy")
            Level.NORMAL -> decision(Level.NORMAL, false, false, defaultPreviewCap, null,
                "thermal evidence healthy; no adaptation required")
        }
    }

    private val constrainedEncodedCap: Int get() = constrainedPreviewCap.coerceAtLeast(15)

    private fun decision(level: Level, backgroundOff: Boolean, effectsOff: Boolean, previewCapFps: Int,
                         encodedCapFps: Int?, message: String): Decision =
        Decision(level, previewCapFps, encodedCapFps, backgroundOff, effectsOff, message)
}
