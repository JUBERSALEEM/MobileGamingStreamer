package com.jubersaleem.mobilegamingstreamer.capture

import java.util.ArrayDeque

/**
 * Bounded, session-fenced quality-step submission gate (FPS/resolution step-downs).
 *
 * Mission contract (final completion scope):
 *  - begin() validates evidence/fences and arms the machine; it NEVER claims success.
 *  - onSubmission(record) consumes the real [MediaGraphTransaction.Record] returned by the
 *    engine submit path: a synchronously-terminal record is advanced immediately (before any
 *    "applied" claim); a non-terminal record binds the gate to the real transaction id and the
 *    machine stays in-flight until the terminal event arrives.
 *  - onTerminal() is the ONLY async terminal path; foreign/stale/older-generation records are
 *    ignored and never consumed. Exactly one terminal outcome per transaction, exactly once.
 *  - The gate releases the machine exactly once per terminal outcome. reset() may only be used
 *    for an UNSTARTED gate; an unresolved live transaction must be resolved with cancelInFlight().
 *  - Every outcome is recorded in a bounded ledger ([outcomes]) and never claimed beyond the
 *    evidence it is derived from. "APPLIED" means the engine read back the applied state; it is
 *    never a claim of downstream or receiver verification.
 *  - Keeps the MediaGraphTransaction as the authority — this gate owns no encoder, engine or
 *    scheduler; it only carries the machine and records bounded diagnostics.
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

    private val history = ArrayDeque<OutcomeRecord>()

    /** Every recorded outcome in bounded history (oldest first, at most MAX_HISTORY). */
    fun outcomes(): List<OutcomeRecord> = history.toList()

    fun lastOutcome(): OutcomeRecord? = history.lastOrNull()

    fun isInFlight(): Boolean = pendingFence != null || recovery.isInFlight()

    fun currentState(): TransactionalQualityRecovery.State = recovery.currentState()

    fun pendingTxId(): Long = lastTxId

    /**
     * Validate + arm the quality step. Returns [Outcome.Started] only; never claims applied.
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
     * A synchronously-terminal record is advanced immediately (before any applied claim);
     * a non-terminal record binds the id and keeps the gate in-flight until the terminal event.
     */
    fun onSubmission(record: MediaGraphTransaction.Record, nowMs: Long, liveFence: Fence? = null): OutcomeRecord? {
        val fence = pendingFence ?: return null
        if (record.transactionId <= 0L) return null
        lastTxId = record.transactionId
        if (record.isTerminal) {
            return advanceTerminal(
                txId = record.transactionId,
                state = record.state.name,
                nowMs = nowMs,
                liveFence = liveFence,
                reason = record.reason,
                appliedLocallyParam = record.appliedReadback != null,
                downstreamVerified = false
            )
        }
        // Non-terminal record (e.g. SWITCHED_AWAITING_DOWNSTREAM — switch + local readback
        // succeeded): the gate is bound and stays in-flight. APPLIED means local readback
        // only; downstream verification still has to arrive.
        val submitted = recovery.markApplied(nowMs, record.transactionId)
        if (!submitted.ok) return null
        val applied = OutcomeRecord(
            txId = record.transactionId, sessionId = fence.sessionId, groupId = fence.groupId,
            candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
            outcome = Outcome.APPLIED, reason = "switch + local readback; awaiting downstream verification",
            appliedLocally = true, downstreamVerified = false, receiverVerified = false, atMs = nowMs)
        record(applied)
        return applied
    }

    /**
     * The ONLY async terminal path. Feeds a real terminal record from the MediaGraphTransaction
     * engine. Foreign/stale/older-generation records are ignored and never consumed.
     *
     * @return the terminal outcome record, or null when the record is not the armed one.
     */
    fun onTerminal(txId: Long, state: String, nowMs: Long, liveFence: Fence? = null): OutcomeRecord? {
        if (pendingFence == null) return null
        if (txId <= 0L || txId != lastTxId) return null
        return advanceTerminal(txId, state, nowMs, liveFence, reason = null, appliedLocallyParam = true, downstreamVerified = false)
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
        // Not armed: idempotent cleanup of a terminal machine
        if (recovery.currentState() != TransactionalQualityRecovery.State.IDLE) {
            recovery.reset()
        }
        return true
    }

    fun lastReason(): String = recovery.reason()

    // ---- internal ----

    private fun advanceTerminal(
        txId: Long,
        state: String,
        nowMs: Long,
        liveFence: Fence?,
        reason: String?,
        appliedLocallyParam: Boolean,
        downstreamVerified: Boolean
    ): OutcomeRecord? {
        val fence = pendingFence ?: return null
        if (txId != lastTxId) return null
        var appliedLocally = appliedLocallyParam
        if (txId != -1L && recovery.currentState() == TransactionalQualityRecovery.State.VALIDATING) {
            // A real tx bound at submission was never marked applied; it never applied.
            // The record terminal state must still advance the machine honestly.
            appliedLocally = false
        }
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
                recovery.reset()
                return outcome
            }
        }
        val isCommitted = state == "COMMITTED_DOWNSTREAM_VERIFIED"
        val isVerifiedRollback = state == "ROLLED_BACK_VERIFIED"
        val isUnverifiedRollback = state == "ROLLBACK_UNVERIFIED"
        val isRejected = state == "REJECTED_CONSTRAINTS" || state == "REJECTED_UNSUPPORTED"
        val isCancelled = state == "SUPERSEDED_OR_EXPIRED"
        val isPrepareFailure = state == "ABORTED_PREPARE_FAILED"

        when {
            isCommitted -> {
                // Downstream verified: machine APPLIED→VERIFYING→COMMITTED.
                recovery.markVerifying(nowMs)
                recovery.commit(nowMs)
            }
            isVerifiedRollback || isUnverifiedRollback -> {
                recovery.rollback(nowMs, reason ?: state)
            }
            isRejected || isCancelled || isPrepareFailure || !isCommitted && !isVerifiedRollback && !isUnverifiedRollback -> {
                // Rejected / superseded / aborted-prepare / unknown: machine must never claim
                // commit; cancel and record the honest classification.
                recovery.cancel(reason ?: state)
            }
        }

        val outcomeEnum = when {
            isCommitted -> Outcome.COMMITTED_DOWNSTREAM_VERIFIED
            isVerifiedRollback -> Outcome.ROLLED_BACK_VERIFIED
            isUnverifiedRollback -> Outcome.ROLLBACK_UNVERIFIED
            isRejected -> Outcome.REJECTED
            isCancelled -> Outcome.CANCELLED
            isPrepareFailure -> Outcome.FAILED
            else -> Outcome.FAILED
        }
        val verified = isCommitted || isVerifiedRollback
        val result = OutcomeRecord(
            txId = txId, sessionId = fence.sessionId, groupId = fence.groupId,
            candidate = pendingCandidateKey(), action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN,
            outcome = outcomeEnum,
            reason = reason ?: when (outcomeEnum) {
                Outcome.COMMITTED_DOWNSTREAM_VERIFIED -> "local codec + destination lineage verified; receiver playback remains unverified"
                Outcome.ROLLED_BACK_VERIFIED -> "verified rollback (restored configuration read back locally; receiver playback remains unverified)"
                Outcome.ROLLBACK_UNVERIFIED -> "rollback unverified — downstream restoration not proven"
                Outcome.REJECTED -> "engine rejected the quality step"
                Outcome.FAILED -> "step failed"
                Outcome.CANCELLED -> "cancelled"
                Outcome.STARTED -> "armed"
                Outcome.APPLIED -> "applied"
            },
            appliedLocally = appliedLocally || isCommitted || isVerifiedRollback,
            downstreamVerified = verified,
            receiverVerified = false,
            atMs = nowMs)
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
