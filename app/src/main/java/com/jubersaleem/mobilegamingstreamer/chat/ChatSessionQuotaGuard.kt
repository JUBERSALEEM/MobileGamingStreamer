package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Per-bound-session local quota plan for YouTube chat. Routine work is held to a
 * 900-unit target; recovery and explicit user sends may use the final 100-unit
 * safety reserve, but no request can exceed the 1,000-unit session hard ceiling.
 *
 * This is layered over the persisted Pacific-day ledger. [persistDailyReservation]
 * must reserve and persist the method cost before this guard accepts the local
 * reservation. No result from this class is a Google billing receipt.
 */
class ChatSessionQuotaGuard(
    val plannedTargetUnits: Int = DEFAULT_PLANNED_TARGET_UNITS,
    val hardLimitUnits: Int = DEFAULT_HARD_LIMIT_UNITS
) {
    enum class Priority { ROUTINE, RECOVERY_OR_USER_ACTION }
    enum class Result { ACCEPTED, DAILY_GUARD_REFUSAL, SESSION_TARGET_REFUSAL, SESSION_HARD_LIMIT_REFUSAL }

    data class Snapshot(
        val sessionStartedWallMs: Long?,
        val estimatedReservedUnits: Int,
        val recoveryOrUserActionUnits: Int,
        val plannedTargetUnits: Int,
        val hardLimitUnits: Int,
        val targetRefusals: Int,
        val hardLimitRefusals: Int,
        val dailyGuardRefusals: Int
    ) {
        val active: Boolean get() = sessionStartedWallMs != null
        val safetyHeadroomUnits: Int get() = (hardLimitUnits - estimatedReservedUnits).coerceAtLeast(0)
    }

    private val lock = Any()
    private var sessionStartedWallMs: Long? = null
    private var estimatedReservedUnits = 0
    private var recoveryOrUserActionUnits = 0
    private var targetRefusals = 0
    private var hardLimitRefusals = 0
    private var dailyGuardRefusals = 0

    init {
        require(plannedTargetUnits > 0)
        require(hardLimitUnits >= plannedTargetUnits)
    }

    /** A new session key resets the session estimate; updates within one RTMP session do not. */
    fun bind(sessionStartWallMs: Long?) = synchronized(lock) {
        if (sessionStartedWallMs != sessionStartWallMs) {
            sessionStartedWallMs = sessionStartWallMs
            estimatedReservedUnits = 0
            recoveryOrUserActionUnits = 0
            targetRefusals = 0
            hardLimitRefusals = 0
            dailyGuardRefusals = 0
        }
    }

    /**
     * Reserve both the session budget and the persisted daily ledger as one
     * serialized operation. A failed daily reservation does not consume this
     * session's budget. Once accepted, the reservation remains conservative even
     * if a later generation fence prevents transport I/O.
     */
    fun reserve(
        sessionStartWallMs: Long?,
        cost: Int,
        priority: Priority,
        persistDailyReservation: () -> Boolean
    ): Result = synchronized(lock) {
        require(cost > 0)
        if (sessionStartedWallMs != sessionStartWallMs) {
            sessionStartedWallMs = sessionStartWallMs
            estimatedReservedUnits = 0
            recoveryOrUserActionUnits = 0
            targetRefusals = 0
            hardLimitRefusals = 0
            dailyGuardRefusals = 0
        }

        if (sessionStartWallMs != null) {
            val nextUnits = estimatedReservedUnits.toLong() + cost.toLong()
            if (nextUnits > hardLimitUnits.toLong()) {
                hardLimitRefusals += 1
                return@synchronized Result.SESSION_HARD_LIMIT_REFUSAL
            }
            if (priority == Priority.ROUTINE && nextUnits > plannedTargetUnits.toLong()) {
                targetRefusals += 1
                return@synchronized Result.SESSION_TARGET_REFUSAL
            }
        }

        if (!persistDailyReservation()) {
            dailyGuardRefusals += 1
            return@synchronized Result.DAILY_GUARD_REFUSAL
        }
        if (sessionStartWallMs != null) {
            estimatedReservedUnits += cost
            if (priority == Priority.RECOVERY_OR_USER_ACTION) recoveryOrUserActionUnits += cost
        }
        Result.ACCEPTED
    }

    fun snapshot(): Snapshot = synchronized(lock) {
        Snapshot(
            sessionStartedWallMs = sessionStartedWallMs,
            estimatedReservedUnits = estimatedReservedUnits,
            recoveryOrUserActionUnits = recoveryOrUserActionUnits,
            plannedTargetUnits = plannedTargetUnits,
            hardLimitUnits = hardLimitUnits,
            targetRefusals = targetRefusals,
            hardLimitRefusals = hardLimitRefusals,
            dailyGuardRefusals = dailyGuardRefusals
        )
    }

    companion object {
        const val DEFAULT_PLANNED_TARGET_UNITS = 900
        const val DEFAULT_HARD_LIMIT_UNITS = 1_000
    }
}
