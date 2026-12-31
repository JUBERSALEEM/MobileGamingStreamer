package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 07: bounded runtime encoder health and recovery.
 *
 * This is NOT a second Smart Auto or thermal controller. ASI owns
 * thermal/network/workload FPS+bitrate actuation; RuntimeWorkloadEvidence
 * owns sustained-progress observation. This monitor answers one narrow
 * question: "is THIS encoder producing, and if it is failing, may recovery
 * be attempted — and if so, to which known-safe alternative?"
 *
 * It is pure: it does not touch the codec, the renderer, the transport or
 * any callback. The engine consumes the returned plan through its normal
 * fail/reconnect paths and executes the swap; this file exists so the
 * failure → plan → commit → verify → rollback decision is testable and
 * shared instead of being duplicated per engine.
 *
 * Bounded and anti-loop: at most [maxAttempts] recoveries per session, a
 * minimum cooldown between attempts, hysteresis against isolated drops, and
 * the plan never raises the configuration above what the device advertised,
 * initialized or runtime-proved. Nothing here spins: a refusal is returned
 * with an explicit reason instead of looping.
 */
enum class HealthStatus { HEALTHY, DEGRADED, STALL, FATAL }

/** One local observation of an encoder's production for a single window. */
data class EncoderHealthSample(
    val nowMs: Long,
    val targetFps: Int,
    val windowMs: Long,
    val framesEncoded: Long = 0,
    val stalls: Int = 0,
    val drainErrors: Int = 0,
    val outputFormatChanges: Int = 0,
    val initFailures: Int = 0
) {
    fun expectedFrames(): Double =
        if (targetFps <= 0 || windowMs <= 0) 0.0 else targetFps.toDouble() * windowMs / 1000.0
}

data class HealthObservation(
    val status: HealthStatus,
    val reason: String,
    val consecutiveBadWindows: Int,
    val frameRatio: Double?
)

/** A bounded recovery plan the engine must execute transactionally. */
data class RecoveryPlan(
    val attempt: Int,
    val targetQuality: String,
    val targetFps: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val targetKey: String,
    val tier: QualificationTier,
    val reason: String,
    /** What the engine must verify before committing the replacement. */
    val verificationHint: String,
    /** What the engine must do if the replacement cannot be verified. */
    val rollbackHint: String,
    val attemptsRemaining: Int
)

/** The decision for one recovery attempt. Null plan means "not allowed". */
data class RecoveryDecision(
    val plan: RecoveryPlan?,
    val reason: String,
    val attemptsUsed: Int,
    val attemptsRemaining: Int
)

class EncoderHealthMonitor(
    private val maxAttempts: Int = 3,
    private val minCooldownMs: Long = 10_000L,
    private val minConsecutiveBadWindows: Int = 3,
    private val minHealthyWindowMs: Long = 1_000L
) {
    private var consecutiveBadWindows = 0
    private var lastObservationAtMs = -1L
    private var attemptsUsed = 0
    private var lastAttemptAtMs = -1L
    private var current = HealthObservation(
        HealthStatus.HEALTHY, "No samples yet; healthy by absence of failure.", 0, null
    )

    /** Record one local observation. Invalid/non-monotonic/degenerate samples are no-ops. */
    fun observe(sample: EncoderHealthSample): HealthObservation {
        if (sample.nowMs < 0 || sample.targetFps <= 0 || sample.windowMs < 0) {
            return HealthObservation(current.status, "Ignored invalid health sample.", consecutiveBadWindows, current.frameRatio)
        }
        if (lastObservationAtMs >= 0L && sample.nowMs <= lastObservationAtMs) {
            return HealthObservation(current.status, "Ignored non-monotonic health sample.", consecutiveBadWindows, current.frameRatio)
        }
        if (sample.windowMs < minHealthyWindowMs) {
            return HealthObservation(current.status, "Ignored degenerate window (<${minHealthyWindowMs}ms).", consecutiveBadWindows, current.frameRatio)
        }
        lastObservationAtMs = sample.nowMs

        val expected = sample.expectedFrames()
        val ratio: Double? = if (expected > 0.0) sample.framesEncoded / expected else null
        val healthy = ratio != null && ratio >= DeviceCapabilityQualification.RUNTIME_MIN_FRAME_RATIO &&
            sample.stalls == 0 && sample.drainErrors == 0 &&
            sample.outputFormatChanges == 0 && sample.initFailures == 0

        consecutiveBadWindows = if (healthy) 0 else consecutiveBadWindows + 1

        val fatal = sample.initFailures >= 2 || sample.drainErrors >= 2
        val status = when {
            fatal -> HealthStatus.FATAL
            consecutiveBadWindows >= minConsecutiveBadWindows -> HealthStatus.STALL
            consecutiveBadWindows == 1 -> HealthStatus.DEGRADED
            else -> HealthStatus.HEALTHY
        }
        val reason = when (status) {
            HealthStatus.FATAL ->
                if (sample.initFailures >= 2) "Repeated init failures (${sample.initFailures}) observed."
                else "Repeated drain errors (${sample.drainErrors}) observed."
            HealthStatus.STALL ->
                "Encoder output below 70% of target rate for $consecutiveBadWindows consecutive windows " +
                    "(${"%.2f".format(java.util.Locale.US, ratio ?: 0.0)} expected (${sample.framesEncoded} frames over ${sample.windowMs}ms))."
            HealthStatus.DEGRADED ->
                "One window below 70% of the target rate (${"%.2f".format(java.util.Locale.US, ratio ?: 0.0)}); not yet a sustained failure."
            HealthStatus.HEALTHY ->
                if (ratio != null) "Encoder producing ${"%.2f".format(java.util.Locale.US, ratio)} of target rate." else "Encoder healthy."
        }
        current = HealthObservation(status, reason, consecutiveBadWindows, ratio)
        return current
    }

    /** The current honest health verdict. */
    fun status(): HealthObservation = current

    /**
     * The bounded decision: may recovery be attempted, and if so, to which
     * known-safe alternative? The plan is execution-neutral: the engine
     * applies it through its existing transaction path and reports a
     * verification outcome — this monitor never swaps an encoder itself.
     */
    fun decideRecovery(
        failedQuality: String,
        failedFps: Int,
        portrait: Boolean,
        evidence: DeviceEncoderEvidence,
        runtime: Map<String, RuntimeFrameEvidence> = emptyMap(),
        sustainedWindows: Map<String, Long> = emptyMap(),
        excludedKeys: Set<String> = emptySet(),
        nowMs: Long,
        encoderName: String? = null,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): RecoveryDecision {
        if (current.status != HealthStatus.STALL && current.status != HealthStatus.FATAL) {
            return RecoveryDecision(null, "No recovery warranted: encoder is ${current.status}.", attemptsUsed, remaining())
        }
        if (lastAttemptAtMs >= 0L && nowMs - lastAttemptAtMs < minCooldownMs) {
            return RecoveryDecision(null, "Recovery cooldown not elapsed (${(minCooldownMs - (nowMs - lastAttemptAtMs))}ms remaining).", attemptsUsed, remaining())
        }
        if (attemptsUsed >= maxAttempts) {
            return RecoveryDecision(null, "Bounded recovery budget exhausted ($maxAttempts attempts). Fail explicitly; no further restarts.", attemptsUsed, 0)
        }
        val failedKey = DeviceCapabilityQualification.configKey(
            DestinationProfileRules.dimensionsOf(failedQuality, portrait).first,
            DestinationProfileRules.dimensionsOf(failedQuality, portrait).second,
            DestinationProfileRules.snapFps(failedFps)
        )
        val excluded = excludedKeys + failedKey + DeviceCapabilityQualification.failedConfigs(evidence)
        val alternative = DeviceCapabilityQualification.recoveryAlternative(
            failedQuality, failedFps, portrait, evidence, runtime, sustainedWindows, excluded,
            encoderName, iframeSeconds
        )
        if (alternative == null) {
            return RecoveryDecision(null, "No known-safe alternative exists at or below $failedKey; refusing rather than inventing a fit.", attemptsUsed, remaining())
        }
        val attempt = attemptsUsed + 1
        val plan = RecoveryPlan(
            attempt = attempt,
            targetQuality = alternative.quality,
            targetFps = alternative.fps,
            targetWidth = alternative.width,
            targetHeight = alternative.height,
            targetKey = alternative.configKey,
            tier = alternative.tier,
            reason = alternative.reason,
            verificationHint = "Commit only after the replacement produced >=70% of its target fps over >=1s of verified output; never destroy the old encoder first.",
            rollbackHint = "If the replacement cannot be verified, restore the last known-good configuration kept by the engine, report this reason, and do not publish from the unverified replacement.",
            attemptsRemaining = maxAttempts - attempt
        )
        return RecoveryDecision(plan, "Recovery plan ${attempt} to ${alternative.quality}${alternative.fps} (${alternative.configKey}).", attemptsUsed, maxAttempts - attempt)
    }

    /** Record that the engine committed a recovery attempt. Returns attempts remaining. */
    fun recordRecoveryAttempt(nowMs: Long): Int {
        attemptsUsed += 1
        lastAttemptAtMs = nowMs
        return remaining()
    }

    /** Per-session reset after a new session starts. Never survives a session boundary. */
    fun reset() {
        consecutiveBadWindows = 0
        lastObservationAtMs = -1L
        attemptsUsed = 0
        lastAttemptAtMs = -1L
        current = HealthObservation(HealthStatus.HEALTHY, "No samples yet; healthy by absence of failure.", 0, null)
    }

    fun attemptsUsed(): Int = attemptsUsed

    private fun remaining(): Int = (maxAttempts - attemptsUsed).coerceAtLeast(0)
}
