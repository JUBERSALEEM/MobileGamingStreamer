package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded, session-fenced quality-step submission gate (FPS/resolution step-downs).
 *
 * Wraps the pure [TransactionalQualityRecovery] state machine so the production
 * step-down path can:
 *  - refuse a second in-flight quality step (the machine owns one in flight),
 *  - refuse stale/unverifiable evidence (session fence, UNKNOWN encoder evidence,
 *    CRITICAL thermal/memory, emergency/HOLD/EMERGENCY action),
 *  - mark the real transaction id once the transaction is submitted,
 *  - advance to commit/rollback exactly once per terminal transaction record,
 *  - never consume a recovery budget or re-emit stale plans across sessions.
 *
 * Bounded and allocation-light. No engine access; no I/O.
 */
internal class QualityStepGate(private val recovery: TransactionalQualityRecovery) {

    sealed class Outcome {
        data class Started(val candidate: FpsStepDownCandidate, val candidateTxId: Long) : Outcome()
        data class Refused(val reason: String) : Outcome()
    }

    /** The last terminal transaction id observed (or -1). */
    var lastTxId: Long = -1L; private set

    /** Validate + mark the quality step ready to submit. Never claims success. */
    fun begin(snapshot: RuntimePerformanceEvidence.Snapshot, candidate: FpsStepDownCandidate,
              action: RuntimeAdaptationCoordinator.Action, nowMs: Long): Outcome {
        if (recovery.isInFlight()) return Outcome.Refused("quality step already in flight")
        if (snapshot.sessionStale) return Outcome.Refused("evidence fenced to a different session")
        val verdict = recovery.begin(
            TransactionalQualityRecovery.Candidate(
                candidate.quality + "@" + candidate.fps,
                TransactionalQualityRecovery.Direction.STEP_DOWN,
                "fps_step_down",
                action
            ), snapshot, nowMs)
        return if (verdict.ok) Outcome.Started(candidate, -1L) else Outcome.Refused(verdict.reason)
    }

    /** The transaction was submitted with a real id. */
    fun markApplied(txId: Long, nowMs: Long) {
        if (txId < 0L) return
        lastTxId = txId
        recovery.markApplied(nowMs, txId)
    }

    /**
     * The transaction record reached a terminal state. Advance commit/rollback exactly
     * once, then reset so a fresh step may begin. A transaction never stamps itself
     * retroactively — an unknown or duplicate id is ignored and never advances.
     */
    fun onTerminal(txId: Long, state: String, nowMs: Long) {
        if (txId < 0L || txId != lastTxId) return
        when (state) {
            "COMMITTED_DOWNSTREAM_VERIFIED" -> recovery.markVerifying(nowMs).also { recovery.commit(nowMs) }
            "ROLLED_BACK_VERIFIED", "ROLLBACK_UNVERIFIED" -> recovery.rollback(nowMs, state)
            else -> recovery.cancel("terminal state: $state")
        }
        recovery.reset()
        lastTxId = -1L
    }

    /** Reset the gate (session change, abandoned submission). */
    fun reset() {
        recovery.reset()
        lastTxId = -1L
    }

    fun isInFlight(): Boolean = recovery.isInFlight()

    fun currentState(): TransactionalQualityRecovery.State = recovery.currentState()
}
