package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Deterministic receive-transport policy shared by the Android worker and JVM simulations.
 * The provider owns the single worker, actual calls, quota reservations, cancellation and
 * session fences. This coordinator guarantees that REST fallback is paced from both the
 * server's interval and a conservative local quota floor, and that recovery probes remain
 * bounded and jitterable rather than forming a reconnect storm.
 */
class YouTubeChatTransportCoordinator(
    private val grpcAvailable: Boolean,
    private val probeIntervalMs: Long = GRPC_RECOVERY_PROBE_MS,
    private val connectTimeoutMs: Long = GRPC_CONNECT_TIMEOUT_MS,
    private val maxProbeIntervalMs: Long = GRPC_RECOVERY_PROBE_MAX_MS,
    private val minReconnectSpacingMs: Long = MIN_RECONNECT_SPACING_MS,
    private val restFallbackFloorMs: Long = REST_FALLBACK_MIN_POLL_MS
) {
    enum class ReceiveTransport { GRPC, REST, WAIT }
    enum class FailureKind { AUTH, QUOTA, TERMINAL, UNSUPPORTED, SERVER_CLOSED, TRANSIENT }
    enum class FailureAction { RENEW_AUTH, HALT_QUOTA, HALT_TERMINAL, RETRY_GRPC, USE_REST }

    data class Plan(val transport: ReceiveTransport, val waitMs: Long = 0L)

    data class Snapshot(
        val mode: ReceiveTransport,
        val grpcOpenAttempts: Int,
        /** Additional open attempts after the initial open; includes failed probes. */
        val reconnectAttempts: Int,
        val grpcPages: Int,
        val grpcFailures: Int,
        val restRequests: Int,
        val restResponses: Int,
        val restFailures: Int,
        val restPaginationResponses: Int,
        val fallbackTransitions: Int,
        val fallbackDurationMs: Long,
        val networkChanges: Int,
        val authRetries: Int,
        val staleResponsesIgnored: Int,
        val streamTerminations: Int,
        val grpcConnected: Boolean,
        val fallbackActive: Boolean,
        val restPausedForQuota: Boolean,
        val grpcUnsupported: Boolean,
        val consecutiveGrpcFailures: Int,
        val recoveryProbeFailures: Int
    )

    private var fallbackActive = false
    private var grpcOpeningAtMs: Long? = null
    private var grpcStreamStartedAtMs: Long? = null
    private var grpcStreamReceivedPage = false
    /** Start of continuous data-bearing recovery, not merely channel/RPC opening. */
    private var grpcDataSinceAtMs: Long? = null
    private var grpcConnected = false
    private var consecutiveGrpcFailures = 0
    private var recoveryProbeFailures = 0
    private var lastGrpcAttemptAtMs: Long? = null
    private var lastNetworkChangeAtMs: Long? = null
    private var nextGrpcRetryAtMs = 0L
    private var nextGrpcProbeAtMs = Long.MAX_VALUE
    private var nextRestPollAtMs = 0L
    private var fallbackStartedAtMs: Long? = null
    private var completedFallbackMs = 0L
    private var restPausedForQuota = false
    private var grpcUnsupported = false
    private var restFailures = 0
    private var grpcOpenAttempts = 0
    private var grpcPages = 0
    private var grpcFailures = 0
    private var restRequests = 0
    private var restResponses = 0
    private var restPaginationResponses = 0
    private var fallbackTransitions = 0
    private var networkChanges = 0
    private var authRetries = 0
    private var staleResponsesIgnored = 0
    private var streamTerminations = 0

    val canAttemptGrpcRecovery: Boolean
        @Synchronized get() = grpcAvailable && !grpcUnsupported

    @Synchronized
    fun next(nowMs: Long): Plan {
        if (!grpcAvailable) return restPlan(nowMs, fallback = false)
        finishStableFallbackIfReady(nowMs)
        if (grpcConnected || grpcOpeningAtMs != null) return Plan(ReceiveTransport.GRPC)

        if (grpcUnsupported) return restPlan(nowMs, fallback = true)

        if (!fallbackActive) {
            return if (nowMs >= nextGrpcRetryAtMs) Plan(ReceiveTransport.GRPC)
            else Plan(ReceiveTransport.WAIT, (nextGrpcRetryAtMs - nowMs).coerceAtLeast(1L))
        }

        if (nowMs >= nextGrpcProbeAtMs) return Plan(ReceiveTransport.GRPC)
        if (!restPausedForQuota && nowMs >= nextRestPollAtMs) return Plan(ReceiveTransport.REST)
        val nextWake = if (restPausedForQuota) nextGrpcProbeAtMs else minOf(nextRestPollAtMs, nextGrpcProbeAtMs)
        return Plan(ReceiveTransport.WAIT, (nextWake - nowMs).coerceAtLeast(1L))
    }

    /** Call only after the local stream-open reservation has been accepted. */
    @Synchronized
    fun grpcOpenAttemptStarted(nowMs: Long) {
        check(grpcAvailable && !grpcUnsupported) { "gRPC is unavailable or unsupported" }
        check(grpcOpeningAtMs == null && !grpcConnected) { "a stream is already owned" }
        grpcOpenAttempts += 1
        grpcOpeningAtMs = nowMs
        grpcStreamStartedAtMs = nowMs
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        lastGrpcAttemptAtMs = nowMs
        nextGrpcRetryAtMs = Long.MAX_VALUE
        nextGrpcProbeAtMs = Long.MAX_VALUE
    }

    /** Connectivity is not a page-success boundary; the opening deadline remains armed. */
    @Synchronized
    fun grpcConnectionReady() {
        if (!grpcAvailable || grpcUnsupported) return
        grpcConnected = true
    }

    /**
     * Actual StreamList data proves the call worked. Outside fallback it resets the
     * transient-failure ladder. During fallback, one page is only a probe: the API's
     * documented short-lived streams close normally, so REST remains active until a
     * data-bearing recovery connection has stayed up for [GRPC_RECOVERY_STABILITY_MS].
     */
    @Synchronized
    fun grpcPageReceived(nowMs: Long): Long? {
        grpcPages += 1
        if (grpcAvailable && !grpcUnsupported) {
            grpcConnected = true
            grpcStreamStartedAtMs = grpcStreamStartedAtMs ?: grpcOpeningAtMs ?: nowMs
            if (!grpcStreamReceivedPage) grpcDataSinceAtMs = nowMs
            grpcStreamReceivedPage = true
            grpcOpeningAtMs = null
            consecutiveGrpcFailures = 0
            if (fallbackActive) return finishStableFallbackIfReady(nowMs)
            recoveryProbeFailures = 0
            restFailures = 0
            nextGrpcRetryAtMs = nowMs
            nextGrpcProbeAtMs = Long.MAX_VALUE
            restPausedForQuota = false
        }
        return null
    }

    @Synchronized
    fun grpcConnectionTimedOut(nowMs: Long): Boolean {
        val started = grpcOpeningAtMs ?: return false
        return nowMs - started >= connectTimeoutMs
    }

    /**
     * Report one ended stream. Transient failures before fallback retry once with bounded
     * exponential backoff; the documented normal short-lived server close enters fallback
     * immediately. Recovery probes back off from [probeIntervalMs] to [maxProbeIntervalMs].
     * [jitterMs] is supplied by the device worker and is zero in deterministic tests; an
     * UNIMPLEMENTED method is never reopened.
     */
    @Synchronized
    fun grpcFailed(nowMs: Long, kind: FailureKind, jitterMs: Long = 0L): FailureAction {
        grpcFailures += 1
        grpcConnected = false
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        when (kind) {
            FailureKind.AUTH -> {
                authRetries += 1
                val retryAt = earliestNextAttempt(nowMs)
                if (fallbackActive) nextGrpcProbeAtMs = retryAt else nextGrpcRetryAtMs = retryAt
                return FailureAction.RENEW_AUTH
            }
            FailureKind.QUOTA -> return FailureAction.HALT_QUOTA
            FailureKind.TERMINAL -> {
                // The provider owns semantic recovery. In particular, a
                // liveChatNotFound stream error is terminal for this RPC,
                // but the caller must re-resolve the chat id and open a new
                // stream. grpcOpenAttemptStarted() left the retry deadline
                // at Long.MAX_VALUE; release that deadline before returning
                // the error to the provider's bounded policy.
                if (fallbackActive) nextGrpcProbeAtMs = nowMs else nextGrpcRetryAtMs = nowMs
                return FailureAction.HALT_TERMINAL
            }
            FailureKind.UNSUPPORTED -> {
                grpcUnsupported = true
                enterFallback(nowMs, allowProbe = false)
                return FailureAction.USE_REST
            }
            FailureKind.SERVER_CLOSED -> {
                if (fallbackActive) {
                    recoveryProbeFailures += 1
                    val delay = exponentialDelay(
                        probeIntervalMs, recoveryProbeFailures, maxProbeIntervalMs, jitterMs
                    )
                    nextGrpcProbeAtMs = maxOf(nowMs + delay, earliestNextAttempt(nowMs))
                } else {
                    enterFallback(nowMs, allowProbe = true)
                }
                return FailureAction.USE_REST
            }
            FailureKind.TRANSIENT -> Unit
        }

        consecutiveGrpcFailures += 1
        if (fallbackActive) {
            recoveryProbeFailures += 1
            val delay = exponentialDelay(
                probeIntervalMs, recoveryProbeFailures, maxProbeIntervalMs, jitterMs
            )
            nextGrpcProbeAtMs = maxOf(nowMs + delay, earliestNextAttempt(nowMs))
            return FailureAction.USE_REST
        }

        return if (consecutiveGrpcFailures >= MAX_TRANSIENT_FAILURES_BEFORE_REST) {
            enterFallback(nowMs, allowProbe = true)
            FailureAction.USE_REST
        } else {
            val delay = exponentialDelay(
                INITIAL_RETRY_BASE_MS, consecutiveGrpcFailures, INITIAL_RETRY_MAX_MS, jitterMs
            )
            nextGrpcRetryAtMs = nowMs + delay
            FailureAction.RETRY_GRPC
        }
    }

    /**
     * A newly authorized token can make a previous authentication failure
     * recoverable. Do not leave work parked behind a REST freshness or
     * fallback quota floor after the credential changes. Keep the explicit
     * session-quota pause intact and preserve transport metrics.
     */
    @Synchronized
    fun authenticationRecovered(nowMs: Long) {
        if (!restPausedForQuota) nextRestPollAtMs = nowMs
        if (grpcAvailable && !grpcUnsupported) {
            if (fallbackActive) nextGrpcProbeAtMs = nowMs
            else nextGrpcRetryAtMs = nowMs
        }
    }

    /** Record exactly one REST method invocation after reservation and before I/O. */
    @Synchronized
    fun restRequestStarted() {
        restRequests += 1
    }

    /**
     * Pace the next REST page by no less than YouTube's server interval. During fallback,
     * the local floor is deliberately longer (three minutes) to bound six-hour usage;
     * this can increase message latency and never shortens the server requirement.
     */
    @Synchronized
    fun restResponseReceived(nowMs: Long, serverDelayMs: Long, freshnessMs: Long, hasNextPageToken: Boolean) {
        restResponses += 1
        if (hasNextPageToken) restPaginationResponses += 1
        restFailures = 0
        // REST-only configuration is also quota-sensitive even though there is no
        // gRPC failure event to set fallbackActive. Keep the same conservative floor.
        val quotaFloor = if (fallbackActive || !grpcAvailable) restFallbackFloorMs else 0L
        val nextDelay = maxOf(serverDelayMs, freshnessMs, quotaFloor, YouTubeChatApi.MIN_POLL_MS)
        nextRestPollAtMs = nowMs + nextDelay
    }

    /** Failure pacing also carries the provider's bounded exponential/jitter delay. */
    @Synchronized
    fun restRequestFailed(nowMs: Long, retryDelayMs: Long) {
        restFailures += 1
        val quotaFloor = if (fallbackActive || !grpcAvailable) restFallbackFloorMs else YouTubeChatApi.MIN_POLL_MS
        nextRestPollAtMs = nowMs + maxOf(retryDelayMs, quotaFloor, YouTubeChatApi.MIN_POLL_MS)
    }

    /** A credential/session teardown invalidates the RPC without counting a network event. */
    @Synchronized
    fun transportInvalidated(nowMs: Long) {
        grpcConnected = false
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        val nextAllowed = earliestNextAttempt(nowMs)
        if (fallbackActive) {
            if (!grpcUnsupported) nextGrpcProbeAtMs = nextAllowed
        } else if (grpcAvailable && !grpcUnsupported) {
            nextGrpcRetryAtMs = nextAllowed
        }
    }

    /**
     * One default-network switch schedules at most one re-open, respecting a minimum
     * spacing from the last attempt. Repeated callback events cannot bypass that spacing.
     */
    @Synchronized
    fun networkChanged(nowMs: Long) {
        networkChanges += 1
        grpcConnected = false
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        if (!grpcAvailable || grpcUnsupported) return

        // Let the first confirmed default-network handoff prompt a fast reconnect.
        // Coalesce repeated callbacks from a flapping network so they cannot turn
        // into a sequence of billable streamList opens.
        val previousNetworkChange = lastNetworkChangeAtMs
        lastNetworkChangeAtMs = nowMs
        val debounceMs = minReconnectSpacingMs.coerceAtLeast(1L)
        val withinDebounce = previousNetworkChange != null &&
            nowMs - previousNetworkChange < debounceMs
        val networkDebounceUntil = previousNetworkChange?.plus(debounceMs) ?: nowMs
        val nextAllowed = if (withinDebounce) {
            maxOf(nowMs, networkDebounceUntil, earliestNextAttempt(nowMs))
        } else {
            nowMs
        }
        if (fallbackActive) {
            nextGrpcProbeAtMs = if (withinDebounce) {
                maxOf(nextGrpcProbeAtMs.takeIf { it != Long.MAX_VALUE } ?: nextAllowed, nextAllowed)
            } else {
                minOf(nextGrpcProbeAtMs, nowMs)
            }
        } else {
            consecutiveGrpcFailures = 0
            nextGrpcRetryAtMs = nextAllowed
        }
    }

    /** Stop REST polling at the planned target but keep the bounded gRPC recovery path. */
    @Synchronized
    fun pauseRestForQuota() {
        restPausedForQuota = true
    }

    @Synchronized
    fun recordStaleResponseIgnored() {
        staleResponsesIgnored += 1
    }

    @Synchronized
    fun recordStreamTerminated() {
        streamTerminations += 1
        grpcConnected = false
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
    }

    /**
     * New session binding resets the transport episode and per-binding metrics. A proven
     * UNIMPLEMENTED result remains sticky for this provider instance; re-opening the same
     * unsupported RPC on every new session cannot make it usable.
     */
    @Synchronized
    fun resetForNewBinding() {
        fallbackActive = grpcUnsupported
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        grpcConnected = false
        consecutiveGrpcFailures = 0
        recoveryProbeFailures = 0
        lastGrpcAttemptAtMs = null
        lastNetworkChangeAtMs = null
        nextGrpcRetryAtMs = 0L
        nextGrpcProbeAtMs = Long.MAX_VALUE
        nextRestPollAtMs = 0L
        fallbackStartedAtMs = null
        completedFallbackMs = 0L
        restPausedForQuota = false
        restFailures = 0
        grpcOpenAttempts = 0
        grpcPages = 0
        grpcFailures = 0
        restRequests = 0
        restResponses = 0
        restPaginationResponses = 0
        fallbackTransitions = 0
        networkChanges = 0
        authRetries = 0
        staleResponsesIgnored = 0
        streamTerminations = 0
    }

    @Synchronized
    fun snapshot(nowMs: Long): Snapshot {
        val mode = when {
            restPausedForQuota -> ReceiveTransport.WAIT
            fallbackActive -> ReceiveTransport.REST
            grpcConnected || grpcOpeningAtMs != null -> ReceiveTransport.GRPC
            grpcAvailable && !grpcUnsupported -> ReceiveTransport.GRPC
            else -> ReceiveTransport.REST
        }
        val currentFallback = fallbackStartedAtMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return Snapshot(
            mode = mode,
            grpcOpenAttempts = grpcOpenAttempts,
            reconnectAttempts = (grpcOpenAttempts - 1).coerceAtLeast(0),
            grpcPages = grpcPages,
            grpcFailures = grpcFailures,
            restRequests = restRequests,
            restResponses = restResponses,
            restFailures = restFailures,
            restPaginationResponses = restPaginationResponses,
            fallbackTransitions = fallbackTransitions,
            fallbackDurationMs = completedFallbackMs + currentFallback,
            networkChanges = networkChanges,
            authRetries = authRetries,
            staleResponsesIgnored = staleResponsesIgnored,
            streamTerminations = streamTerminations,
            grpcConnected = grpcConnected,
            fallbackActive = fallbackActive,
            restPausedForQuota = restPausedForQuota,
            grpcUnsupported = grpcUnsupported,
            consecutiveGrpcFailures = consecutiveGrpcFailures,
            recoveryProbeFailures = recoveryProbeFailures
        )
    }

    private fun finishStableFallbackIfReady(nowMs: Long): Long? {
        if (!fallbackActive || !grpcConnected || !grpcStreamReceivedPage) return null
        // The stability window begins at the first actual StreamList page, not the
        // RPC/channel open. A late first page cannot instantly clear REST fallback.
        val dataSinceAt = grpcDataSinceAtMs ?: return null
        if ((nowMs - dataSinceAt).coerceAtLeast(0L) < GRPC_RECOVERY_STABILITY_MS) return null
        recoveryProbeFailures = 0
        restFailures = 0
        consecutiveGrpcFailures = 0
        nextGrpcRetryAtMs = nowMs
        nextGrpcProbeAtMs = Long.MAX_VALUE
        restPausedForQuota = false
        return finishFallback(nowMs)
    }

    private fun restPlan(nowMs: Long, fallback: Boolean): Plan {
        if (fallback && restPausedForQuota && grpcAvailable && !grpcUnsupported) {
            return Plan(ReceiveTransport.WAIT, (nextGrpcProbeAtMs - nowMs).coerceAtLeast(1L))
        }
        return if (nowMs >= nextRestPollAtMs) Plan(ReceiveTransport.REST)
        else Plan(ReceiveTransport.WAIT, (nextRestPollAtMs - nowMs).coerceAtLeast(1L))
    }

    private fun enterFallback(nowMs: Long, allowProbe: Boolean) {
        if (!fallbackActive) {
            fallbackActive = true
            fallbackStartedAtMs = nowMs
            fallbackTransitions += 1
        }
        grpcConnected = false
        grpcOpeningAtMs = null
        grpcStreamStartedAtMs = null
        grpcStreamReceivedPage = false
        grpcDataSinceAtMs = null
        recoveryProbeFailures = 0
        restPausedForQuota = false
        nextGrpcProbeAtMs = if (allowProbe) nowMs + probeIntervalMs.coerceAtLeast(1L) else Long.MAX_VALUE
        nextRestPollAtMs = minOf(nextRestPollAtMs, nowMs)
    }

    private fun finishFallback(nowMs: Long): Long? {
        if (!fallbackActive) return null
        val duration = (nowMs - (fallbackStartedAtMs ?: nowMs)).coerceAtLeast(0L)
        completedFallbackMs += duration
        fallbackStartedAtMs = null
        fallbackActive = false
        nextGrpcProbeAtMs = Long.MAX_VALUE
        nextRestPollAtMs = nowMs
        restPausedForQuota = false
        recoveryProbeFailures = 0
        return duration
    }

    private fun earliestNextAttempt(nowMs: Long): Long {
        val last = lastGrpcAttemptAtMs ?: return nowMs
        return maxOf(nowMs, last + minReconnectSpacingMs.coerceAtLeast(1L))
    }

    private fun exponentialDelay(baseMs: Long, failures: Int, maxMs: Long, jitterMs: Long): Long {
        var delay = baseMs.coerceAtLeast(1L)
        repeat((failures - 1).coerceAtLeast(0).coerceAtMost(20)) {
            delay = (delay * 2L).coerceAtMost(maxMs.coerceAtLeast(1L))
        }
        val jitter = jitterMs.coerceIn(0L, MAX_JITTER_MS)
        return (delay + jitter).coerceAtMost(maxMs.coerceAtLeast(1L))
    }

    companion object {
        const val MAX_TRANSIENT_FAILURES_BEFORE_REST = 2
        const val GRPC_RECOVERY_PROBE_MS = 300_000L
        const val GRPC_RECOVERY_PROBE_MAX_MS = 900_000L
        /** A one-page short-lived probe does not end quota-paced REST fallback. */
        const val GRPC_RECOVERY_STABILITY_MS = 30_000L
        const val GRPC_CONNECT_TIMEOUT_MS = 20_000L
        const val MIN_RECONNECT_SPACING_MS = 30_000L
        const val REST_FALLBACK_MIN_POLL_MS = 180_000L
        const val INITIAL_RETRY_BASE_MS = 2_000L
        const val INITIAL_RETRY_MAX_MS = 60_000L
        const val MAX_JITTER_MS = 30_000L
    }
}
