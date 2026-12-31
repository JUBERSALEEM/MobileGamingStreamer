package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session-scoped owner of preview and encoded workload policy history and arbitration.
 * It owns no codecs, threads, endpoints or Android resources. Callers collect
 * observations, submit them under the monitor, then apply the returned
 * immutable plan on the resource's owner thread. Values are commands, NOT proof of
 * encoded or receiver output. A separate session gets a separate instance.
 */
internal class AsiCoordinator(
    private val onDecision: (Plan) -> Unit = {},
    /** Display-refresh ceiling for the local monitor; encoded groups keep their qualified rungs. */
    private val maxPreviewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS
) {
    private var onWorkload: (AdaptiveWorkloadLearning.Sample) -> Unit = {}
    enum class Risk { UNKNOWN, CLEAR, CAUTION, CRITICAL }
    enum class State { INITIALIZING, STABLE, CAUTION, ADAPTING, RECOVERING, CRITICAL }
    enum class BitrateAction { HOLD, DOWN, UP }
    enum class Freshness { FRESH, STALE, MISSING, INVALID }
    /** Direction of recent headroom samples, not temperature or a throttle forecast. */
    enum class HeadroomTrend { UNKNOWN, RISING, FALLING, STABLE }
    /** Availability of these inputs only; never a performance or delivery guarantee. */
    enum class Confidence { UNKNOWN, LIMITED, OBSERVED_INPUTS }
    data class Measurement<T>(val value: T?, val sampledAtMs: Long?, val ageMs: Long?, val freshness: Freshness)
    /** An as-of view, not a claim that differently sampled sources were simultaneous. */
    data class Measurements(
        val capturedAtMs: Long,
        val thermalStatus: Measurement<Int>,
        val thermalHeadroom: Measurement<Float>,
        val memoryLow: Measurement<Boolean>,
        val network: Measurement<NetworkInput>,
        val captureHealthy: Measurement<Boolean>,
        val groups: Measurement<List<GroupInput>>,
        val confidence: Confidence
    )
    /** Local input and AAC observations at a single sampling tick; not A/V synchronization. */
    data class AudioLegs(val atMs: Long, val capture: AudioCaptureProgress.State?,
        val encoded: AudioEncodedProgress.State)
    data class ThermalInput(val status: Int?, val statusAtMs: Long?, val headroom: Float?,
        val headroomAtMs: Long?, val previewFps: Int)
    data class GroupInput(val id: String, val requestedFps: Int, val proposedFps: Int,
        val proposedSlots: Int, val backpressured: Boolean, val sharesNetworkEncoder: Boolean = false,
        /** Codec output events in a bounded recent window, not receiver playback or proof of pacing. */
        val encodedCadence: EncoderCadenceTracker.Observation? = null,
        val recoveryEvidenceClear: Boolean = true,
        val videoTimestamp: VideoTimestampEvidence.Result? = null,
        val captureCadence: CaptureCadenceTracker.Observation? = null)
    /** One raw encoder/render sample. The shared route does not own a mailbox. */
    data class WorkloadSample(val id: String, val requestedFps: Int, val pixelsPerSecond: Long,
        val backpressured: Boolean, val sharesNetworkEncoder: Boolean = false,
        val hasMailbox: Boolean = true, val encodedCadence: EncoderCadenceTracker.Observation? = null,
        val recoveryEvidenceClear: Boolean = true,
        val localEvidence: RuntimeWorkloadEvidence.State? = null,
        val appliedFps: Int = requestedFps, val sceneRevision: Long = 0,
        val captureWidth: Int = 0, val captureHeight: Int = 0, val previewAttached: Boolean? = null,
        val indications: Set<RuntimeWorkloadEvidence.Indication> = emptySet(),
        val videoTimestamp: VideoTimestampEvidence.Result? = null,
        val captureCadence: CaptureCadenceTracker.Observation? = null,
        val requestedPixelsPerSecond: Long = 0L)
    data class WorkloadEvaluation(val plan: Plan, val explanations: Map<String, String>, val accepted: Boolean = true)
    data class ThermalEvaluation(val plan: Plan, val preview: ThermalWorkloadPolicy.Budget)
    data class NetworkEvaluation(val plan: Plan, val proposalReason: String)
    data class GroupPlan(val requestedFps: Int, val recommendedFps: Int, val commandedFps: Int,
        val recommendedSlots: Int, val commandedSlots: Int, val reason: String)
    data class NetworkInput(val valid: Boolean, val action: BitrateAction,
        val requestedBps: Int, val appliedBps: Int, val proposedBps: Int?, val reason: String,
        val pressure: Boolean = false, val healthy: Boolean = false,
        val limitingSlots: List<Int> = emptyList(), val unknownSlots: List<Int> = emptyList())
    data class BitratePlan(val requestedBps: Int, val recommendedBps: Int?, val commandedBps: Int?,
        val appliedBps: Int, val result: String, val reason: String, val commandId: Long? = null)
    data class ManualBitrateRequest(val groupId: String, val requestedBps: Int,
        val lastTargetBps: Int?, val sharesNetworkEncoder: Boolean)
    data class ManualBitratePlan(val requestedBps: Int, val lastTargetBps: Int?,
        val commandedBps: Int?, val result: String, val reason: String, val commandId: Long? = null)
    data class BitrateEvidence(val commandId: Long, val targetBps: Int, val source: String,
        val submittedAtMs: Long, val output: EncoderOutputEvidence.Window? = null)
    /** Best-effort restore after a failed automatic increase; neither return value is codec readback. */
    data class BitrateRestore(val commandId: Long, val previousBps: Int, val setterReturned: Boolean)
    /** Bounded trial for an automatic bitrate increase until post-setter codec output is consistent. */
    data class BitrateRecoveryTrial(val commandId: Long, val previousBps: Int, val targetBps: Int, val submittedAtMs: Long)
    /** In-memory pacing/mailbox restore result after a failed, stale or superseded workload callback. */
    data class WorkloadRestore(val sequence: Long, val restored: Boolean)
    /** Per-codec local transport pressure, not receiver health or spare capacity. */
    data class IndependentNetworkObservation(val sampledAtMs: Long, val valid: Boolean,
        val queuePressure: Boolean, val transportProgress: Boolean?)
    enum class InterventionKind {
        FPS_STEP_DOWN,
        MAILBOX_SLOT_REDUCTION,
        BITRATE_STEP_DOWN,
        PROFILE_STEP_DOWN
    }
    enum class InterventionState {
        OBSERVING_EFFECT,
        VERIFIED_IMPROVEMENT,
        NO_IMPROVEMENT,
        HARM_OR_CONTRADICTION
    }
    data class InterventionOutcome(
        val groupId: String,
        val kind: InterventionKind,
        val state: InterventionState,
        val appliedAtMs: Long,
        val evaluatedAtMs: Long,
        val clearDurationMs: Long = 0L,
        val detail: String = ""
    )
    /** Honest shared-transport network evidence, read-only; never fabricated. */
    data class NetworkEvidence(
        val valid: Boolean,
        val healthy: Boolean,
        val pressure: Boolean,
        val atMs: Long
    )
    data class VitalsObservation(
        val atMs: Long,
        val availMemoryBytes: Long? = null,
        val totalMemoryBytes: Long? = null,
        val batteryPercent: Int? = null,
        val batteryTempDeciC: Int? = null,
        val powerSaveMode: Boolean? = null,
        val processCpuPercent: Float? = null
    )
    data class MediaTransactionEvidence(
        val id: Long,
        val groupId: String,
        val state: String,
        val updatedAtMs: Long,
        val detail: String = ""
    )
    data class Plan(val sequence: Long = 0, val atMs: Long = 0, val state: State = State.INITIALIZING,
        val thermalRisk: Risk = Risk.UNKNOWN, val networkRisk: Risk = Risk.UNKNOWN,
        val thermalStatusAgeMs: Long? = null, val headroomAgeMs: Long? = null,
        val previewFps: Int = RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS,
        val groups: Map<String, GroupPlan> = emptyMap(),
        val bitrate: BitratePlan? = null, val recoveryEligible: Boolean = false,
        val reason: String = "Waiting for observations", val rejected: List<String> = emptyList(),
        val measurements: Measurements? = null,
        val manualBitrates: Map<String, ManualBitratePlan> = emptyMap(),
        val headroomTrend: HeadroomTrend = HeadroomTrend.UNKNOWN, val sessionId: Long = 0,
        val memoryLow: Boolean? = null, val memoryAtMs: Long? = null, val memoryPreviewLimited: Boolean = false,
        val executedBitrates: Map<String, BitrateEvidence> = emptyMap(),
        val independentBitrates: Map<String, ManualBitratePlan> = emptyMap(),
        val independentNetworks: Map<String, IndependentNetworkObservation> = emptyMap(),
        val localWorkload: LocalWorkloadQualification.Result = LocalWorkloadQualification.Result(),
        val fpsOutputEffects: Map<String, FpsOutputEffect.Evidence> = emptyMap(),
        val uncertainBitrateGroups: Set<String> = emptySet(),
        val audioState: AudioEncodedProgress.State = AudioEncodedProgress.State.UNKNOWN,
        val audioAtMs: Long? = null, val audioProtectionLimited: Boolean = false,
        val automaticWorkload: Boolean = true,
        val workloadAssessment: WorkloadAssessment.Result = WorkloadAssessment.Result(),
        val bitrateOutputEffects: Map<String, BitrateOutputEffect.Evidence> = emptyMap(),
        /** Latest per-group local codec windows; observational, not actuator proof. */
        val observedCodecOutput: Map<String, EncoderOutputEvidence.Window> = emptyMap(),
        val audioLegs: AudioLegs? = null,
        val bitrateRestores: Map<String, BitrateRestore> = emptyMap(),
        val workloadRestores: Map<String, WorkloadRestore> = emptyMap(),
        val interventionOutcomes: Map<String, InterventionOutcome> = emptyMap(),
        val vitals: VitalsObservation? = null,
        val mediaTransactions: Map<String, MediaTransactionEvidence> = emptyMap())

    companion object { private val identities = java.util.concurrent.atomic.AtomicLong() }
    val sessionId: Long = identities.incrementAndGet()
    /** Advisory unified-runtime-adaptation surface. Session-scoped: never shared across nextSession(). */
    private val runtimeBridge = RuntimeAdaptationBridge(
        sessionId,
        coordinator = RuntimeAdaptationCoordinator(
            thermalPolicy = ThermalAdaptivePolicy(defaultPreviewCap = maxPreviewFps)
        )
    )

    /**
     * The ONE owned Smart Auto evaluation loop for this session. Bounded cadence,
     * depth-aware, session-fenced. Never shared across nextSession(); retired on teardown.
     */
    private val smartAutoLoop = SmartAutoLoop(3_000L) { nowMs, inputs -> runtimeBridge.evaluate(nowMs, inputs) }
    private data class Pending(val id: Long, val issuedMs: Long, val target: Int,
        val previous: Int, val shared: Boolean, val manual: Boolean, val independentAuto: Boolean,
        val trialRollback: Boolean = false)
    private val pending = mutableMapOf<String, Pending>()
    private val activeTrialRollbackGroups = mutableSetOf<String>()
    // A failed callback can have changed codec state before throwing or returning
    // false. Never drive automatic decisions from the previous target afterwards.
    private val uncertainBitrateGroups = mutableSetOf<String>()
    private val rollbackAddedBitrateUncertainty = mutableSetOf<String>()
    private var retired = false
    private var appliedWorkloadSequence = -1L
    private var appliedWorkloadGroups: Map<String, GroupPlan> = emptyMap()
    // An owner callback can change some clocks/mailboxes before throwing. The
    // last fully returned batch is then NOT a safe upper bound for restoration.
    // Retain the conservative intersection of prior and attempted values until
    // a complete owner batch reapplies at or below it. Codec output remains a
    // separate, necessary recovery observation after that batch returns.
    private data class WorkloadCeiling(val fps: Int, val slots: Int)
    private val uncertainWorkload = mutableMapOf<String, WorkloadCeiling>()
    // A higher pacing ceiling is a bounded trial, not a committed configuration.
    // Only post-command codec cadence consistent with the target clears it.
    // On timeout restore the previous lower render ceiling, not an inferred
    // codec setting. Low-demand content can make a trial inconclusive.
    private data class FpsRecoveryTrial(val previousFps: Int, val targetFps: Int, val appliedAtMs: Long)
    private val fpsRecoveryTrials = mutableMapOf<String, FpsRecoveryTrial>()
    private val fpsRollbackStreaks = mutableMapOf<String, Int>()
    private val fpsRecoveryTimeoutMs = 20_000L
    private val bitrateRecoveryTrials = mutableMapOf<String, BitrateRecoveryTrial>()
    private val bitrateRecoveryTimeoutMs = 20_000L
    private val observedEncodedGroups = mutableSetOf<String>()
    private data class InterventionTracker(
        val groupId: String,
        val kind: InterventionKind,
        val appliedAtMs: Long,
        var clearSinceMs: Long? = null,
        var pressuredSinceMs: Long? = null
    )
    private val interventionTrackers = mutableMapOf<String, InterventionTracker>()
    private val interventionOutcomes = mutableMapOf<String, InterventionOutcome>()
    private var vitalsObservation: VitalsObservation? = null
    private val mediaTransactions = mutableMapOf<String, MediaTransactionEvidence>()

    private fun recordIntervention(groupId: String, kind: InterventionKind, now: Long) {
        interventionTrackers[groupId] = InterventionTracker(groupId, kind, now)
        interventionOutcomes[groupId] = InterventionOutcome(
            groupId = groupId,
            kind = kind,
            state = InterventionState.OBSERVING_EFFECT,
            appliedAtMs = now,
            evaluatedAtMs = now,
            clearDurationMs = 0L,
            detail = "Observing post-intervention local effect after ${kind.name.lowercase()}"
        )
    }

    private fun evaluateInterventions(now: Long) {
        val fpsEffects = fpsOutputEffect.snapshot()
        val bitrateEffects = bitrateOutputEffect.snapshot()
        interventionTrackers.forEach { (groupId, tracker) ->
            val groupState = workloadAssessment.groups[groupId]
            val fpsEffect = fpsEffects[groupId]
            val bitrateEffect = bitrateEffects[groupId]
            val contradicted = fpsEffect?.state == FpsOutputEffect.State.OUTPUT_ABOVE_BAND ||
                fpsEffect?.state == FpsOutputEffect.State.APPLICATION_FAILED ||
                bitrateEffect?.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET ||
                groupId in uncertainBitrateGroups ||
                mediaTransactions[groupId]?.state == "ROLLBACK_UNVERIFIED"
            val outcome = when {
                contradicted -> {
                    tracker.clearSinceMs = null
                    InterventionOutcome(
                        groupId = groupId,
                        kind = tracker.kind,
                        state = InterventionState.HARM_OR_CONTRADICTION,
                        appliedAtMs = tracker.appliedAtMs,
                        evaluatedAtMs = now,
                        clearDurationMs = 0L,
                        detail = "Actuator output contradicted target or failed after ${tracker.kind.name.lowercase()}"
                    )
                }
                groupState == WorkloadAssessment.State.LOCAL_PROGRESS -> {
                    val clearSince = tracker.clearSinceMs ?: now.also { tracker.clearSinceMs = it }
                    tracker.pressuredSinceMs = null
                    val clearDur = (now - clearSince).coerceAtLeast(0L)
                    val fpsVerified = tracker.kind != InterventionKind.FPS_STEP_DOWN ||
                        fpsEffect?.state == FpsOutputEffect.State.OUTPUT_WITHIN_BAND
                    val bitrateVerified = tracker.kind != InterventionKind.BITRATE_STEP_DOWN ||
                        bitrateEffect?.state == BitrateOutputEffect.State.OUTPUT_CONSISTENT
                    if (clearDur >= 10_000L && fpsVerified && bitrateVerified) {
                        InterventionOutcome(
                            groupId = groupId,
                            kind = tracker.kind,
                            state = InterventionState.VERIFIED_IMPROVEMENT,
                            appliedAtMs = tracker.appliedAtMs,
                            evaluatedAtMs = now,
                            clearDurationMs = clearDur,
                            detail = "Verified post-intervention local progress for ${clearDur / 1000}s after ${tracker.kind.name.lowercase()}"
                        )
                    } else {
                        InterventionOutcome(
                            groupId = groupId,
                            kind = tracker.kind,
                            state = InterventionState.OBSERVING_EFFECT,
                            appliedAtMs = tracker.appliedAtMs,
                            evaluatedAtMs = now,
                            clearDurationMs = clearDur,
                            detail = "Observing post-intervention local progress (${clearDur / 1000}s/10s)"
                        )
                    }
                }
                groupState == WorkloadAssessment.State.PRESSURED -> {
                    tracker.clearSinceMs = null
                    val pressuredSince = tracker.pressuredSinceMs ?: now.also { tracker.pressuredSinceMs = it }
                    val pressuredDur = (now - pressuredSince).coerceAtLeast(0L)
                    if (pressuredDur >= 15_000L && now - tracker.appliedAtMs >= 15_000L) {
                        InterventionOutcome(
                            groupId = groupId,
                            kind = tracker.kind,
                            state = InterventionState.NO_IMPROVEMENT,
                            appliedAtMs = tracker.appliedAtMs,
                            evaluatedAtMs = now,
                            clearDurationMs = 0L,
                            detail = "Sustained pressure persisted for ${pressuredDur / 1000}s after ${tracker.kind.name.lowercase()}"
                        )
                    } else {
                        InterventionOutcome(
                            groupId = groupId,
                            kind = tracker.kind,
                            state = InterventionState.OBSERVING_EFFECT,
                            appliedAtMs = tracker.appliedAtMs,
                            evaluatedAtMs = now,
                            clearDurationMs = 0L,
                            detail = "Observing post-intervention pressure (${pressuredDur / 1000}s)"
                        )
                    }
                }
                else -> {
                    tracker.clearSinceMs = null
                    InterventionOutcome(
                        groupId = groupId,
                        kind = tracker.kind,
                        state = InterventionState.OBSERVING_EFFECT,
                        appliedAtMs = tracker.appliedAtMs,
                        evaluatedAtMs = now,
                        clearDurationMs = 0L,
                        detail = "Waiting for fresh post-intervention evidence after ${tracker.kind.name.lowercase()}"
                    )
                }
            }
            interventionOutcomes[groupId] = outcome
        }
    }

    private fun issue(group: String, now: Long, target: Int?, previous: Int, shared: Boolean, manual: Boolean,
        independentAuto: Boolean = false, trialRollback: Boolean = false): Long? {
        // A new decision, including a hold/refusal, supersedes an older request for this encoder.
        val superseded = pending.remove(group)
        if (superseded != null) {
            if (superseded.independentAuto) {
                val old = prior.independentBitrates[group]
                if (old?.commandId == superseded.id) prior = prior.copy(independentBitrates = prior.independentBitrates +
                    (group to old.copy(result = "SUPERSEDED", reason = "A newer encoder decision replaced this command")))
            } else if (superseded.manual) {
                val old = prior.manualBitrates[group]
                if (old?.commandId == superseded.id) prior = prior.copy(manualBitrates = prior.manualBitrates +
                    (group to old.copy(result = "SUPERSEDED", reason = "A newer encoder decision replaced this command")))
            } else {
                val old = prior.bitrate
                if (old?.commandId == superseded.id) prior = prior.copy(bitrate =
                    old.copy(result = "SUPERSEDED", reason = "A newer encoder decision replaced this command"))
            }
        }
        if (retired || target == null) return null
        val id = identities.incrementAndGet()
        pending[group] = Pending(id, now, target, previous, shared, manual, independentAuto, trialRollback)
        return id
    }

    /** Invalidate pending commands before resource teardown or replacement. */
    @Synchronized fun retire() {
        retired = true
        smartAutoLoop.retire()
        multiStreamThermalPressure.reset()
        sustainedMultiStreamHeatAtMs = null
        pending.clear()
        activeTrialRollbackGroups.clear()
        bitrateRecoveryTrials.clear()
    }
    @Synchronized fun isBitrateTargetUncertain(group: String): Boolean = group in uncertainBitrateGroups
    @Synchronized fun isBitrateTrialRollbackPending(group: String): Boolean =
        pending[group]?.trialRollback == true || group in activeTrialRollbackGroups
    @Synchronized fun bitrateRecoveryTrialsSnapshot(): Map<String, BitrateRecoveryTrial> =
        bitrateRecoveryTrials.toMap()
    @Synchronized fun failedBitrateMessage(group: String, commandId: Long): String {
        val restore = prior.bitrateRestores[group]?.takeIf { it.commandId == commandId }
        return when {
            restore == null -> "Adjustment rejected, expired or failed; actual codec target may be unknown"
            restore.setterReturned -> "Automatic increase failed; previous target resubmitted, but codec target remains unknown"
            else -> "Automatic increase and previous-target restoration failed; codec target remains unknown"
        }
    }

    /** Execute on the codec owner's control thread. Check identity, freshness and
     * current safety state immediately before the setter, under the arbitration
     * lock. Returned success means setter returned, never output verification. */
    @Synchronized fun executeBitrate(now: Long, group: String, id: Long,
        clock: () -> Long = { now }, validate: () -> Boolean = { true }, setter: (Int) -> Boolean): Boolean {
        val command = pending[group] ?: return false
        if (retired || command.id != id) return false
        // `now` is captured by callers before entering this synchronized method.
        // Lock contention must not allow an expired command or stale safety input.
        val checkedAt = clock()
        val uncertain = group in uncertainBitrateGroups
        val increasing = command.target > command.previous || uncertain
        // Automatic downshifts require fresh capture, but manual decreases
        // remain available during interruptions. Evaluate both before and
        // after owner validation: it may be delayed or call back reentrantly.
        fun safeAt(at: Long): Boolean {
            val groupPlan = prior.groups[group]
            val groupClear = age(at, groupsAtMs)?.let { it <= 15_000 } == true &&
                captureHealthy == true && groupPlan != null && groupPlan.commandedFps >= groupPlan.requestedFps &&
                groupPlan.commandedSlots >= 2 && forceRenderClear(group) && fpsOutputEffect.clearForRecovery(group, at) &&
                bitrateOutputEffect.clearForRecovery(group, at) &&
                latestGroups?.firstOrNull { it.id == group }?.let { !it.backpressured && groupEvidenceClear(it, at) } == true
            val automaticCaptureClear = command.manual || captureHealthy == true &&
                age(at, groupsAtMs)?.let { it <= 15_000 } == true && groupPlan != null
            return automaticCaptureClear && (!uncertain || command.manual) && at >= now &&
                age(at, command.issuedMs)?.let { it <= 15_000 } == true &&
                (!increasing || audioClear(at) && memoryClear(at) && thermalRisk(at) == Risk.CLEAR && groupClear &&
                    (if (command.shared) effectiveNetwork(at) == Risk.CLEAR else independentNetworkRisk(at, group) == Risk.CLEAR))
        }
        pending.remove(group)
        // Owner validation reads bounded observations, not codec/network I/O.
        // Do not apply an old command if it retires/replaces the owner or
        // re-enters the coordinator and supersedes this decision.
        val sequenceBeforeValidation = prior.sequence
        if (command.trialRollback) activeTrialRollbackGroups.add(group)
        val ownerValidated = try {
            safeAt(checkedAt) && try { validate() } catch (_: Exception) { false }
        } finally {
            activeTrialRollbackGroups.remove(group)
        }
        val validationAt = clock()
        val ownerStillSafe = ownerValidated && !retired && pending[group] == null &&
            prior.sequence == sequenceBeforeValidation && validationAt >= checkedAt && safeAt(validationAt)
        if (!ownerStillSafe) {
            if (command.independentAuto) {
                val old = prior.independentBitrates[group]
                if (old?.commandId == id) build(maxOf(now, checkedAt, prior.atMs), reason = "Command expired or safety evidence changed",
                    independentBitrates = prior.independentBitrates + (group to old.copy(commandedBps = null, commandId = null, result = "REJECTED", reason = "Command expired or safety evidence changed")))
            } else if (command.manual) {
                val old = prior.manualBitrates[group]
                if (old?.commandId == id) build(maxOf(now, checkedAt, prior.atMs), reason = "Command expired or safety evidence changed",
                    manualBitrates = prior.manualBitrates + (group to old.copy(commandedBps = null, commandId = null, result = "REJECTED", reason = "Command expired or safety evidence changed")))
            } else {
                val old = prior.bitrate
                if (old?.commandId == id) build(maxOf(now, checkedAt, prior.atMs), bitrate = old.copy(commandedBps = null, commandId = null, result = "REJECTED", reason = "Command expired or safety evidence changed"),
                    reason = "Command expired or safety evidence changed")
            }
            return false
        }
        prior = prior.copy(bitrateRestores = prior.bitrateRestores - group)
        val rawSucceeded = try { setter(command.target) } catch (_: Exception) { false }
        val completedRawAt = clock()
        val setterCompletionStale = retired || pending[group] != null ||
            prior.sequence != sequenceBeforeValidation || completedRawAt < validationAt ||
            age(completedRawAt, command.issuedMs)?.let { it <= 15_000 } != true
        val succeeded = rawSucceeded && !setterCompletionStale
        // A failed increase can have taken effect before throwing. Restoring the
        // lower prior submission is conservative, but only while the original
        // owner and destination validation still holds. Never raise the target
        // after a failed decrease, or restore from an already-unknown baseline.
        // Setter return is not readback: failure still leaves the group uncertain.
        if (!succeeded && !command.manual && !uncertain && command.previous > 0 &&
            command.target > command.previous && !retired) {
            val ownerValid = try { validate() } catch (_: Exception) { false }
            val restoreAt = clock()
            if (ownerValid && !retired && pending[group] == null && restoreAt >= validationAt &&
                age(restoreAt, command.issuedMs)?.let { it <= 15_000 } == true) {
                val restored = try { setter(command.previous) } catch (_: Exception) { false }
                prior = prior.copy(bitrateRestores = prior.bitrateRestores +
                    (group to BitrateRestore(command.id, command.previous, restored)))
            }
        }
        if (command.trialRollback) {
            bitrateRecoveryTrials.remove(group)
            prior = prior.copy(bitrateRestores = prior.bitrateRestores +
                (group to BitrateRestore(command.id, command.target, succeeded)))
        } else if (succeeded && !command.manual && !uncertain && command.previous > 0 && command.target > command.previous) {
            bitrateRecoveryTrials[group] = BitrateRecoveryTrial(command.id, command.previous, command.target, completedRawAt.coerceAtLeast(validationAt))
        } else {
            bitrateRecoveryTrials.remove(group)
        }
        // Even a failed setter or a returned restore may have left vendor state unknown.
        localQualification.reset()
        val completedAt = completedRawAt.coerceAtLeast(validationAt)
        if (succeeded) {
            uncertainBitrateGroups.remove(group)
            rollbackAddedBitrateUncertainty.remove(group)
            bitrateOutputEffect.applied(group, command.id, command.target, completedAt)
            if (!command.manual && command.previous > 0 && command.target < command.previous) {
                recordIntervention(group, InterventionKind.BITRATE_STEP_DOWN, completedAt)
            }
            prior = prior.copy(executedBitrates = prior.executedBitrates +
                (group to BitrateEvidence(command.id, command.target, if (command.manual) "MANUAL" else "AUTO", completedAt)))
        } else {
            rollbackAddedBitrateUncertainty.remove(group)
            uncertainBitrateGroups.add(group)
            bitrateOutputEffect.failed(group)
            prior = prior.copy(executedBitrates = prior.executedBitrates - group)
            if (group == "shared") bitratePolicy.resetEvidence() else independentPolicies[group]?.resetEvidence()
        }
        if (command.independentAuto) {
            if (succeeded) independentPolicies[group]?.onCommandSubmitted(completedAt, command.target)
            val old = prior.independentBitrates[group]
            if (old?.commandId == id) build(completedAt,
                reason = if (succeeded) "Independent setter returned; output unverified" else "Independent setter failed",
                independentBitrates = prior.independentBitrates + (group to old.copy(
                    lastTargetBps = if (succeeded) command.target else command.previous,
                    result = if (succeeded) "SETTER_RETURNED_UNVERIFIED" else "FAILED")))
        } else if (command.manual) recordManualBitrateResult(completedAt, group, command.target, succeeded)
        else recordBitrateResult(completedAt, command.target, succeeded, if (succeeded) command.target else command.previous)
        return succeeded
    }

    private var previewPolicy = ThermalWorkloadPolicy(maxPreviewFps)
    private val encodedPolicy = EncodedWorkloadGovernor()
    private val mailboxPolicy = PerOutputThermalPolicy()
    private val multiStreamThermalPressure = MultiStreamThermalPressure()
    /** Last time fresh device heat + aggregate multi-stream excess coincided (15 s fence). */
    @Volatile private var sustainedMultiStreamHeatAtMs: Long? = null

    /** True only when sustained aggregate heat was observed within the freshness fence. */
    @Synchronized fun sustainedMultiStreamHeat(now: Long): Boolean =
        sustainedMultiStreamHeatAtMs?.let { now - it in 0..15_000L } == true
    private val bitratePolicy = SustainableAbrPolicy()
    private var sharedNetworkMembers: Set<Int>? = null
    private var sharedNetworkGenerations: Map<Int, Long?>? = null
    private val localQualification = LocalWorkloadQualification()
    private val audioProtection = AudioProtectionPolicy()
    private var automaticWorkload = true
    private var audioState = AudioEncodedProgress.State.UNKNOWN
    private var audioAtMs: Long? = null
    private var audioLegsAtMs: Long? = null
    private var audioLegsConflicted = false
    private val fpsOutputEffect = FpsOutputEffect()
    private val bitrateOutputEffect = BitrateOutputEffect()
    // Setter exceptions may leave shared GL cadence partially changed. A
    // later returned setter clears this failure, not the independent FPS proof.
    private var sharedForceRenderFailed = false
    private fun forceRenderClear(group: String) = group != "shared" || !sharedForceRenderFailed
    private var workloadAssessment = WorkloadAssessment.Result()
    private val independentPolicies = mutableMapOf<String, SustainableAbrPolicy>()
    private val independentNetworkAtMs = mutableMapOf<String, Long>()
    private val independentNetworkObservations = mutableMapOf<String, IndependentNetworkObservation>()
    private val independentNetworkConflicts = mutableSetOf<String>()
    private data class IndependentRawObservation(val sample: SustainableAbrPolicy.Sample, val quality: String,
        val fps: Int, val automatic: Boolean, val transportProgress: Boolean?)
    private val independentRawObservations = mutableMapOf<String, IndependentRawObservation>()

    /** A timestamp cannot order mutually incompatible observations. Keep it
     * unknown until a strictly newer sample; neither duplicate restores it. */
    private fun conflictIndependentNetwork(group: String, candidate: IndependentNetworkObservation, rawConflict: Boolean = false) {
        val old = independentNetworkObservations[group] ?: return
        if (group in independentNetworkConflicts || old == candidate && !rawConflict) return
        independentNetworkConflicts.add(group)
        independentNetworkObservations[group] = IndependentNetworkObservation(candidate.sampledAtMs,
            valid = false, queuePressure = old.queuePressure || candidate.queuePressure, transportProgress = null)
        independentPolicies[group]?.resetEvidence()
        if (pending[group]?.independentAuto == true) issue(group, candidate.sampledAtMs, null, 0, shared = false, manual = false)
        localQualification.reset()
        // Reject the in-progress learning window too; a record already written
        // before this contradiction cannot be retracted here.
        try { onWorkload(AdaptiveWorkloadLearning.Sample(candidate.sampledAtMs, emptyList(), null, false,
            Risk.UNKNOWN, Risk.UNKNOWN, unchangedBitrates = false)) } catch (_: Exception) { }
        build(maxOf(candidate.sampledAtMs, prior.atMs), reason = "Conflicting independent transport observations; recovery held")
    }
    @Synchronized fun measuredSocketBitrateBps(): Long = bitratePolicy.measuredBps.toLong().coerceAtLeast(0L)
    private var memoryLow: Boolean? = null
    private var memoryAtMs: Long? = null
    private var memoryAtTimeConflicted = false
    private var memoryLimited = false
    private var previewCpuPressure = PreviewCpuPressure()
    private var memoryClearSince: Long? = null
    private var thermal = ThermalInput(null, null, null, null, 60)
    private var thermalUpdateAtMs: Long? = null
    private var sawHeadroom = false
    private val headroomHistory = java.util.ArrayDeque<Pair<Long, Float>>()
    private var networkAtMs: Long? = null
    private var networkInput: NetworkInput? = null
    private data class SharedRawObservation(val sample: SustainableAbrPolicy.Sample, val quality: String,
        val fps: Int, val automatic: Boolean, val health: SharedNetworkHealth.Assessment)
    private var sharedRawObservation: SharedRawObservation? = null
    private var networkAtTimeConflicted = false

    private fun invalidateSameTimeNetwork(now: Long): Plan {
        if (networkAtTimeConflicted) return prior
        networkAtTimeConflicted = true
        networkInput = null
        networkRisk = Risk.UNKNOWN
        networkHealthySince = null
        bitratePolicy.resetEvidence()
        if (pending["shared"]?.let { !it.manual && !it.independentAuto } == true)
            issue("shared", now, null, 0, shared = true, manual = false)
        prior = prior.copy(bitrate = prior.bitrate?.copy(commandedBps = null, commandId = null,
            result = "REJECTED", reason = "Conflicting same-time network observations"))
        localQualification.reset()
        try { onWorkload(AdaptiveWorkloadLearning.Sample(now, emptyList(), null, false,
            Risk.UNKNOWN, Risk.UNKNOWN, unchangedBitrates = false)) } catch (_: Exception) { }
        return build(maxOf(now, prior.atMs), reason = "Conflicting shared transport observations; recovery held")
    }
    private var latestGroups: List<GroupInput>? = null
    private var networkRisk = Risk.UNKNOWN
    // Unknown network is not evidence of recovery after observed congestion.
    // Before any observed pressure, however, ABR may be deliberately disabled.
    private var networkPressureLatched = false
    private var networkHealthySince: Long? = null
    private var captureHealthy: Boolean? = null
    private var groupsAtMs: Long? = null
    private var sameTimeGroupConflict = false
    private data class WorkloadAtTime(val samples: List<WorkloadSample>, val capture: Boolean?,
        val audio: AudioEncodedProgress.State, val legs: AudioLegs?)
    private var workloadAtMs: Long? = null
    private var workloadAtTime: WorkloadAtTime? = null
    private var lastPreviewRecoveryMs: Long? = null
    private val groupRecoveryMs = mutableMapOf<String, Long>()
    private var prior = Plan(sessionId = sessionId, previewFps = maxPreviewFps)
    private var sequence = 0L

    private fun invalidateSameTimeWorkload(now: Long) {
        sameTimeGroupConflict = true
        captureHealthy = null
        localQualification.reset()
        workloadAssessment = workloadAssessment.copy(atMs = now,
            state = if (workloadAssessment.state == WorkloadAssessment.State.PRESSURED) WorkloadAssessment.State.PRESSURED else WorkloadAssessment.State.UNKNOWN,
            groups = workloadAssessment.groups.mapValues { (_, state) ->
                if (state == WorkloadAssessment.State.PRESSURED) state else WorkloadAssessment.State.UNKNOWN
            }, reasons = workloadAssessment.reasons + "Conflicting same-time observations; local progress unknown")
        // Retire the session's collector and cancel any still-queued write.
        // A record already persisted before the contradiction cannot be undone
        // by this callback and requires a transactional learning design.
        try { onWorkload(AdaptiveWorkloadLearning.Sample(now, emptyList(), null, false,
            Risk.UNKNOWN, Risk.UNKNOWN, unchangedBitrates = false)) } catch (_: Exception) { }
    }

    private fun age(now: Long, at: Long?): Long? = at?.takeIf { it >= 0 && now >= it }?.let { now - it }
    /** Only a recent, successful OS observation can authorize recovery. */
    private fun memoryClear(now: Long): Boolean = !memoryLimited && memoryLow == false &&
        age(now, memoryAtMs)?.let { it <= 15_000 } == true
    private fun audioClear(now: Long): Boolean = !audioProtection.limited &&
        audioState == AudioEncodedProgress.State.LOCAL_PROGRESS && age(now, audioAtMs)?.let { it <= 5_000 } == true
    private fun groupEvidenceClear(input: GroupInput, now: Long): Boolean = input.recoveryEvidenceClear &&
        (input.videoTimestamp?.let { it.recoveryClear && age(now, it.atMs)?.let { elapsed -> elapsed <= 5_000 } == true } ?: true)
    private fun <T> measurement(now: Long, value: T?, at: Long?, valid: Boolean = true): Measurement<T> {
        val elapsed = age(now, at)
        val freshness = when {
            value == null || at == null -> Freshness.MISSING
            !valid || elapsed == null -> Freshness.INVALID
            elapsed > 15_000 -> Freshness.STALE
            else -> Freshness.FRESH
        }
        return Measurement(value, at, elapsed, freshness)
    }
    private fun measurements(now: Long): Measurements {
        val status = measurement(now, thermal.status, thermal.statusAtMs, thermal.status?.let { it in 0..6 } ?: true)
        val headroom = measurement(now, thermal.headroom, thermal.headroomAtMs,
            thermal.headroom?.let { it.isFinite() && it >= 0f } ?: true)
        val memory = measurement(now, memoryLow, memoryAtMs)
        val network = measurement(now, networkInput, networkAtMs, networkInput?.valid ?: true)
        val capture = measurement(now, captureHealthy, groupsAtMs)
        val groups = measurement(now, latestGroups?.toList(), groupsAtMs)
        val confidence = when {
            status.freshness != Freshness.FRESH && headroom.freshness != Freshness.FRESH -> Confidence.UNKNOWN
            status.freshness == Freshness.FRESH && memory.freshness == Freshness.FRESH &&
                allOutputNetworkRisk(now) != Risk.UNKNOWN && capture.freshness == Freshness.FRESH &&
                groups.freshness == Freshness.FRESH -> Confidence.OBSERVED_INPUTS
            else -> Confidence.LIMITED
        }
        return Measurements(now, status, headroom, memory, network, capture, groups, confidence)
    }
    private fun trend(now: Long): HeadroomTrend {
        if (freshThermalHeadroom(now, thermal.headroom, thermal.headroomAtMs) == null) return HeadroomTrend.UNKNOWN
        val recent = headroomHistory.filter { age(now, it.first)?.let { elapsed -> elapsed <= 60_000 } == true }
        if (recent.size < 3 || recent.last().first - recent.first().first < 20_000) return HeadroomTrend.UNKNOWN
        val change = recent.last().second - recent.first().second
        return when {
            change >= .1f -> HeadroomTrend.RISING
            change <= -.1f -> HeadroomTrend.FALLING
            else -> HeadroomTrend.STABLE
        }
    }
    private fun powerSaveBlocksRecovery(now: Long): Boolean =
        vitalsObservation?.let { v ->
            age(now, v.atMs)?.let { it <= 15_000 } == true &&
                (v.powerSaveMode == true || (v.batteryPercent != null && v.batteryPercent in 1..10))
        } == true

    private fun isTransactionInFlight(groupId: String, now: Long): Boolean {
        val tx = mediaTransactions[groupId] ?: return false
        return tx.state in setOf("REQUESTED", "PREPARED_CANDIDATE", "SWITCHED_AWAITING_DOWNSTREAM") &&
            age(now, tx.updatedAtMs)?.let { it <= 20_000L } == true
    }

    private fun thermalRisk(now: Long): Risk {
        val status = thermal.status?.takeIf { it in 0..6 && age(now, thermal.statusAtMs)?.let { a -> a <= 15_000 } == true }
        val headroom = freshThermalHeadroom(now, thermal.headroom, thermal.headroomAtMs)
        val freshBatteryCritical = vitalsObservation?.let { v ->
            age(now, v.atMs)?.let { it <= 15_000 } == true && v.batteryTempDeciC != null && v.batteryTempDeciC >= 480
        } == true
        val freshBatteryHot = vitalsObservation?.let { v ->
            age(now, v.atMs)?.let { it <= 15_000 } == true && v.batteryTempDeciC != null && v.batteryTempDeciC >= 450
        } == true
        if (status != null && status >= 4 || freshBatteryCritical) return Risk.CRITICAL
        if (status != null && status >= 3 || headroom != null && headroom >= .9f || freshBatteryHot) return Risk.CAUTION
        if (status == null || sawHeadroom && headroom == null) return Risk.UNKNOWN
        return if (status <= 1 && (headroom == null || headroom < .7f)) Risk.CLEAR else Risk.CAUTION
    }
    private fun effectiveNetwork(now: Long): Risk = if (age(now, networkAtMs)?.let { it <= 15_000 } == true) networkRisk else Risk.UNKNOWN
    private fun independentNetworkRisk(now: Long, group: String): Risk {
        val observation = independentNetworkObservations[group]
        return when {
            observation == null || !observation.valid || age(now, observation.sampledAtMs)?.let { it <= 15_000 } != true -> Risk.UNKNOWN
            observation.queuePressure -> Risk.CAUTION
            observation.transportProgress == true -> Risk.CLEAR
            else -> Risk.UNKNOWN
        }
    }
    /** Aggregate only current groups; a silent socket cannot establish a clear path.
     * Pressure remains visible even if another group is unknown. This is local
     * progress/queue evidence, not a receiver or spare-capacity measurement. */
    private fun allOutputNetworkRisk(now: Long): Risk {
        val inputs = latestGroups
        if (inputs == null || inputs.isEmpty()) return effectiveNetwork(now)
        if (age(now, groupsAtMs)?.let { it <= 15_000 } != true) return Risk.UNKNOWN
        val risks = inputs.map { group ->
            if (group.sharesNetworkEncoder) effectiveNetwork(now) else independentNetworkRisk(now, group.id)
        }
        return when {
            Risk.CAUTION in risks || Risk.CRITICAL in risks -> Risk.CAUTION
            risks.all { it == Risk.CLEAR } -> Risk.CLEAR
            else -> Risk.UNKNOWN
        }
    }
    /**
     * Only a proven local codec/presentation deficit qualifies as encoder-below-band
     * evidence for FPS admission. A bare HANDOFF_DEFICIT is produced by the render
     * owner intentionally withholding frames to hold the ideal 60 Hz deadline
     * (OutputFrameClock.take returns false until due); treating that pacing
     * accounting as encoder overload halves a healthy 60 FPS stream and triggers
     * a 60->45->60 stop/start oscillation.
     */
    internal fun encoderDeficitEvidence(
        indications: Set<RuntimeWorkloadEvidence.Indication>,
        localEvidence: RuntimeWorkloadEvidence.State?
    ): Boolean = localEvidence == RuntimeWorkloadEvidence.State.PRESSURED &&
        (RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT in indications ||
            RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT in indications)

    private fun build(now: Long, groups: Map<String, GroupPlan> = prior.groups,
        preview: Int = prior.previewFps, bitrate: BitratePlan? = prior.bitrate,
        rejected: List<String> = emptyList(), reason: String,
        manualBitrates: Map<String, ManualBitratePlan> = prior.manualBitrates,
        independentBitrates: Map<String, ManualBitratePlan> = prior.independentBitrates): Plan {
        val t = thermalRisk(now)
        val n = allOutputNetworkRisk(now)
        val currentGroupIds = latestGroups?.mapTo(mutableSetOf()) { it.id } ?: emptySet()
        if (localQualification.current().state in setOf(LocalWorkloadQualification.State.LOCAL_WINDOW, LocalWorkloadQualification.State.OBSERVING) &&
            (captureHealthy != true || !audioClear(now) || !memoryClear(now) || t != Risk.CLEAR || n != Risk.CLEAR ||
                age(now, groupsAtMs)?.let { it <= 5_000 } != true)) localQualification.reset()
        val state = when {
            t == Risk.CRITICAL -> State.CRITICAL
            t == Risk.CAUTION || n == Risk.CAUTION || memoryLimited || audioProtection.limited || captureHealthy == false ||
                ("shared" in currentGroupIds && sharedForceRenderFailed) || uncertainBitrateGroups.any { it in currentGroupIds } ||
                bitrateOutputEffect.snapshot().any { (id, effect) -> id in currentGroupIds && effect.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET } ||
                fpsOutputEffect.snapshot().any { (id, effect) -> id in currentGroupIds &&
                    (effect.state == FpsOutputEffect.State.OUTPUT_ABOVE_BAND || effect.state == FpsOutputEffect.State.APPLICATION_FAILED) } -> State.CAUTION
            groups.values.any { it.commandedFps < it.requestedFps || it.commandedSlots < 2 } -> State.ADAPTING
            t == Risk.UNKNOWN || n == Risk.UNKNOWN || !audioClear(now) || !memoryClear(now) || captureHealthy == null || groups.isEmpty() ||
                latestGroups?.any { !groupEvidenceClear(it, now) || !fpsOutputEffect.clearForRecovery(it.id, now) ||
                    !bitrateOutputEffect.clearForRecovery(it.id, now) } != false ||
                age(now, groupsAtMs)?.let { it <= 15_000 } != true -> State.INITIALIZING
            rejected.isNotEmpty() -> State.RECOVERING
            else -> State.STABLE
        }
        return Plan(++sequence, now, state, t, n, age(now, thermal.statusAtMs), age(now, thermal.headroomAtMs),
            preview, groups, bitrate, memoryClear(now) && t == Risk.CLEAR && n == Risk.CLEAR && captureHealthy == true && groups.isNotEmpty() && uncertainBitrateGroups.none { it in currentGroupIds } && audioClear(now) &&
                latestGroups?.none { it.backpressured || !groupEvidenceClear(it, now) || !forceRenderClear(it.id) ||
                    !fpsOutputEffect.clearForRecovery(it.id, now) || !bitrateOutputEffect.clearForRecovery(it.id, now) } == true &&
                age(now, groupsAtMs)?.let { it <= 15_000 } == true,
            reason, rejected, measurements(now), manualBitrates, trend(now), sessionId,
            memoryLow, memoryAtMs, memoryLimited, prior.executedBitrates, independentBitrates,
            independentNetworkObservations.toMap(), localQualification.current(), fpsOutputEffect.snapshot(), uncertainBitrateGroups.toSet(),
            audioState, audioAtMs, audioProtection.limited, automaticWorkload,
            workloadAssessment, bitrateOutputEffect.snapshot(), prior.observedCodecOutput, prior.audioLegs,
            prior.bitrateRestores, prior.workloadRestores,
            interventionOutcomes.toMap(), vitalsObservation, mediaTransactions.toMap()).also {
                prior = it
                // Diagnostics must never prevent arbitration or actuator execution.
                try { onDecision(it) } catch (_: Exception) { }
            }
    }

    /** Sample and decide preview under the same lock as thermal evidence. */
    @Synchronized fun evaluateThermal(now: Long, status: Int?, statusAtMs: Long?,
        headroom: Float?, headroomAtMs: Long?): ThermalEvaluation {
        require(now >= 0)
        if (thermalUpdateAtMs?.let { now < it } == true)
            return ThermalEvaluation(prior, ThermalWorkloadPolicy.Budget(prior.previewFps,
                prior.previewFps < maxPreviewFps, "Out-of-order thermal sample ignored"))
        val freshStatus = status?.takeIf { it in 0..6 && age(now, statusAtMs)?.let { a -> a <= 15_000 } == true }
        val budget = previewPolicy.update(now, freshStatus, freshThermalHeadroom(now, headroom, headroomAtMs))
        val plan = updateThermal(now, ThermalInput(status, statusAtMs, headroom, headroomAtMs, budget.previewFps))
        val reported = if (plan.previewFps != budget.previewFps) budget.copy(previewFps = plan.previewFps,
            constrained = true, message = "Local preview cap ${plan.previewFps} FPS: memory, estimated app CPU, thermal and audio safeguards may apply; recovery requires fresh evidence and cooldown.") else budget
        return ThermalEvaluation(plan, reported)
    }

    /** Record independently sampled combined PCM/AAC progress for this session.
     * A missing, stale or stalled observation never authorizes added workload. */
    @Synchronized fun observeAudio(now: Long, audio: AudioEncodedProgress.State): Boolean {
        if (retired || now < 0 || audioAtMs?.let { now < it } == true) return false
        if (audioAtMs == now) {
            if (audio == audioState) return true
            // Conflicting same-timestamp observations cannot authorize recovery.
            audioState = AudioEncodedProgress.State.UNKNOWN
            prior = prior.copy(audioLegs = null)
            audioLegsAtMs = now
            audioLegsConflicted = true
            localQualification.reset()
            build(maxOf(now, prior.atMs), reason = "Conflicting audio observations; recovery held")
            return false
        }
        audioState = audio
        audioAtMs = now
        audioProtection.observe(now, audio)
        return true
    }

    /** Evaluate raw workload with one as-of thermal snapshot and one policy owner.
     * Source timestamps stay independent; this is not an atomic sensor collection. */
    @Synchronized fun evaluateWorkload(now: Long, samples: List<WorkloadSample>, captureOk: Boolean?,
        audio: AudioEncodedProgress.State = AudioEncodedProgress.State.UNKNOWN,
        audioLegs: AudioLegs? = null): WorkloadEvaluation {
        require(now >= 0 && samples.map { it.id }.distinct().size == samples.size && samples.all { it.pixelsPerSecond >= 0 })
        // A renderer may still be winding down after this session was retired.
        // It must not receive a new actionable plan or publish late decisions.
        if (retired || groupsAtMs?.let { now < it } == true)
            return WorkloadEvaluation(prior, emptyMap(), accepted = false)
        if (groupsAtMs == now && (sameTimeGroupConflict || captureOk != captureHealthy)) {
            if (!sameTimeGroupConflict) invalidateSameTimeWorkload(now)
            build(maxOf(now, prior.atMs), reason = "Conflicting same-time capture observations; recovery held")
            return WorkloadEvaluation(prior, emptyMap(), accepted = false)
        }
        val currentWorkload = WorkloadAtTime(samples.toList(), captureOk, audio, audioLegs)
        if (workloadAtMs == now) {
            if (workloadAtTime != currentWorkload) {
                invalidateSameTimeWorkload(now)
                if (workloadAtTime?.audio != audio || workloadAtTime?.legs != audioLegs) {
                    prior = prior.copy(audioLegs = null)
                    audioLegsAtMs = now
                    audioLegsConflicted = true
                    if (workloadAtTime?.audio != audio) audioState = AudioEncodedProgress.State.UNKNOWN
                }
                build(maxOf(now, prior.atMs), reason = "Conflicting same-time workload observations; recovery held")
            }
            return WorkloadEvaluation(prior, emptyMap(), accepted = false)
        }
        workloadAtMs = now
        workloadAtTime = currentWorkload
        // A supplied pair that disagrees with the aggregate is not permission to
        // increase workload or claim progress. Missing leg detail on legacy callers
        // remains supported; production callers provide both in the same sample.
        val consistentLegs = audioLegs?.takeIf { it.atMs == now && combinedLocalAudio(it.capture, it.encoded) == audio }
        val effectiveAudio = if (audioLegs != null && consistentLegs == null) AudioEncodedProgress.State.UNKNOWN else audio
        if (!observeAudio(now, effectiveAudio)) return WorkloadEvaluation(prior, emptyMap(), accepted = false)
        // Do not present contradictory or differently sampled legs as a diagnosis.
        if (audioLegsAtMs == now) {
            if (prior.audioLegs != consistentLegs) audioLegsConflicted = true
        } else {
            audioLegsAtMs = now
            audioLegsConflicted = false
        }
        prior = prior.copy(audioLegs = if (audioLegsConflicted) null else consistentLegs)
        samples.forEach { fpsOutputEffect.observe(it.id, now, it.encodedCadence) }
        // Use the groups being sampled, not the previous render tick's topology.
        val networks = samples.associate { it.id to if (it.sharesNetworkEncoder) effectiveNetwork(now)
            else independentNetworkRisk(now, it.id) }
        val currentNetwork = when {
            networks.isEmpty() -> Risk.UNKNOWN
            networks.values.any { it == Risk.CAUTION || it == Risk.CRITICAL } -> Risk.CAUTION
            networks.values.all { it == Risk.CLEAR } -> Risk.CLEAR
            else -> Risk.UNKNOWN
        }
        // Timestamp continuity is additional local evidence, never a pressure
        // diagnosis. A missing timestamp on legacy callers is not fabricated.
        fun timestampClear(sample: WorkloadSample) = sample.videoTimestamp?.let {
            it.atMs == now && it.recoveryClear
        } ?: true
        workloadAssessment = WorkloadAssessment.assess(now, samples.map {
            WorkloadAssessment.Group(it.id, networks.getValue(it.id),
                if (timestampClear(it)) it.localEvidence else RuntimeWorkloadEvidence.State.UNKNOWN, it.backpressured,
                it.recoveryEvidenceClear && timestampClear(it) && fpsOutputEffect.clearForRecovery(it.id, now),
                it.id !in uncertainBitrateGroups && forceRenderClear(it.id) && bitrateOutputEffect.clearForRecovery(it.id, now),
                it.indications)
        }, captureOk, memoryClear(now), thermalRisk(now), effectiveAudio)
        evaluateInterventions(now)
        // Learning and local qualification must consume the same assessed group
        // evidence as runtime. In particular raw mailbox pressure cannot be
        // hidden by an otherwise healthy-looking codec counter.
        fun assessedEvidence(sample: WorkloadSample): RuntimeWorkloadEvidence.State? {
            // Pressure still drives immediate runtime protection, but cannot be
            // attributed to a stable startup profile while an actuator failed,
            // is uncertain, or lacks recent post-command output. The aggregate
            // assessment deliberately prioritizes pressure over these unknowns.
            if (sample.id in uncertainBitrateGroups || !forceRenderClear(sample.id) ||
                !fpsOutputEffect.clearForRecovery(sample.id, now) ||
                !bitrateOutputEffect.clearForRecovery(sample.id, now))
                return RuntimeWorkloadEvidence.State.UNKNOWN
            return when (workloadAssessment.groups[sample.id]) {
                WorkloadAssessment.State.PRESSURED -> if (sample.localEvidence == RuntimeWorkloadEvidence.State.PRESSURED)
                    RuntimeWorkloadEvidence.State.PRESSURED else RuntimeWorkloadEvidence.State.OBSERVING
                WorkloadAssessment.State.UNKNOWN -> RuntimeWorkloadEvidence.State.UNKNOWN
                WorkloadAssessment.State.OBSERVING -> RuntimeWorkloadEvidence.State.OBSERVING
                WorkloadAssessment.State.LOCAL_PROGRESS -> sample.localEvidence
                null -> RuntimeWorkloadEvidence.State.UNKNOWN
            }
        }
        localQualification.sample(now, samples.map {
            val evidence = assessedEvidence(it)
            LocalWorkloadQualification.Group(it.id, it.pixelsPerSecond, it.requestedFps, it.appliedFps,
                it.sceneRevision, prior.executedBitrates[it.id]?.commandId ?: 0L, evidence,
                it.captureWidth, it.captureHeight, it.previewAttached)
        }, captureOk, memoryClear(now), thermalRisk(now), currentNetwork, effectiveAudio)
        // Learning sees the very same session-fenced, fresh evidence as control.
        // It must never be able to stop rendering or authorize a command.
        try {
            onWorkload(AdaptiveWorkloadLearning.Sample(now, samples.map {
                val evidence = assessedEvidence(it)
                AdaptiveWorkloadLearning.Group(it.id, it.requestedFps, it.appliedFps, it.sceneRevision, evidence,
                    it.captureWidth, it.captureHeight, it.requestedPixelsPerSecond, it.pixelsPerSecond)
            }, captureOk, memoryClear(now), thermalRisk(now), currentNetwork,
                prior.executedBitrates.isEmpty() && uncertainBitrateGroups.isEmpty() && pending.isEmpty(), effectiveAudio))
        } catch (_: Exception) { /* learning is optional, control is not */ }
        val status = thermal.status
        val statusAt = thermal.statusAtMs
        val headroom = freshThermalHeadroom(now, thermal.headroom, thermal.headroomAtMs)
        // Fresh device-heat evidence already treated as CONSTRAINED by SessionAdmission
        // and RuntimePerformanceEvidence (battery is a proxy, not SoC temperature;
        // CPU share is an approximate /proc-derived estimate). Unknown stays neutral.
        val vitals = vitalsObservation?.takeIf { age(now, it.atMs)?.let { a -> a <= 15_000 } == true }
        val deviceHeatPressure = vitals?.let { (it.batteryTempDeciC ?: 0) >= 450 ||
            (it.processCpuPercent ?: 0f) >= 100f } == true
        val deviceThermalPressure = (status?.takeIf { it in 0..6 && age(now, statusAt)?.let { a -> a <= 15_000 } == true }
            ?.let { it >= 2 } == true) || (headroom != null && headroom >= 0.7f)
        // Aggregate multi-stream relief: sustained device heat + more than one independent
        // encoder group exceeding the conservative pixel/second ceiling, even when no single
        // destination is backpressured. Never blames a healthy sibling for a local stall.
        val multiStreamSustainedExcess = multiStreamThermalPressure.update(now, samples,
            deviceThermalPressure, deviceHeatPressure)
        val freshHeat = sustainedMultiStreamHeatAtMs?.let { now - it in 0..15_000L } == true
        // Within the 15 s observation fence the most recent sustained-heat
        // verdict remains honest fresh evidence, even on a tick where the
        // aggregate pixel/second or heat-proxy sample is momentarily absent.
        // Without this, a single dropped sample cleared the advisory and
        // bounced optional-work policies back and forth.
        val sustainedHeatNow = multiStreamSustainedExcess || freshHeat
        if (multiStreamSustainedExcess) sustainedMultiStreamHeatAtMs = now
        else if (!freshHeat) sustainedMultiStreamHeatAtMs = null
        val aggregatePixelsPerSecond = samples.filter { !it.sharesNetworkEncoder }
            .sumOf { it.pixelsPerSecond.coerceAtLeast(0L) }
        val decisions = mailboxPolicy.update(now, status, statusAt, samples.filter { it.hasMailbox }.map {
            PerOutputThermalPolicy.Signal(it.id, it.pixelsPerSecond, it.backpressured,
                aggregatePixelsPerSecond, sustainedHeatNow)
        }, deviceHeat = deviceHeatPressure)
        val fps = encodedPolicy.update(now, status, statusAt, headroom, samples.map {
            // Demand-gated local codec deficit only: never treat low static-scene
            // cadence as encoder overload. Static repeat frames keep demand alive.
            EncodedWorkloadGovernor.Signal(it.id, it.requestedFps, it.backpressured,
                aggregatePixelsPerSecond, sustainedHeatNow,
                encoderBelowBand = encoderDeficitEvidence(it.indications, it.localEvidence))
        }, deviceHeat = deviceHeatPressure)
        val plan = updateGroups(now, samples.map {
            GroupInput(it.id, it.requestedFps, if (automaticWorkload) fps.getValue(it.id).fps else it.requestedFps,
                if (automaticWorkload) decisions[it.id]?.slots ?: 2 else 2,
                it.backpressured, it.sharesNetworkEncoder, it.encodedCadence,
                it.recoveryEvidenceClear && timestampClear(it) && fpsOutputEffect.clearForRecovery(it.id, now), it.videoTimestamp, it.captureCadence)
        }, captureOk)
        return WorkloadEvaluation(plan, samples.associate { sample -> sample.id to
            if (!automaticWorkload) "Custom mode: observing pressure; requested FPS and queue settings retained. Actual output is not verified."
            else listOfNotNull(decisions[sample.id]?.reason, fps.getValue(sample.id).message,
                "ASI: " + plan.groups.getValue(sample.id).reason).joinToString("; ") })
    }

    /** Apply the render-owner's small in-memory pacing/mailbox updates exactly once.
     * Retirement, a superseding decision, or expiry invalidates an evaluated plan.
     * The callback must not perform EGL, codec or socket I/O, or take owner
     * locks; it may take the short mailbox monitor (which never calls ASI).
     * Holding the monitor makes retirement linearize with application:
     * when retire returns, no callback from this session can subsequently start. */
    @Synchronized fun executeWorkload(evaluation: WorkloadEvaluation, clock: () -> Long,
        validate: (WorkloadEvaluation) -> Boolean = { true },
        rollback: () -> Boolean = { false },
        apply: (WorkloadEvaluation) -> Unit): Boolean {
        val plan = evaluation.plan
        val now = clock()
        if (retired || !evaluation.accepted || plan.sessionId != sessionId ||
            plan.sequence != prior.sequence || plan.sequence == appliedWorkloadSequence ||
            age(now, plan.atMs)?.let { it <= 15_000 } != true) return false
        // Policy history can advance even when an earlier command lost a race.
        // Compare increases with what was actually applied, not that history.
        fun permitted(at: Long): Boolean {
            for ((id, next) in plan.groups) {
                val ceiling = uncertainWorkload[id]
                if (ceiling != null && (next.commandedFps > ceiling.fps || next.commandedSlots > ceiling.slots)) return false
                val applied = appliedWorkloadGroups[id]
                val increasing = next.commandedFps > (applied?.commandedFps ?: next.requestedFps) ||
                    next.commandedSlots > (applied?.commandedSlots ?: 2)
                val input = latestGroups?.firstOrNull { it.id == id }
                if (increasing && (!audioClear(at) || !memoryClear(at) || thermalRisk(at) != Risk.CLEAR ||
                        captureHealthy != true || input == null || input.backpressured || !groupEvidenceClear(input, at) ||
                        !forceRenderClear(id) || !fpsOutputEffect.clearForRecovery(id, at) || !bitrateOutputEffect.clearForRecovery(id, at) ||
                        (if (input.sharesNetworkEncoder) effectiveNetwork(at) else independentNetworkRisk(at, id)) != Risk.CLEAR)) return false
            }
            return true
        }
        if (!permitted(now)) return false
        // The actual owner can reject a now-invalid topology/evidence before
        // any controls are touched. Reductions need not depend on recovery
        // eligibility; the owner decides which commands require this check.
        if (!try { validate(evaluation) } catch (_: Exception) { false }) return false
        val checkedAt = clock()
        if (retired || plan.sequence != prior.sequence || plan.sequence == appliedWorkloadSequence || checkedAt < now ||
            age(checkedAt, plan.atMs)?.let { it <= 15_000 } != true || !permitted(checkedAt)) return false
        val changed = plan.groups.any { (id, group) ->
            val previous = appliedWorkloadGroups[id]
            previous != null && (previous.commandedFps != group.commandedFps || previous.commandedSlots != group.commandedSlots)
        } || appliedWorkloadGroups.keys != plan.groups.keys
        // Invalidate before callbacks: a partially applied or throwing owner callback
        // is not evidence that the old operating context survived unchanged.
        if (changed) localQualification.reset()
        val fpsChanges = plan.groups.filter { (id, group) ->
            group.commandedFps != (appliedWorkloadGroups[id]?.commandedFps ?: group.requestedFps)
        }
        fun markUncertain(failureTime: Long, reason: String, rollbackVerified: Boolean = false) {
            localQualification.reset()
            val failedAt = maxOf(failureTime, now, prior.atMs)
            val restores = prior.workloadRestores.toMutableMap()
            plan.groups.forEach { (id, group) ->
                val old = appliedWorkloadGroups[id]
                val earlier = uncertainWorkload[id]
                uncertainWorkload[id] = WorkloadCeiling(
                    minOf(group.commandedFps, old?.commandedFps ?: group.requestedFps, earlier?.fps ?: group.requestedFps),
                    minOf(group.commandedSlots, old?.commandedSlots ?: 2, earlier?.slots ?: 2))
                fpsOutputEffect.failed(id, plan.sequence, group.commandedFps, failedAt)
                restores[id] = WorkloadRestore(plan.sequence, rollbackVerified)
            }
            prior = prior.copy(workloadRestores = restores)
            if (!retired) build(failedAt, reason = reason)
        }
        try { apply(evaluation) } catch (error: Throwable) {
            val restored = try { rollback() } catch (_: Throwable) { false }
            markUncertain(clock().coerceAtLeast(now), "Workload application failed; local effect unknown", restored)
            throw error
        }
        val appliedAt = clock()
        // A callback may re-enter the coordinator, or take long enough that
        // the command/evidence expires. A returned callback is not a current
        // application if its session or decision has changed in the meantime.
        if (retired || plan.sequence != prior.sequence || appliedAt < now ||
            age(appliedAt, plan.atMs)?.let { it <= 15_000 } != true) {
            val restored = try { rollback() } catch (_: Throwable) { false }
            markUncertain(appliedAt.coerceAtLeast(now), "Workload application completed stale; local effect unknown", restored)
            return false
        }
        fpsRecoveryTrials.keys.retainAll(plan.groups.keys)
        fpsRollbackStreaks.keys.retainAll(plan.groups.keys)
        interventionTrackers.keys.retainAll(plan.groups.keys)
        interventionOutcomes.keys.retainAll(plan.groups.keys)
        plan.groups.forEach { (id, next) ->
            val old = appliedWorkloadGroups[id]
            val trial = fpsRecoveryTrials[id]
            if (trial != null && next.commandedFps <= trial.previousFps) {
                // Start cooldown only after the render-owner callback returns.
                fpsRecoveryTrials.remove(id)
                fpsRollbackStreaks[id] = (fpsRollbackStreaks[id] ?: 0) + 1
                groupRecoveryMs[id] = appliedAt
            } else if (old != null && next.commandedFps > old.commandedFps) {
                fpsRecoveryTrials[id] = FpsRecoveryTrial(old.commandedFps, next.commandedFps, appliedAt)
            }
            val priorFps = old?.commandedFps ?: next.requestedFps
            val priorSlots = old?.commandedSlots ?: 2
            if (next.commandedFps < priorFps) {
                recordIntervention(id, InterventionKind.FPS_STEP_DOWN, appliedAt)
            } else if (next.commandedSlots < priorSlots && id !in interventionTrackers) {
                recordIntervention(id, InterventionKind.MAILBOX_SLOT_REDUCTION, appliedAt)
            }
        }
        fpsOutputEffect.retain(plan.groups.keys)
        val previouslyFailed = fpsOutputEffect.snapshot().filterValues { it.state == FpsOutputEffect.State.APPLICATION_FAILED }.keys
        plan.groups.filterKeys { it in fpsChanges || it in previouslyFailed }.forEach { (id, group) ->
            fpsOutputEffect.applied(id, plan.sequence, group.commandedFps, appliedAt)
        }
        appliedWorkloadSequence = plan.sequence
        appliedWorkloadGroups = plan.groups
        plan.groups.keys.forEach { uncertainWorkload.remove(it) }
        prior = prior.copy(workloadRestores = prior.workloadRestores - plan.groups.keys)
        if (changed || previouslyFailed.isNotEmpty()) build(clock().coerceAtLeast(now),
            reason = "Workload owner callback returned; gathering a new local observation window")
        return true
    }

    /** Record supplementary device vitals (battery level/temp, memory bytes, power-save mode, process CPU). */
    @Synchronized fun observeVitals(
        now: Long,
        availMemoryBytes: Long? = null,
        totalMemoryBytes: Long? = null,
        batteryPercent: Int? = null,
        batteryTempDeciC: Int? = null,
        powerSaveMode: Boolean? = null,
        processCpuPercent: Float? = null,
        availableCpuCount: Int? = null
    ): Plan {
        require(now >= 0)
        if (retired || vitalsObservation?.let { now < it.atMs } == true) return prior
        previewCpuPressure.observe(now, processCpuPercent, availableCpuCount)
        val validAvail = availMemoryBytes?.takeIf { it >= 0L }
        val validTotal = totalMemoryBytes?.takeIf { it > 0L }
        if (validAvail != null && validTotal != null && validAvail * 100L / validTotal < 8L) {
            memoryLimited = true
            memoryClearSince = null
        }
        vitalsObservation = VitalsObservation(
            atMs = now,
            availMemoryBytes = validAvail,
            totalMemoryBytes = validTotal,
            batteryPercent = batteryPercent?.takeIf { it in 0..100 },
            batteryTempDeciC = batteryTempDeciC?.takeIf { it in -200..1000 },
            powerSaveMode = powerSaveMode,
            processCpuPercent = processCpuPercent?.takeIf { it.isFinite() && it >= 0f }
        )
        return build(maxOf(now, prior.atMs), reason = "Device vitals observed")
    }

    /** Reset pre-switch cadence/bitrate baselines when a group's encoder/profile is transactionally switched or rolled back. */
    @Synchronized fun onProfileSwitched(now: Long, groupId: String, newFps: Int, newBitrateBps: Int, encoderGeneration: Long) {
        if (retired || groupId.isBlank()) return
        if (pending[groupId]?.independentAuto == true) {
            issue(groupId, now, null, 0, shared = false, manual = false)
        }
        bitrateRecoveryTrials.remove(groupId)
        fpsRecoveryTrials.remove(groupId)
        independentPolicies[groupId]?.resetEvidence()
        if (newBitrateBps > 0) {
            independentPolicies.getOrPut(groupId) { SustainableAbrPolicy() }.onCommandSubmitted(now, newBitrateBps)
        }
        fpsOutputEffect.applied(groupId, prior.sequence, newFps.coerceAtLeast(1), now, encoderGeneration)
        // Replacing the codec invalidates the previous codec's bitrate evidence.
        // This is an output-consistency observation, not a bitrate readback.
        if (newBitrateBps > 0) bitrateOutputEffect.applied(groupId, prior.sequence, newBitrateBps, now, encoderGeneration)
        else bitrateOutputEffect.failed(groupId)
        prior = prior.copy(
            executedBitrates = prior.executedBitrates - groupId,
            observedCodecOutput = prior.observedCodecOutput - groupId
        )
        localQualification.reset()
    }

    /** Record a live MediaGraphTransaction lifecycle transition for a group. */
    @Synchronized fun observeMediaTransaction(
        now: Long,
        id: Long,
        groupId: String,
        state: String,
        detail: String = "",
        rollbackRequalified: Boolean = false
    ): Plan {
        require(now >= 0)
        if (retired || groupId.isBlank() || id <= 0L) return prior
        val previous = mediaTransactions[groupId]
        val pendingStates = setOf("REQUESTED", "PREPARED_CANDIDATE", "SWITCHED_AWAITING_DOWNSTREAM")
        if (previous != null) {
            if (now < previous.updatedAtMs || id < previous.id) return prior
            // A rejected concurrent request must not displace the in-flight owner.
            if (id != previous.id && previous.state in pendingStates) return prior
            // Only the transaction owner's explicit fresh-evidence path may
            // advance an unverified rollback; late ordinary callbacks cannot.
            if (id == previous.id && previous.state !in pendingStates &&
                !(previous.state == "ROLLBACK_UNVERIFIED" && state == "ROLLED_BACK_VERIFIED" && rollbackRequalified)) return prior
            if (id == previous.id && state in pendingStates &&
                pendingStates.indexOf(state) < pendingStates.indexOf(previous.state)) return prior
        }
        mediaTransactions[groupId] = MediaTransactionEvidence(id, groupId, state, now, detail)
        localQualification.reset()
        if (state in setOf("REQUESTED", "PREPARED_CANDIDATE", "SWITCHED_AWAITING_DOWNSTREAM")) {
            if (pending[groupId]?.independentAuto == true) {
                issue(groupId, now, null, 0, shared = false, manual = false)
            }
            independentPolicies[groupId]?.resetEvidence()
        }
        when (state) {
            "COMMITTED_DOWNSTREAM_VERIFIED" -> {
                recordIntervention(groupId, InterventionKind.PROFILE_STEP_DOWN, now)
            }
            "ROLLBACK_UNVERIFIED" -> {
                if (groupId !in uncertainBitrateGroups) rollbackAddedBitrateUncertainty.add(groupId)
                uncertainBitrateGroups.add(groupId)
                val group = appliedWorkloadGroups[groupId] ?: prior.groups[groupId]
                if (group != null) {
                    uncertainWorkload[groupId] = WorkloadCeiling(group.commandedFps, group.commandedSlots)
                }
            }
            "ROLLED_BACK_VERIFIED" -> {
                if (rollbackAddedBitrateUncertainty.remove(groupId)) uncertainBitrateGroups.remove(groupId)
            }
        }
        evaluateInterventions(now)
        return build(maxOf(now, prior.atMs), reason = "Media transaction $state for $groupId")
    }

    /** True when sustained local pressure persists after FPS/mailbox step-down and a safe profile step-down is eligible. */
    @Synchronized fun isProfileStepDownEligible(groupId: String, now: Long): Boolean {
        if (retired || !automaticWorkload || age(now, groupsAtMs)?.let { it <= 15_000 } != true) return false
        val group = appliedWorkloadGroups[groupId] ?: prior.groups[groupId] ?: return false
        if (group.commandedFps > 30 || group.commandedSlots > 1) return false
        val outcome = interventionOutcomes[groupId] ?: return false
        if (outcome.state != InterventionState.NO_IMPROVEMENT) return false
        val diag = workloadAssessment.diagnoses[groupId] ?: return false
        if (diag.state != WorkloadAssessment.State.PRESSURED) return false
        if (diag.primaryCause !in setOf(
                WorkloadAssessment.PrimaryCause.ENCODER_OVERLOAD,
                WorkloadAssessment.PrimaryCause.EGL_PRESENTATION_BOTTLENECK,
                WorkloadAssessment.PrimaryCause.GPU_OR_CONSUMER_CONTENTION,
                WorkloadAssessment.PrimaryCause.THERMAL_THROTTLING
            )
        ) return false
        val tx = mediaTransactions[groupId]
        if (tx != null) {
            if (tx.state !in setOf("COMMITTED_DOWNSTREAM_VERIFIED", "ROLLED_BACK_VERIFIED")) return false
            if (now - tx.updatedAtMs < 45_000L) return false
        }
        return true
    }

    /** Service-thread follow-up for the shared GL force-render cap. A published
     * cap is only a hint until checked against the applied plan of this session.
     * The setter and retirement are serialized. Increases additionally require
     * current safety evidence; setter success remains unverified. */
    @Synchronized fun executeSharedForceRender(session: Long, cap: Int, currentCap: Int,
        clock: () -> Long, apply: () -> Unit): Boolean {
        val now = clock()
        val applied = appliedWorkloadGroups["shared"] ?: return false
        if (retired || session != sessionId || cap <= 0 || cap != applied.commandedFps ||
            prior.groups["shared"] != applied || age(now, groupsAtMs)?.let { it <= 15_000 } != true) return false
        // The group input was computed before applying this new pacing target.
        // Use that recent pre-application proof, not the new target's pending
        // output window (which would deadlock the shared force-render increase).
        if (cap > currentCap && (!audioClear(now) || !bitrateOutputEffect.clearForRecovery("shared", now) || !memoryClear(now) || thermalRisk(now) != Risk.CLEAR ||
                age(now, groupsAtMs)?.let { it <= 5_000 } != true ||
                captureHealthy != true || effectiveNetwork(now) != Risk.CLEAR ||
                latestGroups?.firstOrNull { it.id == "shared" }?.let { !it.backpressured && groupEvidenceClear(it, now) } != true)) return false
        apply()
        return true
    }

    /** A failed setter may have partially changed the GL owner. Do not turn
     * that uncertainty into a successful recovery or a learning window. */
    @Synchronized fun reportSharedForceRender(session: Long, cap: Int, now: Long, returned: Boolean): Boolean {
        if (retired || session != sessionId || cap <= 0 || now < prior.atMs ||
            appliedWorkloadGroups["shared"]?.commandedFps != cap) return false
        sharedForceRenderFailed = !returned
        // Output sampled before a GL command cannot verify its result.
        if (returned) fpsOutputEffect.applied("shared", prior.sequence, cap, now)
        else fpsOutputEffect.failed("shared", prior.sequence, cap, now)
        localQualification.reset()
        val groupState = workloadAssessment.groups["shared"]
        workloadAssessment = workloadAssessment.copy(atMs = now,
            state = if (workloadAssessment.state == WorkloadAssessment.State.PRESSURED) workloadAssessment.state else WorkloadAssessment.State.UNKNOWN,
            groups = if (groupState == null || groupState == WorkloadAssessment.State.PRESSURED) workloadAssessment.groups
                else workloadAssessment.groups + ("shared" to WorkloadAssessment.State.UNKNOWN),
            reasons = workloadAssessment.reasons.filterNot { it.startsWith("shared force-render:") } +
                "shared force-render: post-command pacing unverified")
        build(now, reason = if (returned) "Force-render setter returned; effect still unverified"
            else "Force-render setter failed; shared recovery held")
        return true
    }

    /** A late capture-health publication must not overwrite a replacement session. */
    @Synchronized fun whileActive(action: () -> Unit): Boolean {
        if (retired) return false
        action()
        return true
    }

    /** OS low-memory signal controls optional preview only. Unknown/stale data
     * cannot clear a previous pressure latch. No CPU/GPU or game FPS is inferred. */
    @Synchronized fun observeMemory(now: Long, low: Boolean?): Plan {
        require(now >= 0)
        val previousAt = memoryAtMs
        if (previousAt != null && now < previousAt) return prior
        if (previousAt == now) {
            if (memoryAtTimeConflicted || memoryLow != low) {
                // Preserve actual pressure while making conflicting clear or
                // unavailable readings unusable for recovery at this tick.
                if (low == true || memoryLow == true) memoryLimited = true
                memoryAtTimeConflicted = true
                memoryLow = null
                memoryClearSince = null
                localQualification.reset()
                return updateThermal(now, thermal)
            }
            return prior
        }
        memoryAtTimeConflicted = false
        if (previousAt != null && now - previousAt > 15_000) memoryClearSince = null
        memoryLow = low
        memoryAtMs = now
        when (low) {
            true -> { memoryLimited = true; memoryClearSince = null }
            null -> memoryClearSince = null
            false -> if (memoryLimited) {
                val clearSince = memoryClearSince ?: now.also { memoryClearSince = it }
                if (now - clearSince >= 60_000) { memoryLimited = false; memoryClearSince = null }
            }
        }
        return updateThermal(now, thermal)
    }

    /** Preview and group recovery cannot override present or unknown thermal risk. */
    @Synchronized fun updateThermal(now: Long, input: ThermalInput): Plan {
        require(now >= 0)
        if (thermalUpdateAtMs?.let { now < it } == true) return prior
        thermalUpdateAtMs = now
        thermal = input
        if (input.headroom?.let { it.isFinite() && it >= 0f } == true) sawHeadroom = true
        val sample = freshThermalHeadroom(now, input.headroom, input.headroomAtMs)
        val sampleAt = input.headroomAtMs
        if (sample != null && sampleAt != null && (headroomHistory.peekLast()?.first ?: -1L) < sampleAt) {
            headroomHistory.addLast(sampleAt to sample)
            while (headroomHistory.size > 6) headroomHistory.removeFirst()
        }
        val target = RefreshRatePolicy.effectivePreviewCap(maxPreviewFps,
            minOf(input.previewFps.coerceIn(1, maxPreviewFps),
                if (memoryLimited || audioProtection.limited) 30 else maxPreviewFps,
                previewCpuPressure.previewCap()))
        val increasing = target > prior.previewFps
        val clear = thermalRisk(now) == Risk.CLEAR
        val cooldownReady = lastPreviewRecoveryMs?.let { age(now, it)?.let { a -> a >= 120_000 } == true } ?: true
        // In idle there is no stream audio to observe. Once a workload has
        // been sampled, however, restoring preview must not race missing audio.
        val audioUnavailableInSession = groupsAtMs != null && !audioClear(now)
        val sharedForceRenderUncertain = latestGroups?.any { it.id == "shared" } == true &&
            (!forceRenderClear("shared") || !fpsOutputEffect.clearForRecovery("shared", now))
        val blocked = increasing && (!memoryClear(now) || powerSaveBlocksRecovery(now) || audioProtection.limited || audioUnavailableInSession || sharedForceRenderUncertain || !clear || !cooldownReady)
        val preview = when {
            blocked -> prior.previewFps
            increasing -> minOf(target, prior.previewFps + 15).also { lastPreviewRecoveryMs = now }
            else -> target
        }
        return build(now, preview = preview,
            rejected = if (blocked) listOf("preview recovery: memory, audio, thermal, shared render evidence or cooldown not clear") else emptyList(),
            reason = "Thermal and preview policy arbitration")
    }

    /** Per-group pressure is local; a single slow destination does not cap siblings. */
    @Synchronized fun updateGroups(now: Long, inputs: List<GroupInput>, captureOk: Boolean?): Plan {
        require(now >= 0 && inputs.map { it.id }.distinct().size == inputs.size)
        if (groupsAtMs?.let { now < it } == true) return prior
        if (groupsAtMs == now) {
            if (sameTimeGroupConflict) return prior
            if (captureOk != captureHealthy || inputs != latestGroups) {
                invalidateSameTimeWorkload(now)
                return build(maxOf(now, prior.atMs), reason = "Conflicting same-time group observations; recovery held")
            }
            return prior // exact duplicate must not advance recovery timers
        }
        sameTimeGroupConflict = false
        val currentIds = inputs.mapTo(mutableSetOf()) { it.id }
        fpsRecoveryTrials.keys.retainAll(currentIds)
        fpsRollbackStreaks.keys.retainAll(currentIds)
        bitrateRecoveryTrials.keys.retainAll(currentIds)
        observedEncodedGroups.retainAll(currentIds)
        // A fresh, continuous in-band codec window is consistency evidence,
        // not causal proof or receiver playback. Missing/sparse output remains
        // inconclusive until timeout, then the owner re-applies the lower cap.
        val effects = fpsOutputEffect.snapshot()
        fpsRecoveryTrials.entries.removeAll { (id, trial) ->
            val verified = effects[id]?.let { effect -> effect.targetFps == trial.targetFps &&
                effect.appliedAtMs >= trial.appliedAtMs && effect.state == FpsOutputEffect.State.OUTPUT_WITHIN_BAND &&
                effect.outputAtMs?.let { at -> age(now, at)?.let { it <= 5_000 } == true } == true } == true
            if (verified) fpsRollbackStreaks.remove(id)
            verified
        }
        val removed = latestGroups.orEmpty().map { it.id }.filter { it !in currentIds }
        // IDs may be reused by a newly constructed output. A pending command
        // from before its disappearance must never become actionable again.
        // Losing an executed setter's owner also makes its target uncertain;
        // late output cannot be attributed to that old command or a new codec.
        removed.forEach { id ->
            issue(id, now, null, 0, shared = id == "shared", manual = false)
            if (id in prior.executedBitrates || id in uncertainBitrateGroups) {
                rollbackAddedBitrateUncertainty.remove(id)
                uncertainBitrateGroups.add(id)
            }
            // The old command can no longer acquire attributable output. Keep
            // its target uncertain, but discard its effect accumulator so it
            // cannot deadlock a separately safety-gated manual resubmission.
            bitrateOutputEffect.failed(id)
            bitrateRecoveryTrials.remove(id)
            fpsRollbackStreaks.remove(id)
            observedEncodedGroups.remove(id)
            independentNetworkObservations.remove(id)
            independentNetworkAtMs.remove(id)
            independentNetworkConflicts.remove(id)
            independentRawObservations.remove(id)
            independentPolicies.remove(id)
        }
        if (removed.isNotEmpty()) localQualification.reset()
        captureHealthy = captureOk
        latestGroups = inputs.toList()
        prior = prior.copy(observedCodecOutput = prior.observedCodecOutput.filterKeys { it in currentIds },
            executedBitrates = prior.executedBitrates.filterKeys { it !in removed },
            bitrateRestores = prior.bitrateRestores.filterKeys { it !in removed },
            workloadRestores = prior.workloadRestores.filterKeys { it !in removed })
        groupsAtMs = now
        val rejected = mutableListOf<String>()
        groupRecoveryMs.keys.retainAll(inputs.map { it.id }.toSet())
        val thermalClear = thermalRisk(now) == Risk.CLEAR
        val groups = inputs.associate { input ->
            val old = prior.groups[input.id]
            val requested = input.requestedFps.coerceIn(1, 120)
            val recommended = input.proposedFps.coerceIn(1, requested)
            val slots = input.proposedSlots.coerceIn(1, 2)
            val blockRecovery = !memoryClear(now) || powerSaveBlocksRecovery(now) || !audioClear(now) || !forceRenderClear(input.id) || !bitrateOutputEffect.clearForRecovery(input.id, now) || !thermalClear || isTransactionInFlight(input.id, now) || input.backpressured || !groupEvidenceClear(input, now) || captureOk != true ||
                (if (input.sharesNetworkEncoder) effectiveNetwork(now) else independentNetworkRisk(now, input.id)) != Risk.CLEAR
            val increasing = old != null && recommended > old.commandedFps
            val streak = fpsRollbackStreaks[input.id] ?: 0
            val requiredCooldownMs = when {
                streak <= 1 -> 120_000L
                streak == 2 -> 240_000L
                else -> Long.MAX_VALUE
            }
            val cooldownReady = streak < 3 && (groupRecoveryMs[input.id]?.let { age(now, it)?.let { a -> a >= requiredCooldownMs } == true } ?: true)
            val fps = when {
                increasing && (blockRecovery || !cooldownReady) -> {
                    rejected += "${input.id}: FPS recovery held by pressure, unknown evidence or cooldown"
                    old!!.commandedFps.coerceAtMost(requested)
                }
                increasing -> minOf(recommended, old!!.commandedFps + 15).also { groupRecoveryMs[input.id] = now }
                else -> recommended
            }
            val limitedSlots = if (old != null && slots > old.commandedSlots && blockRecovery) {
                rejected += "${input.id}: render queue recovery held by pressure"
                old.commandedSlots
            } else slots
            val ceiling = uncertainWorkload[input.id]
            val trial = fpsRecoveryTrials[input.id]
            val rollback = trial != null && age(now, trial.appliedAtMs)?.let { it >= fpsRecoveryTimeoutMs } == true
            val capped = ceiling?.let { minOf(fps, it.fps) } ?: fps
            val safeFps = if (rollback) minOf(capped, checkNotNull(trial).previousFps) else capped
            val safeSlots = ceiling?.let { minOf(limitedSlots, it.slots) } ?: limitedSlots
            if (ceiling != null) rejected += "${input.id}: partial pacing application; reapply a conservative setting before recovery"
            if (rollback) rejected += "${input.id}: FPS increase unverified; rollback to prior pacing ceiling"
            input.id to GroupPlan(requested, recommended, safeFps, slots, safeSlots,
                if (rollback) "FPS increase unverified; rollback to prior pacing ceiling"
                else if (ceiling != null) "Partial owner application; conservative reapplication required"
                else if (fps != recommended || limitedSlots != slots) "Recovery held by coordination" else "Existing safety policy recommendation accepted")
        }
        return build(now, groups = groups, rejected = rejected, reason = "Encoder and rendering workload arbitration")
    }

    /** One shared-encoder network observation and decision under this session's lock.
     * Socket bytes are delivery evidence, not spare capacity or receiver playback. */
    @Synchronized fun evaluateNetwork(sample: SustainableAbrPolicy.Sample, quality: String, fps: Int,
        automatic: Boolean, health: SharedNetworkHealth.Assessment): NetworkEvaluation {
        val now = sample.nowMs
        require(now >= 0)
        if (networkAtMs?.let { now < it } == true)
            return NetworkEvaluation(prior.copy(bitrate = prior.bitrate?.copy(commandedBps = null,
                commandId = null, result = "REJECTED", reason = "Out-of-order network sample")), "Out-of-order network sample")
        val observation = SharedRawObservation(sample, quality, fps, automatic, health)
        if (networkAtMs == now) {
            if (!networkAtTimeConflicted && sharedRawObservation != observation) invalidateSameTimeNetwork(now)
            val reason = if (networkAtTimeConflicted) "Conflicting same-time network observations" else "Duplicate network sample"
            return NetworkEvaluation(prior.copy(bitrate = prior.bitrate?.copy(commandedBps = null,
                commandId = null, result = "REJECTED", reason = reason)), reason)
        }
        sharedRawObservation = observation
        // A shared setter affects every remaining destination. Isolated or
        // unknown peer pressure must not borrow a healthy sibling's quality.
        // Rebaseline after membership changes and do not carry a mixed streak
        // into a later all-peers-pressured window.
        if (sharedNetworkMembers != health.memberSlots || sharedNetworkGenerations != health.memberGenerations)
            bitratePolicy.resetEvidence()
        sharedNetworkMembers = health.memberSlots
        sharedNetworkGenerations = health.memberGenerations
        val mixedPressure = sample.queuePressure && !health.allFreshQueuePressure
        val decision = if (automatic && automaticWorkload && "shared" !in uncertainBitrateGroups && !mixedPressure)
            bitratePolicy.update(sample, quality, fps)
            else { bitratePolicy.resetEvidence(); SustainableAbrPolicy.Decision.Hold }
        val action = when (decision) {
            is SustainableAbrPolicy.Decision.StepDown -> BitrateAction.DOWN
            is SustainableAbrPolicy.Decision.StepUp -> BitrateAction.UP
            SustainableAbrPolicy.Decision.Hold -> BitrateAction.HOLD
        }
        val target = when (decision) {
            is SustainableAbrPolicy.Decision.StepDown -> decision.targetBps
            is SustainableAbrPolicy.Decision.StepUp -> decision.targetBps
            SustainableAbrPolicy.Decision.Hold -> null
        }
        val reason = when (decision) {
            is SustainableAbrPolicy.Decision.StepDown -> decision.reason
            is SustainableAbrPolicy.Decision.StepUp -> decision.reason
            SustainableAbrPolicy.Decision.Hold -> when {
                "shared" in uncertainBitrateGroups -> "Codec target unknown after a failed command; automatic changes held"
                mixedPressure -> "Only some shared destinations have fresh queue pressure; common encoder target held"
                else -> "No bitrate adjustment proposed"
            }
        }
        return NetworkEvaluation(updateNetwork(now, NetworkInput(sample.signalValid, action,
            sample.requestedBps, sample.appliedBps, target, reason, health.pressured || health.freshQueuePressure, health.healthy,
            health.limitingSlots, health.unknownSlots)), reason)
    }

    /** Revalidate actual current transport identity before a shared manual
     * increase. Socket progress is only local evidence, never capacity. */
    @Synchronized fun sharedTransportClearForIncrease(now: Long, current: SharedNetworkHealth.Assessment): Boolean =
        !retired && effectiveNetwork(now) == Risk.CLEAR && current.healthy && !current.freshQueuePressure &&
            current.memberSlots.isNotEmpty() && current.memberSlots == sharedNetworkMembers &&
            current.memberGenerations == sharedNetworkGenerations &&
            current.memberGenerations.values.all { it != null } &&
            current.slowestWriteBps?.let { it.isFinite() && it > 0.0 } == true

    private fun unverifiedBitrateIncreaseTrial(group: String, now: Long, appliedBps: Int): BitrateRecoveryTrial? {
        val trial = bitrateRecoveryTrials[group] ?: return null
        if (appliedBps <= trial.previousBps || group !in observedEncodedGroups) return null
        val effect = bitrateOutputEffect.snapshot()[group]
        if (effect != null && effect.commandId == trial.commandId &&
            effect.state == BitrateOutputEffect.State.OUTPUT_CONSISTENT) {
            bitrateRecoveryTrials.remove(group)
            return null
        }
        val contradicted = effect != null && effect.commandId == trial.commandId &&
            effect.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET
        val expired = age(now, trial.submittedAtMs)?.let { it >= bitrateRecoveryTimeoutMs } == true
        return if (contradicted || expired) trial else null
    }

    /** Network proposals apply only to the shared encoder. Upward changes require
     * both the existing ABR hysteresis and clear thermal/capture/group conditions. */
    @Synchronized fun updateNetwork(now: Long, input: NetworkInput): Plan {
        require(now >= 0)
        val priorNetworkAt = networkAtMs
        if (priorNetworkAt != null && now < priorNetworkAt) return prior.copy(
            bitrate = prior.bitrate?.copy(commandedBps = null, commandId = null, result = "REJECTED", reason = "Out-of-order network sample"))
        if (priorNetworkAt == now) {
            if (networkAtTimeConflicted || networkInput == input) return prior
            return invalidateSameTimeNetwork(now)
        }
        networkAtTimeConflicted = false
        networkAtMs = now
        networkInput = input
        val pressure = input.action == BitrateAction.DOWN || input.pressure
        if (!input.valid || !input.healthy || pressure || age(now, priorNetworkAt)?.let { it > 15_000 } == true)
            networkHealthySince = null
        if (input.valid && input.healthy && !pressure && networkHealthySince == null) networkHealthySince = now
        val stableHealthy = networkHealthySince?.let { now - it >= 90_000 } == true
        networkRisk = when {
            !input.valid -> Risk.UNKNOWN
            pressure -> Risk.CAUTION
            input.action == BitrateAction.UP && input.healthy || stableHealthy -> Risk.CLEAR
            networkPressureLatched -> Risk.CAUTION
            input.healthy -> Risk.CLEAR
            else -> Risk.UNKNOWN
        }
        if (networkRisk == Risk.CAUTION) networkPressureLatched = true
        if (networkRisk == Risk.CLEAR && (input.action == BitrateAction.UP && input.healthy || stableHealthy)) networkPressureLatched = false
        val rollbackTrial = if (automaticWorkload && "shared" !in uncertainBitrateGroups && input.action != BitrateAction.DOWN)
            unverifiedBitrateIncreaseTrial("shared", now, input.appliedBps)
                ?.takeIf { it.previousBps in 1 until input.appliedBps }
            else null
        val effectiveAction = if (rollbackTrial != null) BitrateAction.DOWN else input.action
        val target = (rollbackTrial?.previousBps ?: input.proposedBps)?.coerceAtMost(input.requestedBps)
        val effectiveReason = if (rollbackTrial != null)
            "Bitrate increase unverified; rollback to prior target"
            else input.reason
        val allowUp = audioClear(now) && forceRenderClear("shared") && bitrateOutputEffect.clearForRecovery("shared", now) && memoryClear(now) && input.healthy && !pressure && networkRisk == Risk.CLEAR && thermalRisk(now) == Risk.CLEAR && captureHealthy == true &&
            age(now, groupsAtMs)?.let { it <= 15_000 } == true && prior.groups.isNotEmpty() &&
            prior.groups.values.none { it.commandedFps < it.requestedFps || it.commandedSlots < 2 } &&
            latestGroups?.none { it.backpressured || !groupEvidenceClear(it, now) } == true
        val invalidProposal = effectiveAction != BitrateAction.HOLD &&
            (target == null || target <= 0 || input.appliedBps <= 0 || input.requestedBps <= 0 ||
                effectiveAction == BitrateAction.DOWN && target >= input.appliedBps ||
                effectiveAction == BitrateAction.UP && target <= input.appliedBps)
        val recoveryBlocked = effectiveAction == BitrateAction.UP && (!input.valid || !allowUp)
        val uncertainBlocked = "shared" in uncertainBitrateGroups && effectiveAction != BitrateAction.HOLD
        val blocked = invalidProposal || recoveryBlocked || uncertainBlocked
        val command = if (!retired && (input.valid || rollbackTrial != null) && !blocked && effectiveAction != BitrateAction.HOLD) target else null
        val commandId = issue("shared", now, command, input.appliedBps, shared = true, manual = false, trialRollback = rollbackTrial != null)
        val bp = BitratePlan(input.requestedBps, target, command, input.appliedBps,
            if (blocked) "REJECTED" else if (command == null) "HOLD" else "PENDING",
            when {
                invalidProposal -> "Bitrate proposal has invalid target or direction"
                uncertainBlocked -> "Codec target is unknown after a failed command; automatic changes held"
                recoveryBlocked -> "Bitrate recovery held by memory, thermal, capture, network or encoder conditions"
                else -> effectiveReason
            }, commandId)
        return build(now, bitrate = bp, rejected = if (blocked) listOf(bp.reason) else emptyList(),
            reason = "Network and device workload arbitration")
    }

    /** A live user toggle invalidates only automatic streaks and proposals.
     * Existing successful-command cooldowns and manual commands remain intact. */
    @Synchronized fun resetAutomaticBitrateEvidence(now: Long) {
        if (retired) return
        bitratePolicy.resetEvidence()
        independentPolicies.values.forEach { it.resetEvidence() }
        val cancelled = pending.filterValues { !it.manual }
        for ((group, command) in cancelled) {
            pending.remove(group)
            if (command.independentAuto) {
                val old = prior.independentBitrates[group]
                if (old?.commandId == command.id) prior = prior.copy(independentBitrates = prior.independentBitrates +
                    (group to old.copy(result = "SUPERSEDED", reason = "Automatic bitrate setting changed")))
            } else {
                val old = prior.bitrate
                if (old?.commandId == command.id) prior = prior.copy(bitrate = old.copy(result = "SUPERSEDED", reason = "Automatic bitrate setting changed"))
            }
        }
        build(maxOf(now, prior.atMs), reason = "Automatic bitrate setting changed; collecting fresh evidence")
    }

    /** One codec group in the independent engine. The owner supplies a single
     * group-level network sample after assessing every active transport; one
     * command changes the shared target for all members of that group. */
    @Synchronized fun evaluateIndependentNetwork(group: String, sample: SustainableAbrPolicy.Sample,
        quality: String, fps: Int, automatic: Boolean, transportProgress: Boolean? = null): Plan {
        require(group.isNotBlank() && sample.nowMs >= 0)
        val raw = IndependentRawObservation(sample, quality, fps, automatic, transportProgress)
        if (retired || independentNetworkAtMs[group]?.let { sample.nowMs <= it } == true) {
            if (!retired && independentNetworkAtMs[group] == sample.nowMs) {
                val previousRaw = independentRawObservations[group]
                conflictIndependentNetwork(group, IndependentNetworkObservation(sample.nowMs, sample.signalValid, sample.queuePressure, transportProgress),
                    rawConflict = previousRaw != null && previousRaw != raw)
            }
            val held = ManualBitratePlan(sample.requestedBps, sample.appliedBps, null,
                "REJECTED", if (retired) "Session retired" else "Stale or conflicting independent network sample")
            return prior.copy(independentBitrates = prior.independentBitrates + (group to held))
        }
        independentNetworkConflicts.remove(group)
        independentRawObservations[group] = raw
        independentNetworkAtMs[group] = sample.nowMs
        independentNetworkObservations[group] = IndependentNetworkObservation(sample.nowMs, sample.signalValid, sample.queuePressure, transportProgress)
        val policy = independentPolicies.getOrPut(group) { SustainableAbrPolicy() }
        val txInFlight = isTransactionInFlight(group, sample.nowMs)
        val decision = if (automatic && automaticWorkload && group !in uncertainBitrateGroups && !txInFlight) policy.update(sample, quality, fps)
            else { policy.resetEvidence(); SustainableAbrPolicy.Decision.Hold }
        val rollbackTrial = if (automatic && automaticWorkload && group !in uncertainBitrateGroups && !txInFlight &&
            decision !is SustainableAbrPolicy.Decision.StepDown)
            unverifiedBitrateIncreaseTrial(group, sample.nowMs, sample.appliedBps)
                ?.takeIf { it.previousBps in 1 until sample.appliedBps }
            else null
        val (target, reason) = when {
            rollbackTrial != null -> rollbackTrial.previousBps to "Bitrate increase unverified; rollback to prior target"
            decision is SustainableAbrPolicy.Decision.StepDown -> decision.targetBps to decision.reason
            decision is SustainableAbrPolicy.Decision.StepUp -> decision.targetBps to decision.reason
            else -> null to when {
                group in uncertainBitrateGroups -> "Codec target unknown after a failed command; automatic changes held"
                txInFlight -> "Media transaction in flight; independent bitrate changes held"
                else -> "No independent bitrate adjustment proposed"
            }
        }
        val currentGroup = prior.groups[group]
        val up = target != null && target > sample.appliedBps
        val clear = audioClear(sample.nowMs) && bitrateOutputEffect.clearForRecovery(group, sample.nowMs) && memoryClear(sample.nowMs) && thermalRisk(sample.nowMs) == Risk.CLEAR &&
            captureHealthy == true && age(sample.nowMs, groupsAtMs)?.let { it <= 15_000 } == true &&
            currentGroup != null && currentGroup.commandedFps >= currentGroup.requestedFps &&
            currentGroup.commandedSlots >= 2 && independentNetworkRisk(sample.nowMs, group) == Risk.CLEAR &&
            latestGroups?.firstOrNull { it.id == group }?.let { !it.backpressured && groupEvidenceClear(it, sample.nowMs) } == true
        val blocked = retired || (!sample.signalValid && rollbackTrial == null) || target != null &&
            (target <= 0 || target > sample.requestedBps || target == sample.appliedBps || up && (!clear || sample.queuePressure))
        val command = target.takeUnless { blocked }
        val id = issue(group, sample.nowMs, command, sample.appliedBps, shared = false, manual = false, independentAuto = true, trialRollback = rollbackTrial != null)
        val detail = ManualBitratePlan(sample.requestedBps, sample.appliedBps, command,
            if (blocked && target != null) "REJECTED" else if (command == null) "HOLD" else "PENDING",
            if (blocked && target != null) "Independent adjustment held by stale or unsafe evidence" else reason, id)
        return build(sample.nowMs, reason = "Independent network and workload arbitration",
            independentBitrates = prior.independentBitrates + (group to detail))
    }

    @Synchronized fun resetIndependentNetwork(group: String, now: Long) {
        independentPolicies[group]?.resetEvidence()
        // An explicit reset invalidates evidence; it must not make two
        // contradictory observations at the same instant clear again.
        val conflictAt = independentNetworkAtMs[group]
        if (group !in independentNetworkConflicts || conflictAt == null || now > conflictAt) {
            independentNetworkAtMs.remove(group)
            independentNetworkConflicts.remove(group)
        }
        independentRawObservations.remove(group)
        val removed = independentNetworkObservations.remove(group) != null
        if (pending[group]?.independentAuto == true) pending.remove(group)
        if (removed && !retired) build(maxOf(now, prior.atMs), reason = "Independent transport evidence reset")
    }

    /** Mixed shared-transport pressure can be displayed without authorizing a codec change. */
    @Synchronized fun observeIndependentTransport(group: String, now: Long, valid: Boolean, pressure: Boolean,
        transportProgress: Boolean? = null) {
        if (retired || now < 0 || independentNetworkAtMs[group]?.let { now < it } == true) return
        val observation = IndependentNetworkObservation(now, valid, pressure, transportProgress)
        if (independentNetworkAtMs[group] == now) {
            conflictIndependentNetwork(group, observation)
            return
        }
        independentNetworkConflicts.remove(group)
        independentRawObservations.remove(group)
        independentNetworkAtMs[group] = now
        independentNetworkObservations[group] = observation
        build(maxOf(now, prior.atMs), reason = "Independent transport observation")
    }

    /** A manual setter resets the same group's automatic cooldown, not its siblings'. */
    @Synchronized fun noteIndependentManualSubmission(group: String, now: Long, target: Int) {
        if (retired) return
        independentPolicies.getOrPut(group) { SustainableAbrPolicy() }.onCommandSubmitted(now, target)
    }

    /** User choices remain ceilings, not permission to increase work through active pressure.
     * Independent groups are evaluated separately; a shared encoder is one command. */
    @Synchronized fun requestManualBitrates(now: Long, requests: List<ManualBitrateRequest>): Plan {
        require(now >= 0 && requests.map { it.groupId }.distinct().size == requests.size)
        val reasons = mutableListOf<String>()
        val freshGroups = age(now, groupsAtMs)?.let { it <= 15_000 } == true
        val decisions = requests.associate { request ->
            val current = request.lastTargetBps?.takeIf { it > 0 }
            val group = prior.groups[request.groupId]
            val groupClear = freshGroups && forceRenderClear(request.groupId) && fpsOutputEffect.clearForRecovery(request.groupId, now) && bitrateOutputEffect.clearForRecovery(request.groupId, now) && group != null && group.commandedFps >= group.requestedFps &&
                group.commandedSlots >= 2 && captureHealthy == true &&
                latestGroups?.firstOrNull { it.id == request.groupId }?.let { !it.backpressured && groupEvidenceClear(it, now) } == true
            val networkClear = if (request.sharesNetworkEncoder) effectiveNetwork(now) == Risk.CLEAR
                else independentNetworkRisk(now, request.groupId) == Risk.CLEAR
            val increase = request.groupId in uncertainBitrateGroups || current != null && request.requestedBps > current
            val blocked = retired || request.requestedBps <= 0 || current == null ||
                (increase && (!audioClear(now) || !memoryClear(now) || thermalRisk(now) != Risk.CLEAR || !networkClear || !groupClear))
            val reason = when {
                retired -> "Session retired"
                request.requestedBps <= 0 || current == null -> "Current bitrate target unavailable"
                blocked && request.groupId in uncertainBitrateGroups -> "Codec target is unknown after a failed command; manual resubmission requires clear safety evidence"
                blocked -> "Manual increase held: audio, memory, thermal, network, capture or encoder evidence is not clear"
                else -> "Manual target accepted; codec output requires verification"
            }
            if (blocked) reasons += reason
            val command = if (blocked) null else request.requestedBps
            val commandId = issue(request.groupId, now, command, current ?: 0, request.sharesNetworkEncoder, manual = true)
            request.groupId to ManualBitratePlan(request.requestedBps, current,
                command, if (blocked) "REJECTED" else "PENDING", reason, commandId)
        }
        return build(now, rejected = reasons, reason = "Manual bitrate arbitration", manualBitrates = decisions)
    }

    @Synchronized fun recordManualBitrateResult(now: Long, groupId: String, command: Int, succeeded: Boolean): Plan {
        val old = prior.manualBitrates[groupId] ?: return prior
        if (old.result != "PENDING" || old.commandedBps != command) return prior
        val updated = old.copy(lastTargetBps = if (succeeded) command else old.lastTargetBps,
            result = if (succeeded) "SETTER_RETURNED_UNVERIFIED" else "FAILED")
        return build(now, reason = if (succeeded) "Manual setter returned; output unverified" else "Manual setter failed",
            manualBitrates = prior.manualBitrates + (groupId to updated))
    }

    @Synchronized fun observeEncodedOutputTick(group: String) {
        if (!retired && group.isNotBlank()) observedEncodedGroups.add(group)
    }

    /** Attach only full post-setter windows to the last submitted group command.
     * Evidence is retained across policy HOLD ticks, and does not prove target
     * readback, causality, or receiver delivery. */
    @Synchronized fun observeEncodedOutput(group: String, window: EncoderOutputEvidence.Window): Plan {
        if (retired || window.startMs < 0 || window.endMs <= window.startMs ||
            window.endMs - window.startMs > 15_000 || window.frames < 0 || window.bytes < 0) return prior
        observedEncodedGroups.add(group)
        val previousWindow = prior.observedCodecOutput[group]
        val currentGroup = latestGroups?.any { it.id == group } == true
        val freshObservation = currentGroup && (previousWindow == null ||
            window.startMs >= previousWindow.endMs && window.endMs > previousWindow.endMs)
        if (freshObservation) prior = prior.copy(observedCodecOutput = prior.observedCodecOutput + (group to window))
        val old = prior.executedBitrates[group]
        val postCommand = old != null && window.startMs > old.submittedAtMs &&
            old.output?.endMs?.let { window.startMs >= it && window.endMs > it } != false
        // A new profile codec has no executed bitrate setter entry, but its
        // post-switch windows still need to feed the same bounded observer.
        if (freshObservation || postCommand) bitrateOutputEffect.observe(group, window)
        if (postCommand) {
            val effect = bitrateOutputEffect.snapshot()[group]
            val trial = bitrateRecoveryTrials[group]
            if (trial != null && effect != null && effect.commandId == trial.commandId &&
                effect.state == BitrateOutputEffect.State.OUTPUT_CONSISTENT) {
                bitrateRecoveryTrials.remove(group)
            }
            prior = prior.copy(executedBitrates = prior.executedBitrates + (group to old!!.copy(output = window)))
        }
        if (!freshObservation && !postCommand) return prior
        return build(maxOf(window.endMs, prior.atMs), reason =
            if (postCommand) "Post-command codec output measured; target and receiver unverified"
            else "Local codec output measured; target and receiver unverified")
    }

    /** Called only after the actuator returns; a successful setter is not codec or receiver readback. */
    @Synchronized fun recordBitrateResult(now: Long, commanded: Int, succeeded: Boolean, applied: Int): Plan {
        val old = prior.bitrate ?: return prior
        if (old.commandedBps != commanded || old.result != "PENDING") return prior
        if (succeeded) bitratePolicy.onCommandSubmitted(now, commanded)
        return build(now, bitrate = old.copy(appliedBps = applied,
            result = if (succeeded) "SETTER_RETURNED_UNVERIFIED" else "FAILED"),
            reason = if (succeeded) "Bitrate setter returned; output unverified" else "Bitrate setter failed")
    }
    /** Detach retired producer threads while preserving the preview safety history. */
    @Synchronized fun nextSession(decisionObserver: (Plan) -> Unit = onDecision,
        automaticWorkload: Boolean = true, workloadObserver: (AdaptiveWorkloadLearning.Sample) -> Unit = onWorkload): AsiCoordinator {
        retire()
        return AsiCoordinator(decisionObserver, maxPreviewFps).also { next ->
            next.onWorkload = workloadObserver
            next.automaticWorkload = automaticWorkload
            next.previewPolicy = previewPolicy.copyHistory()
            next.thermal = thermal
            next.thermalUpdateAtMs = thermalUpdateAtMs
            next.sawHeadroom = sawHeadroom
            next.headroomHistory.addAll(headroomHistory)
            next.lastPreviewRecoveryMs = lastPreviewRecoveryMs
            next.memoryLow = memoryLow
            next.memoryAtMs = memoryAtMs
            next.memoryAtTimeConflicted = memoryAtTimeConflicted
            next.previewCpuPressure = previewCpuPressure.copyHistory()
            next.memoryLimited = memoryLimited
            next.memoryClearSince = memoryClearSince
            next.prior = Plan(previewFps = minOf(prior.previewFps, maxPreviewFps), sessionId = next.sessionId,
                memoryLow = next.memoryLow, memoryAtMs = next.memoryAtMs, memoryPreviewLimited = next.memoryLimited,
                automaticWorkload = automaticWorkload)
        }
    }
    /**
     * Advisory unified-runtime-adaptation view for this session.
     *
     * Composes the unified evidence (thermal/memory/CPU/GPU/streaming/network/audio/preview/
     * multistream/transaction) with the thermal/memory/CPU-GPU ladders and the arbitration
     * policy into ONE structured decision carrying a reason + exact evidence. The decision is
     * ADVISORY: it never mutates live config. Live actuation stays on the [snapshot] →
     * [AsiCoordinator.Plan] → actuator path; the runtime-adaptation view is consumed by the
     * production Smart Auto tick sites alongside it.
     *
     * The evidence pipeline itself never fabricates GPU/battery/thermal-spike measurements;
     * UNKNOWN evidence is never published as healthy.
     */
    @Synchronized fun runtimeAdaptation(nowMs: Long, inputs: RuntimeAdaptationBridge.Inputs): RuntimeAdaptationCoordinator.Decision =
        runtimeBridge.evaluate(nowMs, inputs)

    /**
     * The ONE owned Smart Auto evaluation loop for this session — bounded cadence,
     * session-fenced. Returns the most recent cached decision (≤ the interval) when
     * one exists and the caller's inputs do not require a deeper re-evaluation, or
     * null after [retire]. CALLERS MUST treat null / stale decisions as "no advisory".
     */
    @Synchronized fun smartAuto(nowMs: Long, inputs: RuntimeAdaptationBridge.Inputs, force: Boolean = false): RuntimeAdaptationCoordinator.Decision? =
        smartAutoLoop.evaluate(nowMs, inputs, force)

    /** Honest read of the shared network evidence owned by the ABR path — no second
     * controller, no fabricated capacity. Freshness and staleness are left to the caller. */
    @Synchronized fun currentNetworkEvidence(): NetworkEvidence? {
        val input = networkInput ?: return null
        val at = networkAtMs ?: return null
        val pressure = networkRisk == Risk.CAUTION || input.pressure
        return NetworkEvidence(
            valid = input.valid,
            healthy = networkRisk == Risk.CLEAR,
            pressure = pressure,
            atMs = at
        )
    }
    /** Latest bounded vitals observation (memory/battery/power-save/CPU), fenced to this session. */
    @Synchronized fun vitalsSnapshot(): VitalsObservation? = vitalsObservation

    /** OS low-memory state with its timestamp (null when unmeasured/clear). */
    @Synchronized fun memorySnapshot(): Pair<Boolean?, Long?> = memoryLow to memoryAtMs

    /** Latest per-group transaction evidence (pending or unverified-rollback only; cleared on commit). */
    @Synchronized fun mediaTransactionsSnapshot(): Map<String, MediaTransactionEvidence> = LinkedHashMap(mediaTransactions)

    @Synchronized fun snapshot(): Plan = prior
}
