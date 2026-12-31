package com.jubersaleem.mobilegamingstreamer.capture

import java.util.ArrayDeque

/**
 * Bounded, session-fenced quality-step submission gate (FPS/resolution step-downs).
 *
 * Mission contract (Phase 09 correction — synchronous transaction-terminal discipline):
 *  - begin() validates evidence/fences and arms the machine; it NEVER claims success.
 *  - onSubmission(record) consumes the real [MediaGraphTransaction.Record] returned by the
 *    engine submit path. A synchronously-terminal record is advanced immediately — before any
 *    APPLIED claim — and its evidence is checked. A non-terminal record binds the gate to the
 *    real transaction id and the machine stays in-flight until the terminal event arrives.
 *  - onTerminal() is the ONLY async terminal path; foreign/stale/older-generation records are
 *    ignored and never consumed. Exactly one terminal outcome per transaction, exactly once.
 *  - Every state transition is checked. The gate never records COMMITTED_DOWNSTREAM_VERIFIED
 *    or ROLLED_BACK_VERIFIED unless the engine's actual record proves it: a COMMITTED record
 *    must carry applied readback; a verified rollback must carry restored readback plus a
 *    rollback-locally-restored flag. Transition failures produce an honest FAILED outcome —
 *    never a false success. ROLLBACK_UNVERIFIED is never a success state.
 *  - The gate never fabricates transaction application: the machine is driven only through its
 *    own validated transitions, from its honest current state, with the engine's real record.
 *  - The MediaGraphTransaction remains the authority for applying and rolling back media
 *    configuration; this gate carries the machine, records bounded diagnostics and never
 *    duplicates the rollback mechanism or engine lifecycle.
 *  - The gate releases the machine exactly once per terminal outcome. reset() may only be used
 *    for an UNSTARTED gate (never-submitted); an unresolved live transaction must be resolved
 *    with cancelInFlight().
 *
 * Bounded and allocation-light. No engine access; no I/O.
 */
internal class QualityStepGate(private val recovery: TransactionalQualityRecovery) {

    /**
     * The fence the gate is armed against at [begin] time. The classic shared-root-encoder
     * path has no encoder generation lifecycle: the fence is session + group identity only and
     * [encoderGeneration] is -1 (unmodeled). The dual engine passes a real generation + config key.
     */
    data class Fence(
        val sessionId: Long,
        val groupId: String,
        val encoderGeneration: Long = -1L,
        val configKey: String? = null
    )

    enum class Outcome {
        STARTED,
        APPLIED,
        COMMITTED_DOWNSTREAM_VERIFIED,
        ROLLED_BACK_VERIFIED,
        ROLLBACK_UNVERIFIED,
        REJECTED,
        FAILED,
        CANCELLED
    }

    data class OutcomeRecord(
        val txId: Long,
        val sessionId: Long,
        val groupId: String,
        val candidate: String,
        val action: RuntimeAdaptationCoordinator.Action,
        val outcome: Outcome,
        val reason: String,
        val appliedLocally: Boolean,
        val downstreamVerified: Boolean,
        val receiverVerified: Boolean,
        val atMs: Long
    ) {
        init {
            // Honesty guard: receiver verification is never claimed by this gate.
            require(receiverVerified == false) { "receiver playback verification is never claimable by the gate" }
        }
    }

    sealed class BeginOutcome {
        data class Started(val candidate: FpsStepDownCandidate, val candidateTxId: Long = -1L) : BeginOutcome()
        data class Refused(val reason: String) : BeginOutcome()
    }

    companion object {
        const val MAX_HISTORY = 16
    }

    private var pendingFence: Fence? = null

    /** The real transaction id bound to the armed gate (or -1). */
    var lastTxId: Long = -1L; private set

    /** The recovery-machine state honestly reached at the latest terminal advance (or null). */
    var lastMachineTerminalState: String? = null
        private set

    private val history = ArrayDeque<OutcomeRecord>()

    /** Every recorded outcome in bounded history (oldest first, at most MAX_HISTORY). */
    fun outcomes(): List<OutcomeRecord> = history.toList()

    fun lastOutcome(): OutcomeRecord? = history.lastOrNull()

    fun isInFlight(): Boolean = pendingFence != null || recovery.isInFlight()

    fun currentState(): TransactionalQualityRecovery.State = recovery.currentState()

    fun pendingTxId(): Long = lastTxId

    /**
     * Validate + arm the quality step. Returns [BeginOutcome.Started] only; never claims applied.
     *
     * @param snapshot evidence for this session — null is accepted only for fenced dual-engine
     *   paths, which pass [fence] for identity fencing instead. A stale fence session is refused.
     * @param fence the identity fence this step is armed against (session/group/generation/key).
     */
    fun begin(
        snapshot: RuntimePerformanceEvidence.Snapshot?,
        candidate: FpsStepDownCandidate,
        action: RuntimeAdaptationCoordinator.Action,
        nowMs: Long,
        fence: Fence? = null
    ): BeginOutcome {
        val resolvedFence = fence ?: Fence(snapshot?.sessionId ?: -1L, "shared")
        if (pendingFence != null || recovery.isInFlight()) {
            return BeginOutcome.Refused("quality step already in flight")
        }
        if (resolvedFence.sessionId <= 0L) return BeginOutcome.Refused("invalid fence session identity")
        if (resolvedFence.groupId.isBlank()) return BeginOutcome.Refused("invalid fence group identity")
        if (resolvedFence.sessionId != (snapshot?.sessionId ?: resolvedFence.sessionId)) return BeginOutcome.Refused("fence session mismatch")
        if (snapshot != null) {
            if (snapshot.sessionStale) return BeginOutcome.Refused("evidence fenced to a different session")
            val verdict = recovery.begin(
                TransactionalQualityRecovery.Candidate(
                    candidate.quality + "@" + candidate.fps,
                    TransactionalQualityRecovery.Direction.STEP_DOWN,
                    "fps_step_down",
                    action
                ), snapshot, nowMs)
            if (!verdict.ok) return BeginOutcome.Refused(verdict.reason)
        } else {
            val verdict = recovery.beginFenced(
                TransactionalQualityRecovery.Candidate(
                    candidate.quality + "@" + candidate.fps,
                    TransactionalQualityRecovery.Direction.STEP_DOWN,
                    "fps_step_down",
                    action
                ), nowMs)
            if (!verdict.ok) return BeginOutcome.Refused(verdict.reason)
        }
        // Arm the machine to PREPARING: validation is consumed, the engine must now submit.
        val prepared = recovery.prepare(nowMs)
        if (!prepared.ok) {
            recovery.cancel("prepare failed: ${prepared.reason}")
            return BeginOutcome.Refused(prepared.reason)
        }
        pendingFence = resolvedFence
        record(OutcomeRecord(
            txId = -1L, sessionId = resolvedFence.sessionId, groupId = resolvedFence.groupId,
            candidate = candidate.quality + "@" + candidate.fps, action = action,
            outcome = Outcome.STARTED, reason = "armed",
            appliedLocally = false, downstreamVerified = false, receiverVerified = false, atMs = nowMs))
        return BeginOutcome.Started(candidate)
    }

    /** Compatibility: bind the armed gate to a real transaction id and mark APPLIED locally. */
    fun markApplied(txId: Long, nowMs: Long) {
        if (txId < 0L || pendingFence == null) return
        lastTxId = txId
        recovery.markApplied(nowMs, txId)
    }

    /**
     * Consume the real transaction record the engine returned from the step-down submit path.
     * A synchronously-terminal record is advanced immediately, before any applied claim — the
     * terminal classification is derived from the engine's actual record, not from the machine.
     * A non-terminal record binds the id and keeps the gate in-flight until the terminal event.
     */
    fun onSubmission(record: MediaGraphTransaction.Record, nowMs: Long, liveFence: Fence? = null): OutcomeRecord? {
        val fence = pendingFence ?: return null
        if (record.transactionId <= 0L) return null
        if (lastTxId >= 0L && record.transactionId != lastTxId) return null // foreign record — never consumed
        lastTxId = record.transactionId
        if (record.isTerminal) {
            return classifyTerminal(
                txId = record.transactionId,
                state = record.state,
                nowMs = nowMs,
                liveFence = liveFence,
                syncEvidence = SyncEvidence(record.appliedReadback, record.restoredReadback, record.rollbackLocallyRestored),
                syncReason = record.reason
            )
        }
        // Non-terminal record (e.g. SWITCHED_AWAITING_DOWNSTREAM — switch + local readback
        // succeeded): the gate is bound and stays in-flight. APPLIED means local readback
        // only; downstream verification still has to arrive.
        val submitted = recovery.markApplied(nowMs, record.transactionId)
        if (!submitted.ok) {
            // The machine refused APPLIED: the engine's non-terminal record could not be
            // honestly reflected (e.g. it arrived for an unknown tx). Resolve and never claim it.
            recovery.cancel("submission could not bind: ${submitted.reason}")
            val doomed = OutcomeRecord(
                txId = record.transactionId, sessionId = fence.sessionId, groupId = fence.groupId,
                candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
                outcome = Outcome.FAILED, reason = "submission could not bind: ${submitted.reason}",
                appliedLocally = false, downstreamVerified = false, receiverVerified = false, atMs = nowMs)
            record(doomed)
            pendingFence = null
            lastTxId = -1L
            lastMachineTerminalState = "CANCELLED"
            recovery.reset()
            return doomed
        }
        val applied = OutcomeRecord(
            txId = record.transactionId, sessionId = fence.sessionId, groupId = fence.groupId,
            candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
            outcome = Outcome.APPLIED, reason = "switch + local readback; awaiting downstream verification",
            appliedLocally = true, downstreamVerified = false, receiverVerified = false, atMs = nowMs)
        record(applied)
        return applied
    }

    /**
     * The ONLY async terminal path. The engine's terminal verdict is the authority — the gate
     * never fabricates verification evidence it was not given; commitment is still gated on
     * the recovery machine actually reaching the committed/rolled-back state. Foreign/stale/
     * older-generation records are ignored and never consumed.
     *
     * @return the terminal outcome record, or null when the record is not the armed one.
     */
    fun onTerminal(txId: Long, state: String, nowMs: Long, liveFence: Fence? = null): OutcomeRecord? {
        if (pendingFence == null) return null
        if (txId <= 0L || txId != lastTxId) return null
        val recordState = when (state) {
            "COMMITTED_DOWNSTREAM_VERIFIED" -> MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED
            "ROLLED_BACK_VERIFIED" -> MediaGraphTransaction.State.ROLLED_BACK_VERIFIED
            "ROLLBACK_UNVERIFIED" -> MediaGraphTransaction.State.ROLLBACK_UNVERIFIED
            "ABORTED_PREPARE_FAILED" -> MediaGraphTransaction.State.ABORTED_PREPARE_FAILED
            "REJECTED_CONSTRAINTS" -> MediaGraphTransaction.State.REJECTED_CONSTRAINTS
            "REJECTED_UNSUPPORTED" -> MediaGraphTransaction.State.REJECTED_UNSUPPORTED
            "SUPERSEDED_OR_EXPIRED" -> MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED
            else -> MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED // unknown → expired, never a success
        }
        return classifyTerminal(
            txId = txId,
            state = recordState,
            nowMs = nowMs,
            liveFence = liveFence,
            syncEvidence = null,
            syncReason = null
        )
    }

    /**
     * Session retirement / cancellation: resolve the armed gate explicitly. Records a CANCELLED
     * outcome and clears the gate exactly once. Never erases a gate armed for an unsubmitted step.
     * Returns the recorded outcome record.
     */
    fun cancelInFlight(reason: String, nowMs: Long = 0L): OutcomeRecord? {
        val fence = pendingFence ?: return null
        val at = if (nowMs >= 0L) nowMs else 0L
        recovery.cancel(reason)
        val outcome = OutcomeRecord(
            txId = lastTxId, sessionId = fence.sessionId, groupId = fence.groupId,
            candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
            outcome = Outcome.CANCELLED, reason = reason,
            appliedLocally = false, downstreamVerified = false, receiverVerified = false, atMs = at)
        record(outcome)
        pendingFence = null
        lastTxId = -1L
        lastMachineTerminalState = "CANCELLED"
        recovery.reset()
        return outcome
    }

    /**
     * Reset the gate ONLY when it was armed but never submitted (no transactions in flight) —
     * i.e. the caller abandoned the submission before the engine was called. A gate with a
     * live transaction — or one whose submission record is still pending — must not be reset.
     * Returns true when the gate was actually reset (false = refused).
     */
    fun reset(): Boolean {
        if (pendingFence != null) {
            if (lastTxId >= 0L) return false // unresolved live transaction: caller must cancelInFlight
            // never submitted: abandon cleanly
            pendingFence = null
            lastTxId = -1L
            recovery.reset()
            return true
        }
        return true
    }

    fun lastReason(): String = recovery.reason()

    // ---- internal ----

    /** The evidence bundle a synchronously-terminal record carries. */
    private data class SyncEvidence(
        val appliedReadback: MediaGraphTransaction.Spec?,
        val restoredReadback: MediaGraphTransaction.Spec?,
        val rollbackLocallyRestored: Boolean
    )

    /**
     * The one terminal classification path — drives the recovery machine honestly and
     * records exactly one outcome per transaction, exactly once.
     */
    private fun classifyTerminal(
        txId: Long,
        state: MediaGraphTransaction.State,
        nowMs: Long,
        liveFence: Fence?,
        syncEvidence: SyncEvidence?,
        syncReason: String?
    ): OutcomeRecord? {
        val fence = pendingFence ?: return null
        if (txId != lastTxId) return null

        // Generation / session / group check: only the armed fence may advance.
        if (fence.encoderGeneration >= 0L) {
            if (liveFence == null) return null // unverifiable: caller owns retirement
            if (liveFence.sessionId != fence.sessionId ||
                liveFence.groupId != fence.groupId ||
                liveFence.encoderGeneration != fence.encoderGeneration ||
                (fence.configKey != null && liveFence.configKey != fence.configKey)) {
                // owner generation changed — explicit terminal handling, exactly once
                recovery.cancel("owner generation changed")
                val outcome = OutcomeRecord(
                    txId = txId, sessionId = fence.sessionId, groupId = fence.groupId,
                    candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
                    outcome = Outcome.CANCELLED, reason = "owner generation changed",
                    appliedLocally = false, downstreamVerified = false, receiverVerified = false, atMs = nowMs)
                record(outcome)
                pendingFence = null
                lastTxId = -1L
                lastMachineTerminalState = "CANCELLED"
                recovery.reset()
                return outcome
            }
        }

        val isCommitted = state == MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED
        val isVerifiedRollback = state == MediaGraphTransaction.State.ROLLED_BACK_VERIFIED
        val isUnverifiedRollback = state == MediaGraphTransaction.State.ROLLBACK_UNVERIFIED
        val isRejected = state == MediaGraphTransaction.State.REJECTED_CONSTRAINTS || state == MediaGraphTransaction.State.REJECTED_UNSUPPORTED
        val isCancelled = state == MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED
        val isPrepareFailure = state == MediaGraphTransaction.State.ABORTED_PREPARE_FAILED

        // ---- evidence check: never claim success from a record whose evidence is missing ----
        if (syncEvidence != null) {
            if (isCommitted && syncEvidence.appliedReadback == null) {
                // A COMMITTED record with no applied readback is incoherent — never a success.
                return failTerminal(txId, fence, "committed record lacks applied readback evidence", nowMs)
            }
            if (isVerifiedRollback && (syncEvidence.restoredReadback == null || !syncEvidence.rollbackLocallyRestored)) {
                // A verified rollback must prove restoration through readback — never claim it.
                return failTerminal(txId, fence, "verified rollback record lacks restoration evidence", nowMs)
            }
        }

        // ---- drive the recovery machine from its honest current state ----
        var machineOk = true
        var appliedLocally = false
        var downstreamVerified = false

        when {
            isCommitted -> {
                // COMMITTED: drive PREPARING → APPLIED → VERIFYING → COMMITTED (or finish only
                // the remaining transitions when already APPLIED/VERIFYING on the async path).
                // Every transition is checked; any failure is an honest FAILED, never success.
                val machine = recovery.currentState()
                val applied = when {
                    machine == TransactionalQualityRecovery.State.VALIDATING ||
                        machine == TransactionalQualityRecovery.State.PREPARING ->
                        recovery.markApplied(nowMs, txId)
                    machine == TransactionalQualityRecovery.State.APPLIED ||
                        machine == TransactionalQualityRecovery.State.VERIFYING ->
                        TransactionalQualityRecovery.Verdict(machine, true, "already applied")
                    else -> TransactionalQualityRecovery.Verdict(machine, false, "not in a committable state")
                }
                if (applied.ok) {
                    val verifying = recovery.markVerifying(nowMs)
                    machineOk = verifying.ok && recovery.commit(nowMs).ok
                    appliedLocally = true
                    downstreamVerified = machineOk
                } else {
                    machineOk = false
                    appliedLocally = false
                    downstreamVerified = false
                }
                lastMachineTerminalState = if (machineOk) recovery.currentState().name else null
                if (!machineOk) {
                    // Honest resolution: cancel the machine and never claim commitment.
                    recovery.cancel("commit could not complete: machine in ${recovery.currentState()}")
                    lastMachineTerminalState = "CANCELLED"
                }
            }
            isVerifiedRollback -> {
                // ROLLED_BACK_VERIFIED: machine must reach ROLLED_BACK to be claimable success.
                // Rollback is legal from APPLIED (skip the verifying step — verification never
                // completed for this transaction); never invent application the record denies.
                val machine = recovery.currentState()
                val applied = when {
                    machine == TransactionalQualityRecovery.State.VALIDATING ||
                        machine == TransactionalQualityRecovery.State.PREPARING ->
                        recovery.markApplied(nowMs, txId)
                    machine == TransactionalQualityRecovery.State.APPLIED ||
                        machine == TransactionalQualityRecovery.State.VERIFYING ->
                        TransactionalQualityRecovery.Verdict(machine, true, "already applied")
                    else -> TransactionalQualityRecovery.Verdict(machine, false, "not in a rollback-eligible state")
                }
                if (applied.ok) {
                    val rolledBack = recovery.rollback(nowMs, "verified rollback")
                    machineOk = rolledBack.ok
                    appliedLocally = machineOk
                    downstreamVerified = machineOk
                } else {
                    machineOk = false
                    appliedLocally = false
                    downstreamVerified = false
                }
                lastMachineTerminalState = if (machineOk) recovery.currentState().name else null
                if (!machineOk) {
                    recovery.cancel("rollback could not complete: machine in ${recovery.currentState()}")
                    lastMachineTerminalState = "CANCELLED"
                }
            }
            isUnverifiedRollback -> {
                // Unverified rollback: never a success. Only attempt the machine's rollback when
                // it is genuinely in APPLIED/VERIFYING; otherwise cancel honestly (the machine
                // never applied).
                val machine = recovery.currentState()
                if (machine == TransactionalQualityRecovery.State.APPLIED || machine == TransactionalQualityRecovery.State.VERIFYING) {
                    val rolledBack = recovery.rollback(nowMs, "rollback unverified")
                    machineOk = rolledBack.ok
                    lastMachineTerminalState = if (rolledBack.ok) "ROLLED_BACK" else "CANCELLED"
                } else {
                    recovery.cancel("rollback unverified (never applied)")
                    machineOk = true // not a success either way; machine honestly cancelled
                    lastMachineTerminalState = "CANCELLED"
                }
                appliedLocally = false
                downstreamVerified = false
            }
            isRejected -> {
                recovery.cancel("engine rejected the quality step")
                lastMachineTerminalState = "CANCELLED"
            }
            isCancelled -> {
                recovery.cancel("superseded or expired")
                lastMachineTerminalState = "CANCELLED"
            }
            isPrepareFailure -> {
                recovery.cancel("candidate preparation failed")
                lastMachineTerminalState = "CANCELLED"
            }
            else -> {
                // Unknown terminal state: never a success — cancel and record FAILED.
                recovery.cancel("unknown terminal state: ${state.name}")
                lastMachineTerminalState = "CANCELLED"
                machineOk = false
            }
        }

        // ---- classify the outcome from the machine's actual result ----
        val outcomeEnum = when {
            isCommitted && machineOk -> Outcome.COMMITTED_DOWNSTREAM_VERIFIED
            isVerifiedRollback && machineOk -> Outcome.ROLLED_BACK_VERIFIED
            isUnverifiedRollback -> Outcome.ROLLBACK_UNVERIFIED
            isRejected -> Outcome.REJECTED
            isCancelled -> Outcome.CANCELLED
            isPrepareFailure -> Outcome.FAILED
            else -> Outcome.FAILED
        }
        val reason = syncReason?.takeIf { it.isNotBlank() } ?: defaultReason(outcomeEnum)
        return resultOutcome(
            txId = txId, sessionOf = fence.sessionId, groupId = fence.groupId, nowMs = nowMs,
            outcome = outcomeEnum,
            reason = reason,
            appliedLocally = appliedLocally,
            downstreamVerified = downstreamVerified,
            atMs = nowMs)
    }

    private fun failTerminal(txId: Long, fence: Fence, reason: String, nowMs: Long): OutcomeRecord {
        recovery.cancel(reason)
        lastMachineTerminalState = "CANCELLED"
        return resultOutcome(
            txId = txId, sessionOf = fence.sessionId, groupId = fence.groupId, nowMs = nowMs,
            outcome = Outcome.FAILED, reason = reason,
            appliedLocally = false, downstreamVerified = false, atMs = nowMs)
    }

    private fun defaultReason(outcome: Outcome): String = when (outcome) {
        Outcome.COMMITTED_DOWNSTREAM_VERIFIED -> "local codec + destination lineage verified; receiver playback remains unverified"
        Outcome.ROLLED_BACK_VERIFIED -> "verified rollback (restored configuration read back locally; receiver playback remains unverified)"
        Outcome.ROLLBACK_UNVERIFIED -> "rollback unverified — downstream restoration not proven"
        Outcome.REJECTED -> "engine rejected the quality step"
        Outcome.FAILED -> "step failed"
        Outcome.CANCELLED -> "cancelled"
        Outcome.STARTED -> "armed"
        Outcome.APPLIED -> "applied"
    }

    private fun resultOutcome(
        txId: Long, sessionOf: Long, groupId: String, nowMs: Long,
        outcome: Outcome, reason: String,
        appliedLocally: Boolean, downstreamVerified: Boolean, atMs: Long
    ): OutcomeRecord {
        val result = OutcomeRecord(
            txId = txId, sessionId = sessionOf, groupId = groupId,
            candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
            outcome = outcome,
            reason = reason,
            appliedLocally = appliedLocally,
            downstreamVerified = downstreamVerified,
            receiverVerified = false,
            atMs = atMs)
        record(result)
        pendingFence = null
        lastTxId = -1L
        recovery.reset()
        return result
    }

    private fun pendingCandidateKey(): String = recovery.candidate()?.let { it.targetKey + " (" + it.cause + ")" } ?: "n/a"

    private fun record(entry: OutcomeRecord) {
        history.addLast(entry)
        while (history.size > MAX_HISTORY) history.removeFirst()
    }
}
