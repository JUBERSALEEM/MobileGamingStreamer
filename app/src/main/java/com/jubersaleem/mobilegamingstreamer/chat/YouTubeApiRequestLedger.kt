package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Process/session-local observation ledger for YouTube Data API attempts. It deliberately
 * separates accepted local reservations, calls invoked, and responses observed. A response
 * is not Google's billing receipt; this class has no field that can claim external usage.
 *
 * Each request path calls [reservationAccepted] after its daily guardrail accepts a cost,
 * then [requestStarted] immediately before transport I/O, and exactly one of
 * [responseObserved] or [attemptOutcomeUnknown]. Local refusals call [localRefusal] and
 * never count as API requests or estimated units.
 */
class YouTubeApiRequestLedger {
    data class MethodUsage(
        val localReservations: Int = 0,
        val estimatedUnits: Int = 0,
        val abandonedReservations: Int = 0,
        val transportAttempts: Int = 0,
        val observedResponses: Int = 0,
        val successfulResponses: Int = 0,
        val errorResponses: Int = 0,
        val ambiguousAttempts: Int = 0,
        val localRefusals: Int = 0
    )

    data class Snapshot(
        val methods: Map<String, MethodUsage>,
        val reservations: Int,
        val estimatedUnits: Int,
        val abandonedReservations: Int,
        val transportAttempts: Int,
        val observedResponses: Int,
        val ambiguousAttempts: Int,
        val localRefusals: Int,
        val pendingReservations: Int,
        val pendingAttempts: Int,
        /** Always zero: no Cloud Console/billing receipt is ingested by this ledger. */
        val externallyConfirmedRequests: Int = 0
    )

    private val lock = Any()
    private val methods = LinkedHashMap<String, MethodUsage>()
    private val pendingReservations = HashMap<String, Int>()
    private val pendingAttempts = HashMap<String, Int>()

    fun reservationAccepted(method: String, cost: Int) = synchronized(lock) {
        require(method.isNotBlank())
        require(cost > 0)
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(
            localReservations = before.localReservations + 1,
            estimatedUnits = before.estimatedUnits + cost
        )
        pendingReservations[method] = (pendingReservations[method] ?: 0) + 1
    }

    /** A reservation remained conservative but no transport call was started. */
    fun reservationAbandoned(method: String) = synchronized(lock) {
        val reserved = pendingReservations[method] ?: 0
        check(reserved > 0) { "no pending local reservation for $method to abandon" }
        if (reserved == 1) pendingReservations.remove(method) else pendingReservations[method] = reserved - 1
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(abandonedReservations = before.abandonedReservations + 1)
    }

    fun requestStarted(method: String) = synchronized(lock) {
        val reserved = pendingReservations[method] ?: 0
        check(reserved > 0) { "transport attempt for $method has no preceding local reservation" }
        if (reserved == 1) pendingReservations.remove(method) else pendingReservations[method] = reserved - 1
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(transportAttempts = before.transportAttempts + 1)
        pendingAttempts[method] = (pendingAttempts[method] ?: 0) + 1
    }

    fun responseObserved(method: String, success: Boolean) = synchronized(lock) {
        finishAttempt(method)
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(
            observedResponses = before.observedResponses + 1,
            successfulResponses = before.successfulResponses + if (success) 1 else 0,
            errorResponses = before.errorResponses + if (success) 0 else 1
        )
    }

    fun attemptOutcomeUnknown(method: String) = synchronized(lock) {
        finishAttempt(method)
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(ambiguousAttempts = before.ambiguousAttempts + 1)
    }

    fun localRefusal(method: String) = synchronized(lock) {
        val before = methods[method] ?: MethodUsage()
        methods[method] = before.copy(localRefusals = before.localRefusals + 1)
    }

    private fun finishAttempt(method: String) {
        val pending = pendingAttempts[method] ?: 0
        check(pending > 0) { "$method outcome has no preceding transport attempt" }
        if (pending == 1) pendingAttempts.remove(method) else pendingAttempts[method] = pending - 1
    }

    fun snapshot(): Snapshot = synchronized(lock) {
        val copy = methods.toMap()
        Snapshot(
            methods = copy,
            reservations = copy.values.sumOf { it.localReservations },
            estimatedUnits = copy.values.sumOf { it.estimatedUnits },
            abandonedReservations = copy.values.sumOf { it.abandonedReservations },
            transportAttempts = copy.values.sumOf { it.transportAttempts },
            observedResponses = copy.values.sumOf { it.observedResponses },
            ambiguousAttempts = copy.values.sumOf { it.ambiguousAttempts },
            localRefusals = copy.values.sumOf { it.localRefusals },
            pendingReservations = pendingReservations.values.sum(),
            pendingAttempts = pendingAttempts.values.sum()
        )
    }
}
