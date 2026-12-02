package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * One instance per broadcast verification worker. No threads, sleeps, persisted IDs or secrets.
 * Every transition is reconciled against the exact broadcast, including rejected/ambiguous writes.
 * Transport delivery and a successful POST are deliberately not LIVE confirmation.
 */
class YouTubeLiveStartup(private val broadcastId: String) {
    enum class State { WAITING, LIVE, FAILED, CANCELLED }
    data class Result(val state: State, val detail: String, val authRejected: Boolean = false)

    private val lastAttemptMs = mutableMapOf<String, Long>()
    private val attempts = mutableMapOf<String, Int>()
    private var lastLifecycle: String? = null
    private var firstPollMs: Long? = null
    private var lastWrite = "not requested"
    private var lastObservation = "YouTube status not read"

    /** Twice as frequent single-resource observations replace two reads per 15s.
     * Same maximum steady-state read quota rate while a transition is pending.
     * Faster observation while YouTube is committing a transition. Same single worker,
     * same API ledger and write backoff; no ingest reads while the transition is pending. */
    fun nextPollDelayMs(): Long = if (lastLifecycle in listOf("testStarting", "liveStarting")) 7_500L else 15_000L

    fun timeoutDetail(): String = "YouTube LIVE not confirmed before timeout. $lastObservation; $lastWrite."

    fun poll(
        transport: HttpTransport,
        token: String,
        nowMs: Long,
        ownsSession: () -> Boolean,
        spend: (Int) -> Boolean,
        settle: (YouTubeChatApi.ApiOutcome<*>, Int) -> Unit
    ): Result {
        if (firstPollMs == null) firstPollMs = nowMs
        fun cancelled() = Result(State.CANCELLED, "Session stopped")
        fun read(): YouTubeChatApi.ApiOutcome<DirectBroadcast?>? {
            if (!ownsSession() || !spend(YouTubeDirectApi.COST_BROADCAST_GET)) return null
            val outcome = YouTubeDirectApi.getBroadcast(transport, token, broadcastId)
            settle(outcome, YouTubeDirectApi.COST_BROADCAST_GET)
            return outcome
        }
        fun observed(outcome: YouTubeChatApi.ApiOutcome<DirectBroadcast?>): Pair<DirectBroadcast?, Result?> {
            return when (outcome) {
                is YouTubeChatApi.ApiOutcome.Ok -> {
                    val b = outcome.value
                    lastLifecycle = b?.lifeCycleStatus
                    lastObservation = "pollStartedAt=+${nowMs - (firstPollMs ?: nowMs)}ms; lifecycle=${b?.lifeCycleStatus ?: "missing"}; monitor=${b?.monitorStreamEnabled}"
                    b to when {
                        b == null -> Result(State.FAILED, "YouTube broadcast no longer exists")
                        b.lifeCycleStatus == "live" -> Result(State.LIVE, "YouTube broadcast is LIVE (confirmed by API).")
                        b.lifeCycleStatus in listOf("complete", "revoked") -> Result(State.FAILED, "YouTube broadcast ended (${b.lifeCycleStatus})")
                        else -> null
                    }
                }
                is YouTubeChatApi.ApiOutcome.Error -> null to apiFailure(outcome.error, "read")
                YouTubeChatApi.ApiOutcome.TransportFailed -> null to Result(State.WAITING, "YouTube confirmation unavailable: network unreachable")
            }
        }
        if (!ownsSession()) return cancelled()
        val first = read() ?: return if (!ownsSession()) cancelled() else Result(State.FAILED, "YouTube control API budget reached")
        if (!ownsSession()) return cancelled()
        val (broadcast, verdict) = observed(first)
        if (verdict != null) return verdict
        broadcast ?: return Result(State.WAITING, lastObservation)
        // No transition is legal from an in-progress lifecycle. Reading the stream
        // here used quota/latency but could not change the decision. Still read the
        // exact broadcast each poll: only its authoritative `live` confirms success.
        if (broadcast.lifeCycleStatus in listOf("testStarting", "liveStarting")) {
            return Result(State.WAITING, "$lastObservation; $lastWrite")
        }
        val bound = broadcast.boundStreamId
            ?: return Result(State.FAILED, "YouTube broadcast has no bound ingest stream; cannot request LIVE")
        if (!spend(YouTubeDirectApi.COST_LIST)) return Result(State.FAILED, "YouTube ingest verification budget reached")
        if (!ownsSession()) return cancelled()
        val ingest = YouTubeDirectApi.getStreamStatus(transport, token, bound)
        settle(ingest, YouTubeDirectApi.COST_LIST)
        if (!ownsSession()) return cancelled()
        val active = when (ingest) {
            is YouTubeChatApi.ApiOutcome.Ok -> ingest.value == "active"
            is YouTubeChatApi.ApiOutcome.Error -> return apiFailure(ingest.error, "ingest read")
            YouTubeChatApi.ApiOutcome.TransportFailed -> return Result(State.WAITING, "YouTube ingest status unavailable: network unreachable")
        }
        lastObservation += "; ingest=" + if (active) "active" else "not active"
        val target = YouTubeLiveTransitionPolicy.next(broadcast.lifeCycleStatus, broadcast.monitorStreamEnabled, active)
            ?: return Result(State.WAITING, "$lastObservation; $lastWrite")
        val key = "${broadcast.lifeCycleStatus}:$target"
        val count = attempts[key] ?: 0
        // Bounded retries for state propagation and ambiguous network responses. No 50-unit write
        // on every status poll, and never try testing as a fallback when monitor is disabled.
        if (count >= MAX_ATTEMPTS_PER_STATE) return Result(State.FAILED,
            "YouTube did not accept $target after $count attempts. $lastObservation; $lastWrite")
        val previous = lastAttemptMs[key]
        if (previous != null && nowMs - previous < RETRY_INTERVAL_MS) {
            return Result(State.WAITING, "$lastObservation; $lastWrite; waiting for state reconciliation")
        }
        if (!ownsSession()) return cancelled()
        if (!spend(YouTubeDirectApi.COST_TRANSITION)) return Result(State.FAILED, "YouTube transition budget reached")
        attempts[key] = count + 1
        lastAttemptMs[key] = nowMs
        val transition = YouTubeDirectApi.transitionBroadcast(transport, token, broadcastId, target)
        settle(transition, YouTubeDirectApi.COST_TRANSITION)
        if (!ownsSession()) return cancelled()
        lastWrite = when (transition) {
            is YouTubeChatApi.ApiOutcome.Ok -> "$target requested; awaiting authoritative lifecycle"
            is YouTubeChatApi.ApiOutcome.Error -> "$target rejected (${safeReason(transition.error.reason)})"
            YouTubeChatApi.ApiOutcome.TransportFailed -> "$target response unavailable"
        }
        // An invalidTransition can race auto-start or another API-visible lifecycle change.
        // A lost response may also have committed. READ before deciding; do not invent a cause,
        // provision another broadcast, or trust an earlier ready snapshot after a write.
        val reread = read()
        if (!ownsSession()) return cancelled()
        if (reread != null) {
            val (_, finalVerdict) = observed(reread)
            if (finalVerdict != null && (finalVerdict.state != State.WAITING || finalVerdict.authRejected)) return finalVerdict
        }
        if (transition is YouTubeChatApi.ApiOutcome.Error) {
            val error = transition.error
            if (error.isAuth() || !isRetryable(error)) return apiFailure(error, "$target transition")
        }
        return Result(State.WAITING, "$lastObservation; $lastWrite")
    }

    private fun apiFailure(error: YouTubeChatApi.ApiError, operation: String): Result = Result(
        if (error.isAuth() || isRetryable(error)) State.WAITING else State.FAILED,
        "YouTube $operation failed (${safeReason(error.reason)}; HTTP ${error.code}).",
        authRejected = error.isAuth()
    )

    private fun isRetryable(error: YouTubeChatApi.ApiError): Boolean =
        error.reason in listOf("invalidTransition", "errorStreamInactive", "redundantTransition", "rateLimitExceeded") ||
            error.code == 429 || error.code >= 500

    private fun safeReason(reason: String): String = reason.filter { it.isLetterOrDigit() || it == '_' }.take(64)

    companion object {
        const val RETRY_INTERVAL_MS = 30_000L
        const val MAX_ATTEMPTS_PER_STATE = 3
    }
}
