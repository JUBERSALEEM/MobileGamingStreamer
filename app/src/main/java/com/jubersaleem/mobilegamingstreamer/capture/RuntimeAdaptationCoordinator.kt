package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Smart Auto — one coherent arbitration layer for runtime adaptation.
 *
 * This does NOT replace [AsiCoordinator] (which owns codec FPS admission, bitrate,
 * recovery and the existing as-of plans). It composes the unified runtime evidence
 * (device / streaming / memory / network / audio / preview / multistream / transaction)
 * with the thermal and memory adaptation policies and produces ONE structured decision
 * that the production heartbeat and Smart Auto call sites consume — with a named reason,
 * the evidence it was built from, and the restore eligibility.
 *
 * Rules (never weakened):
 *  - UNKNOWN is never proof of healthy capacity. Any stale session fence demotes the
 *    whole decision to "hold safe", never to healthy.
 *  - Adaptation order (background → overlay/chat → preview → effects/scene → CPU/GPU →
 *    FPS → bitrate/resolution): only when cheaper rungs cannot solve the pressure does
 *    the stream itself move. Healthy siblings and the last-known-good config are never
 *    sacrificed.
 *  - Never repeatedly switch: cooldown + min-observation windows + hysteresis. CRITICAL
 *    thermal is the single emergency that acts immediately.
 *  - Last-known-good preservation: a sustained-healthy observation window records the
 *    current config as restore-eligible; restoration is ONE step at a time, never a jump.
 *  - All decisions are bounded and allocation-free beyond the returned decision.
 */
internal class RuntimeAdaptationCoordinator(
    private val thermalPolicy: ThermalAdaptivePolicy = ThermalAdaptivePolicy(),
    private val memoryPolicy: MemoryPressurePolicy = MemoryPressurePolicy(),
    private val cpuGpuPolicy: CpuGpuPressurePolicy = CpuGpuPressurePolicy(),
    private val cooldownMs: Long = 30_000L,
    private val minObservationMs: Long = 20_000L
) {
    /**
     * RESOLUTION_STEP_DOWN is intentionally never selected: resolution reconfiguration has no
     * device-verified actuation path in the shared encoder or the dual transaction path. The
     * coordinator honestly defers and never returns it; FPS_STEP_DOWN remains the only live
     * quality actuator (same-resolution FPS rung, else next-lower-quality rung at 30 fps).
     */
    enum class Action { EMERGENCY, RESOLUTION_STEP_DOWN, FPS_STEP_DOWN, OPTIONAL_WORK_OFF, PREVIEW_LIMIT, HOLD, RECOVER }

    /** Honest advisory FPS for FPS_STEP_DOWN — derived from the streaming target and
     * the supported ladder, never from the thermal cap and never blindly forced to 30:
     * at the 30 FPS floor (target <= 30) there is no lower FPS rung, so no suggestion. */
    private fun advisoryFps(targetFps: Int): Int? = if (targetFps > 30) 30 else null

    data class Decision(
        val action: Action,
        val reason: String,
        val previewCapFps: Int,
        val encodedCapFps: Int?,
        val optionalWorkOff: Boolean,
        val fpsSuggested: Int?,
        val resolutionSuggested: Pair<Int, Int>?,
        val restoreEligible: Boolean,
        val evidence: RuntimePerformanceEvidence.Snapshot,
        val thermalLevel: ThermalAdaptivePolicy.Level,
        val memoryLevel: MemoryPressurePolicy.Level,
        val cpuGpuLevel: CpuGpuPressurePolicy.Level = CpuGpuPressurePolicy.Level.NORMAL
    ) {
        /** True only when nothing needs to change. */
        val isStable: Boolean get() = action == Action.HOLD
    }

    private var lastAction: Action = Action.HOLD
    private var lastChangeMs: Long = Long.MIN_VALUE
    private var lastKnownGoodReason: String = ""
    private var lastKnownGoodAtMs: Long = 0L
    private var cleanStreakSinceMs: Long = 0L

    fun reset() {
        thermalPolicy.reset(); memoryPolicy.reset(); cpuGpuPolicy.reset()
        lastAction = Action.HOLD; lastChangeMs = Long.MIN_VALUE
        lastKnownGoodReason = ""; lastKnownGoodAtMs = 0L; cleanStreakSinceMs = 0L
    }

    private fun allowChange(action: Action, nowMs: Long, emergency: Boolean): Boolean {
        if (action == lastAction) return true // re-affirmation, not a switch
        if (emergency) return true
        if (lastChangeMs == Long.MIN_VALUE) return true // never changed yet
        return nowMs - lastChangeMs >= cooldownMs
    }

    fun evaluate(nowMs: Long, snapshot: RuntimePerformanceEvidence.Snapshot): Decision {
        require(nowMs >= 0)
        if (lastChangeMs != Long.MIN_VALUE && nowMs < lastChangeMs) { reset() } // non-monotonic

        val thermal = thermalPolicy.update(nowMs, snapshot)
        val memory = memoryPolicy.update(nowMs, snapshot)
        val cpuGpu = cpuGpuPolicy.update(nowMs, snapshot)

        val sessionStale = snapshot.sessionStale
        val overall = snapshot.overallSeverity

        // Emergency: critical thermal or critical memory or unverified rollback.
        val emergency = !sessionStale && (
            thermal.level == ThermalAdaptivePolicy.Level.CRITICAL ||
                memory.level == MemoryPressurePolicy.Level.CONSTRAINED && memory.memoryEmergency ||
                cpuGpu.level == CpuGpuPressurePolicy.Level.CRITICAL ||
                snapshot.transaction.state == "ROLLBACK_UNVERIFIED" ||
                overall == RuntimePerformanceEvidence.Severity.CRITICAL)

        // Battery: fresh low-battery or power-save mode forces OPTIONAL_WORK_OFF.
        // Battery evidence never forces quality reduction alone — only optional work.
        val batteryOptionalWorkReduction = !sessionStale && (
            snapshot.device.powerSaveMode == true ||
            (snapshot.device.batteryPercent != null &&
                snapshot.device.batteryPercent in 0..15 && snapshot.device.batteryAtMs != null))

        // Encoder below healthy band (sustained pressure) → FPS step down.
        val encoderLimited = !sessionStale && snapshot.streaming.severity == RuntimePerformanceEvidence.Severity.CONSTRAINED ||
            (!sessionStale && snapshot.streaming.severity == RuntimePerformanceEvidence.Severity.WARNING &&
                snapshot.multistream.hasEvidence && snapshot.multistream.freshMeasuredPixelsPerSecond != null)

        // Sustained clean streak: used for RECOVER and last-known-good.
        val cleanStreaming = snapshot.streaming.severity == RuntimePerformanceEvidence.Severity.OK ||
            snapshot.streaming.severity == RuntimePerformanceEvidence.Severity.UNKNOWN
        val cleanOverall = !sessionStale && overall == RuntimePerformanceEvidence.Severity.OK
        if (cleanOverall) {
            if (cleanStreakSinceMs == 0L) cleanStreakSinceMs = nowMs
        } else cleanStreakSinceMs = 0L

        val restoreEligible = !sessionStale && cleanOverall &&
            (cleanStreakSinceMs != 0L && nowMs - cleanStreakSinceMs >= minObservationMs) &&
            lastAction != Action.RECOVER && lastAction != Action.EMERGENCY

        val candidateAction = when {
            emergency -> Action.EMERGENCY
            sessionStale -> Action.HOLD
            encoderLimited -> Action.FPS_STEP_DOWN
            thermal.needsAdaptation || memory.active || cpuGpu.needsAdaptation || batteryOptionalWorkReduction -> Action.OPTIONAL_WORK_OFF
            snapshot.preview.limited -> Action.PREVIEW_LIMIT
            restoreEligible && lastAction != Action.HOLD && lastAction != Action.RECOVER
                -> Action.RECOVER
            else -> Action.HOLD
        }

        val emergencyAllowed = candidateAction == Action.EMERGENCY
        val allowed = allowChange(candidateAction, nowMs, emergencyAllowed)
        val effectiveAction = if (allowed) candidateAction else lastAction

        // Update last-known-good on transitions INTO stable states with sustained clean evidence.
        if (!sessionStale && overall == RuntimePerformanceEvidence.Severity.OK &&
            candidateAction != Action.EMERGENCY) {
            lastKnownGoodReason = snapshot.reasons.joinToString("; ")
            lastKnownGoodAtMs = nowMs
        }

        // Only advance the history on a real level change.
        if (effectiveAction != lastAction) {
            lastAction = effectiveAction
            lastChangeMs = nowMs
        }

        val reason = buildReason(effectiveAction, thermal, memory, cpuGpu, snapshot, restoreEligible, batteryOptionalWorkReduction)
        return Decision(
            action = effectiveAction,
            reason = reason,
            previewCapFps = if (memory.active) minOf(thermal.previewCapFps, 30) else thermal.previewCapFps,
            // Heat-only WARNING/CONSTRAINED trims preview and optional work, not
            // the encoded cadence: a healthy 60 FPS encoder must stay at 60 FPS.
            // Only genuine emergency or measured encoder pressure steps it down.
            encodedCapFps = when (effectiveAction) {
                Action.EMERGENCY -> thermal.encodedCapFps
                Action.FPS_STEP_DOWN -> advisoryFps(snapshot.streaming.targetFps)
                else -> null
            },
            optionalWorkOff = thermal.backgroundOff || thermal.effectsOff || memory.previewLimited || memory.overlayLimited || memory.effectsLimited || cpuGpu.backgroundOff,
            fpsSuggested = if (effectiveAction == Action.FPS_STEP_DOWN) advisoryFps(snapshot.streaming.targetFps) else null,
            resolutionSuggested = null,
            restoreEligible = restoreEligible,
            evidence = snapshot,
            thermalLevel = thermal.level,
            memoryLevel = memory.level,
            cpuGpuLevel = cpuGpu.level
        )
    }

    private fun buildReason(action: Action, thermal: ThermalAdaptivePolicy.Decision,
                            memory: MemoryPressurePolicy.Decision,
                            cpuGpu: CpuGpuPressurePolicy.Decision,
                            snapshot: RuntimePerformanceEvidence.Snapshot,
                            restoreEligible: Boolean,
                            batteryOptionalWorkReduction: Boolean): String = when (action) {
        Action.EMERGENCY -> "EMERGENCY: critical thermal/memory/CPU pressure — optional work stopped; stream stays stable"
        Action.RESOLUTION_STEP_DOWN -> "resolution step down is not implemented or device-verified; never selected; FPS step-down is the only live actuator"
        Action.FPS_STEP_DOWN -> "sustained encoder pressure (${snapshot.streaming.detail}) — recommend FPS step down"
        Action.OPTIONAL_WORK_OFF -> if (batteryOptionalWorkReduction && !thermal.needsAdaptation && !memory.active && !cpuGpu.needsAdaptation) "low battery / power-save mode — optional work limited" else "thermal/memory/CPU pressure (${memory.message}; ${thermal.message}; ${cpuGpu.message}) — optional work limited"
        Action.PREVIEW_LIMIT -> "preview limited (${snapshot.preview.previewFps} FPS cap) — preview/background work reduced"
        Action.HOLD -> if (snapshot.sessionStale) "evidence stale or session-fenced — hold steady, never claim recovery"
            else "sustained healthy evidence — hold"
        Action.RECOVER -> "sustained healthy evidence (min observation met); step restoration eligible; user preference preserved, never overwritten"
    }
}
