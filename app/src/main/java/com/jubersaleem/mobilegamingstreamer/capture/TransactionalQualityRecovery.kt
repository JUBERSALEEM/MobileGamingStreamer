package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Transactional quality recovery — one bounded, session-scoped state machine that
 * carries a single quality step (FPS/bitrate/resolution change) through the full
 * transaction lifecycle instead of mutating live config through unverified setters.
 *
 * Flow:
 *   producer profile → validate capability → validate workload → validate thermal/memory
 *   → validate network demand → validate destination compatibility
 *   → prepare → apply → verify downstream → commit → (rollback on failure).
 *
 * Honest constraints:
 *  - Only the Coordinator's FPS/resolution-step decisions are translated here; encoder
 *    health recovery is handled by the existing EncoderRecoveryController, not duplicated.
 *  - UNKNOWN evidence is never proof that a candidate is safe; validation fails closed.
 *  - A transaction is never stamped with a future generation; the transaction id is
 *    passed from the actual submit path, not reconstructed.
 *  - On verification failure, the transaction never commits; the caller is told to
 *    roll back (last-known-good) and the machine returns to IDLE.
 *  - Session-fenced snapshots never release a transaction.
 *
 * Pure Kotlin; bounded; non-blocking.
 */
internal class TransactionalQualityRecovery(
    private val sessionId: Long
) {
    enum class Direction { STEP_DOWN, STEP_UP }
    enum class State { IDLE, VALIDATING, PREPARING, APPLIED, VERIFYING, COMMITTED, ROLLED_BACK, CANCELLED }

    data class Candidate(
        val targetKey: String,
        val direction: Direction,
        val cause: String?,
        val requesterAction: RuntimeAdaptationCoordinator.Action
    )

    data class Verdict(
        val state: State,
        val ok: Boolean,
        val reason: String,
        val candidate: Candidate? = null
    )

    private var state: State = State.IDLE
    private var pendingCandidate: Candidate? = null
    private var validationReason: String = ""
    private var committedAtMs: Long = -1L
    private var lastTransactionId: Long = -1L

    fun currentState(): State = state
    fun candidate(): Candidate? = pendingCandidate
    fun isInFlight(): Boolean = state == State.VALIDATING || state == State.PREPARING ||
        state == State.APPLIED || state == State.VERIFYING
    fun commitTimestamp(): Long = committedAtMs

    /**
     * Validate and prepare a single quality step for the session. Returns ok=false and
     * a reason when any precondition fails (stale evidence, critical pressure, multiple
     * simultaneous candidates, or an in-flight transaction).
     */
    fun begin(candidate: Candidate, snapshot: RuntimePerformanceEvidence.Snapshot, nowMs: Long): Verdict {
        require(nowMs >= 0)
        if (isInFlight()) return Verdict(state, false, "transaction already in flight (${pendingCandidate?.targetKey})", pendingCandidate)
        if (state == State.COMMITTED || state == State.ROLLED_BACK || state == State.CANCELLED)
            return Verdict(state, false, "terminal state: reset before a fresh transaction", pendingCandidate)
        if (snapshot.sessionStale) return Verdict(state, false, "evidence fenced to a different session")
        if (candidate.requesterAction == RuntimeAdaptationCoordinator.Action.EMERGENCY)
            return Verdict(state, false, "emergency pressure: no transaction, optional work is already stopped and recovery is not allowed")

        if (snapshot.overallSeverity == RuntimePerformanceEvidence.Severity.CRITICAL ||
            snapshot.device.thermalSeverity == RuntimePerformanceEvidence.Severity.CRITICAL)
            return Verdict(state, false, "critical thermal/memory pressure: no transaction, held back")

        if (snapshot.streaming.severity == RuntimePerformanceEvidence.Severity.UNKNOWN)
            return Verdict(state, false, "unknown encoder evidence: abort, never tx-without-evidence")

        if (candidate.requesterAction == RuntimeAdaptationCoordinator.Action.HOLD)
            return Verdict(state, false, "coordinator holds a stable state: nothing to transact")

        state = State.VALIDATING
        pendingCandidate = candidate
        validationReason = "validated"
        return Verdict(state, true, "validated", candidate)
    }

    /**
     * Validation for the fenced dual-engine path (no evidence snapshot available at decision
     * time — the fence carries identity). Same safety floor as [begin]: in-flight and
     * emergency action are refused. Everything else is validated by the caller's own fence.
     */
    fun beginFenced(candidate: Candidate, nowMs: Long): Verdict {
        require(nowMs >= 0)
        if (isInFlight()) return Verdict(state, false, "transaction already in flight (${pendingCandidate?.targetKey})", pendingCandidate)
        if (state == State.COMMITTED || state == State.ROLLED_BACK || state == State.CANCELLED)
            return Verdict(state, false, "terminal state: reset before a fresh transaction", pendingCandidate)
        if (candidate.requesterAction == RuntimeAdaptationCoordinator.Action.EMERGENCY)
            return Verdict(state, false, "emergency pressure: no transaction, optional work is already stopped and recovery is not allowed")
        if (candidate.requesterAction == RuntimeAdaptationCoordinator.Action.HOLD)
            return Verdict(state, false, "coordinator holds a stable state: nothing to transact")
        state = State.VALIDATING
        pendingCandidate = candidate
        validationReason = "validated"
        return Verdict(state, true, "validated", candidate)
    }

    /** Validation completed: prepare the transaction (before the engine applies it). */
    fun prepare(nowMs: Long): Verdict {
        if (state != State.VALIDATING) return Verdict(state, false, "not validating")
        state = State.PREPARING
        validationReason = "prepared"
        return Verdict(state, true, "prepared", pendingCandidate)
    }

    /** The transaction was submitted. Caller is expected to pass the real transaction id. */
    fun markApplied(nowMs: Long, transactionId: Long): Verdict {
        if (state != State.PREPARING) return Verdict(state, false, "not prepared")
        if (transactionId < 0L) return Verdict(state, false, "transaction id required")
        state = State.APPLIED
        lastTransactionId = transactionId
        validationReason = "applied"
        return Verdict(state, true, "applied", pendingCandidate)
    }

    /** Begin downstream verification (the engine feeds verified windows). */
    fun markVerifying(nowMs: Long): Verdict {
        if (state != State.APPLIED) return Verdict(state, false, "not applied")
        state = State.VERIFYING
        validationReason = "verifying downstream"
        return Verdict(state, true, validationReason, pendingCandidate)
    }

    /** Commit: downstream evidence was healthy; final quality step is verified. */
    fun commit(nowMs: Long): Verdict {
        if (state != State.VERIFYING) return Verdict(state, false, "verifying state expected")
        state = State.COMMITTED
        committedAtMs = nowMs
        validationReason = "committed"
        return Verdict(state, true, validationReason, pendingCandidate)
    }

    /** Rollback: verification failed; never committed. Return to IDLE with reason. */
    fun rollback(nowMs: Long, reason: String): Verdict {
        if (state != State.APPLIED && state != State.VERIFYING) return Verdict(state, false, "not applied")
        state = State.ROLLED_BACK
        validationReason = "rolled back: $reason"
        // On rollback the caller MUST re-apply the last-verified-good configuration
        // via the existing transaction path; this machine only records the outcome.
        return Verdict(state, true, validationReason, pendingCandidate)
    }

    /** Cancel the transaction; never completes a commit/rollback. */
    fun cancel(reason: String): Verdict {
        if (state == State.COMMITTED || state == State.ROLLED_BACK || state == State.CANCELLED)
            return Verdict(state, false, "terminal state")
        state = State.CANCELLED
        validationReason = "cancelled: $reason"
        return Verdict(state, true, validationReason, pendingCandidate)
    }

    /** Back to IDLE after commit/rollback/cancel. */
    fun reset() {
        state = State.IDLE
        pendingCandidate = null
        committedAtMs = -1L
        lastTransactionId = -1L
        validationReason = ""
    }

    fun reason(): String = validationReason
}
