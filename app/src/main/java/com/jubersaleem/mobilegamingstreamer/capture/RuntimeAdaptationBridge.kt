package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Production-reachable integration point for the unified runtime adaptation stack.
 *
 * This bridge is deliberately NOT a second Smart Auto controller and not a replacement
 * for [AsiCoordinator]. It composes the unified runtime evidence ([RuntimePerformanceEvidence])
 * with the thermal / memory / CPU-GPU / arbitration policies into ONE bounded decision
 * that a Smart Auto tick site can consume alongside the existing [AsiCoordinator] plan.
 *
 * Contract:
 *  - advisory only: the bridge NEVER mutates live streaming config. It answers "what is
 *    the safe adaptation now?" with a structured reason; the existing actuation path
 *    (plan -> actuator) remains the only writer of live config, and never re-applies
 *    a decision that the coordinator did not produce.
 *  - session-scoped: the bridge is bound to a single [sessionId]; [reset] must be called
 *    on every [AsiCoordinator.nextSession]-style handover, exactly like the existing
 *    evidence machinery. Stale/fenced evidence demotes every decision to "hold safe".
 *  - bounded: one snapshot + one decision per evaluation; no allocations beyond the
 *    returned decision; no per-frame work.
 */
internal class RuntimeAdaptationBridge(
    private val sessionId: Long,
    private val freshnessMs: Long = 15_000L,
    private val coordinator: RuntimeAdaptationCoordinator = RuntimeAdaptationCoordinator()
) {
    class Inputs {
        var thermalStatus: Int? = null; @JvmField var thermalStatusAtMs: Long? = null
        var thermalHeadroom: Float? = null; @JvmField var thermalHeadroomAtMs: Long? = null
        var cpuPercent: Double? = null; @JvmField var cpuAtMs: Long? = null
        var memoryLow: Boolean? = null; @JvmField var memoryAtMs: Long? = null
        var availMemoryBytes: Long? = null
        var totalMemoryBytes: Long? = null
        var measuredFps: Int? = null; @JvmField var measuredAtMs: Long? = null
        var targetFps: Int = 0
        /** Window span the measured FPS was sampled over; honest window required. */
        var windowMs: Long = 2_000L
        var configKey: String? = null
        var encoderGeneration: Long = 0L
        var groupId: String? = null
        var backpressured: Boolean = false
        var networkKbps: Long? = null; @JvmField var networkAtMs: Long? = null
        var networkPressure: Boolean = false
        var audioState: AudioEncodedProgress.State? = null; @JvmField var audioAtMs: Long? = null
        var previewLimited: Boolean = false
        var previewFps: Int = 60; @JvmField var previewAtMs: Long? = null
        var groupCount: Int = 0
        var destinationCount: Int = 0
        var freshHealthyCount: Int = 0
        var unmeasuredCount: Int = 0
        var degradedCount: Int = 0
        var staleCount: Int = 0
        var failedCount: Int = 0
        var reservationHeld: Int = 0
        var retirementReservedSlots: Int = 0
        var configuredPixelsPerSecond: Long = 0
        var freshMeasuredPixelsPerSecond: Long? = null
        var multistreamHasEvidence: Boolean = false
        var multistreamMeasuredAtMs: Long? = null
        var transactionInFlight: Boolean = false
        var transactionGroupId: String? = null
        var transactionState: String? = null
        var transactionUpdatedAtMs: Long? = null
        var batteryPercent: Int? = null
        var batteryTempDeciC: Int? = null
        var batteryAtMs: Long? = null
        var powerSaveMode: Boolean? = null
        /** Sustained aggregate multi-stream heat from fresh device proxies; fenced in the snapshot. */
        var sustainedHeatPressure: Boolean = false
    }

    private val evidence = RuntimePerformanceEvidence(sessionId, freshnessMs)

    /** Reset the session-scoped policies between sessions. Call on session handover. */
    fun reset() {
        coordinator.reset()
        // Evidence instance is stateless; only policies carry history.
    }

    fun evaluate(nowMs: Long, inputs: Inputs): RuntimeAdaptationCoordinator.Decision {
        val input = RuntimePerformanceEvidence.EvidenceInput(
            sessionId = sessionId,
            atMs = nowMs,
            device = RuntimePerformanceEvidence.Device(
                thermalStatus = inputs.thermalStatus,
                thermalStatusAtMs = inputs.thermalStatusAtMs,
                thermalHeadroom = inputs.thermalHeadroom,
                thermalHeadroomAtMs = inputs.thermalHeadroomAtMs,
                cpuPercent = inputs.cpuPercent,
                cpuAtMs = inputs.cpuAtMs,
                memoryLow = inputs.memoryLow,
                memoryAtMs = inputs.memoryAtMs,
                availMemoryBytes = inputs.availMemoryBytes,
                totalMemoryBytes = inputs.totalMemoryBytes,
                batteryPercent = inputs.batteryPercent,
                batteryTempDeciC = inputs.batteryTempDeciC,
                powerSaveMode = inputs.powerSaveMode,
                batteryAtMs = inputs.batteryAtMs,
                sustainedHeatPressure = inputs.sustainedHeatPressure
            ),
            streaming = if (inputs.targetFps > 0 || inputs.measuredFps != null || inputs.backpressured)
                RuntimePerformanceEvidence.Streaming(
                    targetFps = inputs.targetFps,
                    measuredFps = inputs.measuredFps,
                    measuredAtMs = inputs.measuredAtMs,
                    windowMs = inputs.windowMs,
                    configKey = inputs.configKey,
                    encoderGeneration = inputs.encoderGeneration,
                    backpressured = inputs.backpressured,
                    groupId = inputs.groupId
                )
            else null,
            network = RuntimePerformanceEvidence.Network(
                throughputKbps = inputs.networkKbps,
                atMs = inputs.networkAtMs,
                pressure = inputs.networkPressure
            ),
            audio = RuntimePerformanceEvidence.Audio(inputs.audioState, inputs.audioAtMs),
            preview = RuntimePerformanceEvidence.Preview(inputs.previewLimited, inputs.previewFps, null, inputs.previewAtMs),
            multistream = RuntimePerformanceEvidence.Multistream(
                groupCount = inputs.groupCount,
                destinationCount = inputs.destinationCount,
                freshHealthyCount = inputs.freshHealthyCount,
                unmeasuredCount = inputs.unmeasuredCount,
                degradedCount = inputs.degradedCount,
                staleCount = inputs.staleCount,
                failedCount = inputs.failedCount,
                reservationHeld = inputs.reservationHeld,
                retirementReservedSlots = inputs.retirementReservedSlots,
                configuredPixelsPerSecond = inputs.configuredPixelsPerSecond,
                freshMeasuredPixelsPerSecond = inputs.freshMeasuredPixelsPerSecond,
                hasEvidence = inputs.multistreamHasEvidence,
                measuredAtMs = inputs.multistreamMeasuredAtMs
            ),
            transaction = RuntimePerformanceEvidence.Transaction(
                inFlight = inputs.transactionInFlight,
                groupId = inputs.transactionGroupId,
                state = inputs.transactionState,
                updatedAtMs = inputs.transactionUpdatedAtMs
            )
        )
        return coordinator.evaluate(nowMs, evidence.snapshot(nowMs, input))
    }
}
