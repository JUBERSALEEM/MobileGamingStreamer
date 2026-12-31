package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger

/**
 * YouTube session telemetry policies + quota ledger (reliability &
 * quota-optimization task; pure Kotlin, unit-tested, no Android deps).
 *
 * Design rules pinned here:
 *  - Stats polling: ONE combined videos.list per poll (DirectStats),
 *    user-selectable cadence — 5 min NORMAL (default), 10 min BATTERY
 *    SAVER, MANUAL (user-triggered only). Three soft failures back off
 *    to 10 minutes; quota exhaustion slows to a bounded 5-minute retry
 *    and marks data stale to limit repeated attempts.
 *  - Broadcast discovery (Studio-managed RTMP mode): when the session
 *    did NOT provision a broadcast, the active broadcast is discovered
 *    with a BOUNDED retry (60 s apart, max 5 attempts) — never polled
 *    per stats interval. Deterministic pick among multiple active
 *    broadcasts. A missing liveChatId never blocks stats.
 *  - The session quota ledger records accepted local reservations for
 *    attempted requests using documented cost estimates; ambiguous
 *    transports are retained and marked unknown. It is not a Google
 *    usage receipt. OAuth token mints/refreshes (Play services) are
 *    NOT YouTube Data API quota and are never counted.
 *
 * RTMP independence: every policy here only paces/skips API work — no
 * branch of this file can stop, start or restart a broadcast.
 */
object YouTubeSessionTelemetry {

    // ---- Statistics polling policy ----

    /** User-selectable dashboard statistics cadence. */
    enum class StatsMode(val label: String) {
        /** 5 min — default, 288 automatic calls/day. */
        NORMAL("Low quota (5 min)"),
        /** 10 min — saver, 144 automatic calls/day. */
        BATTERY_SAVER("Battery saver (10 min)"),
        /** No automatic polls; the user taps REFRESH. */
        MANUAL("Manual only")
    }

    /** Decodes the persisted pref value (unknown → NORMAL). */
    fun decodeMode(raw: String?): StatsMode = when (raw) {
        "saver" -> StatsMode.BATTERY_SAVER
        "manual" -> StatsMode.MANUAL
        else -> StatsMode.NORMAL
    }

    fun encodeMode(mode: StatsMode): String = when (mode) {
        StatsMode.NORMAL -> "normal"
        StatsMode.BATTERY_SAVER -> "saver"
        StatsMode.MANUAL -> "manual"
    }

    const val FIRST_POLL_DELAY_MS = 0L
    const val NORMAL_INTERVAL_MS = 300_000L
    const val SAVER_INTERVAL_MS = 600_000L
    const val FAILURE_BACKOFF_MS = 600_000L

    /** Quota exhaustion: retry no earlier than 60 s — 5 min is kind and bounded. */
    const val QUOTA_EXHAUSTED_RETRY_MS = 300_000L

    /** Consecutive soft failures before the failure backoff engages. */
    const val MAX_SOFT_FAILS = 3

    /**
     * The sleep before the next automatic statistics poll. MANUAL never
     * schedules (the caller waits for the explicit refresh action);
     * quota exhaustion uses its own slower retry regardless of mode;
     * ordinary failures back off after [MAX_SOFT_FAILS].
     */
    fun statsIntervalMs(
        mode: StatsMode,
        consecutiveSoftFails: Int,
        quotaExhausted: Boolean
    ): Long? = when {
        mode == StatsMode.MANUAL && !quotaExhausted -> null
        quotaExhausted -> QUOTA_EXHAUSTED_RETRY_MS
        consecutiveSoftFails >= MAX_SOFT_FAILS -> FAILURE_BACKOFF_MS
        mode == StatsMode.BATTERY_SAVER -> SAVER_INTERVAL_MS
        else -> NORMAL_INTERVAL_MS
    }

    // ---- Studio-managed broadcast discovery (RTMP mode) ----

    const val DISCOVERY_FIRST_DELAY_MS = 10_000L
    const val DISCOVERY_INTERVAL_MS = 60_000L
    const val DISCOVERY_MAX_ATTEMPTS = 5

    enum class DiscoveryAction {
        /** Wait before the first attempt (YouTube lags the ingest). */
        WAIT_FIRST,
        /** Perform one liveBroadcasts.list?broadcastStatus=active attempt. */
        DISCOVER,
        /** Budget spent — stop cleanly with an honest message. */
        GIVE_UP
    }

    /**
     * Bounded discovery decision. [attempt] is 1-based (0 = none yet).
     * The RTMP stream is never gated on this — discovery only feeds the
     * dashboard, and giving up costs nothing but a status line.
     */
    fun discoveryDecision(attempt: Int): DiscoveryAction = when {
        attempt <= 0 -> DiscoveryAction.WAIT_FIRST
        attempt <= DISCOVERY_MAX_ATTEMPTS -> DiscoveryAction.DISCOVER
        else -> DiscoveryAction.GIVE_UP
    }

    fun discoveryWaitingMessage(attempt: Int): String =
        "Looking for your active YouTube broadcast… (attempt $attempt of $DISCOVERY_MAX_ATTEMPTS)"

    val discoveryGiveUpMessage: String =
        "No active YouTube broadcast found for this account. Start the event " +
            "in YouTube Studio (or use GO LIVE's YouTube mode), and the dashboard " +
            "statistics will attach automatically."

    /**
     * Deterministic pick among multiple active broadcasts: the earliest
     * actualStartTime wins; ties (or unknown starts) fall back to the
     * lexicographically lowest id, so every caller picks the SAME one.
     */
    fun pickBroadcast(
        candidates: List<DiscoveredBroadcast>
    ): DiscoveredBroadcast? = candidates
        .filter { it.lifeCycleStatus == "live" || it.lifeCycleStatus == "starting" }
        .minWithOrNull(
            compareBy<DiscoveredBroadcast> { it.actualStartMs ?: Long.MAX_VALUE }
                .thenBy { it.broadcastId }
        )

    /** The fields discovery extracts (pure shape for tests). */
    data class DiscoveredBroadcast(
        val broadcastId: String,
        val videoId: String?,
        val liveChatId: String?,
        val lifeCycleStatus: String,
        val actualStartMs: Long?
    ) {
        /**
         * The video id for videos.list. The Live Streaming API defines
         * the liveBroadcast and its video as ONE resource sharing one
         * id, so a missing delegate falls back to the broadcast id.
         */
        fun statsVideoId(): String = videoId?.ifBlank { null } ?: broadcastId
    }

    // ---- Per-request failure handling ----

    enum class FailureAction {
        /** 401: the next poll re-mints a fresh token — keep polling. */
        RETRY_WITH_FRESH_TOKEN,
        /** 403 quotaExceeded: slow bounded retry, keep cached values, mark stale. */
        SLOW_RETRY_KEEP_CACHE,
        /** 403 insufficient permissions: STOP polling — retrying can never succeed. */
        STOP_PERMISSIONS,
        /** 404: the broadcast is not (yet) visible — bounded recovery retry. */
        RECOVERY_RETRY,
        /** Transport failure: retain cache, ordinary backoff. */
        KEEP_CACHE_BACKOFF
    }

    /**
     * Maps one failed request outcome to the polling reaction. Distinct
     * causes NEVER share a message: quota exhaustion is not a permission
     * denial, and neither is a missing broadcast.
     */
    fun failureAction(httpCode: Int, reason: String): FailureAction = when {
        httpCode == 401 -> FailureAction.RETRY_WITH_FRESH_TOKEN
        httpCode == 403 && reason == "quotaExceeded" -> FailureAction.SLOW_RETRY_KEEP_CACHE
        httpCode == 403 -> FailureAction.STOP_PERMISSIONS
        httpCode == 404 -> FailureAction.RECOVERY_RETRY
        else -> FailureAction.KEEP_CACHE_BACKOFF
    }

    fun failureMessage(action: FailureAction): String = when (action) {
        FailureAction.RETRY_WITH_FRESH_TOKEN ->
            "YouTube sign-in refreshed — reconnecting the dashboard…"
        FailureAction.SLOW_RETRY_KEEP_CACHE ->
            "YouTube API quota is exhausted for today. The dashboard keeps the " +
                "last values and retries every few minutes; the stream is unaffected."
        FailureAction.STOP_PERMISSIONS ->
            "The YouTube grant doesn't allow reading this broadcast's statistics. " +
                "Re-link the account accepting the YouTube permission."
        FailureAction.RECOVERY_RETRY ->
            "YouTube hasn't published this broadcast's statistics yet — retrying…"
        FailureAction.KEEP_CACHE_BACKOFF ->
            "Can't reach YouTube right now — showing the last values."
    }

    // ---- Session quota ledger ----

    /**
     * Session-level accounting of accepted local reservations for
     * attempted YouTube Data API requests, using documented unit-cost
     * estimates. Displayed as "YouTube API estimate: ~N units this session"; this
     * is not a Google project-usage receipt. OAuth token mints/refreshes
     * ride Play services and cost NO Data API quota — never counted.
     */
    class SessionLedger {
        /**
         * Documented cost estimates (units per request; Google for
         * Developers Quota Calculator checked 2026-12-15): Live
         * Streaming control methods cost ONE unit each, chat list costs
         * five, and chat insert costs twenty. videos.update /
         * thumbnails.set keep their separate 50.
         */
        object Costs {
            const val CHANNELS_LIST = 1
            const val LIVE_BROADCASTS_LIST = 1
            const val LIVE_STREAMS_LIST = 1
            const val VIDEOS_LIST = 1
            const val CHAT_LIST = 5
            const val CHAT_INSERT = 20
            const val VIDEOS_UPDATE = 50
            const val THUMBNAILS_SET = 50
            const val LIVE_STREAMS_INSERT = 1
            const val LIVE_BROADCASTS_INSERT = 1
            const val LIVE_BROADCASTS_BIND = 1
            const val LIVE_BROADCASTS_TRANSITION = 1
        }

        data class MethodStat(
            val requests: Int = 0,
            val units: Int = 0,
            val lastSuccessMs: Long = 0L,
            val lastFailureMs: Long = 0L,
            /** Caller-provided tag for the last reservation (e.g. result or source). */
            val lastCause: String = "",
            /** Locally refused before transport; never included in [requests] or [units]. */
            val localRefusals: Int = 0
        )

        private val lock = Any()
        private val methods = LinkedHashMap<String, MethodStat>()

        /** Record one accepted local reservation for an attempted request. */
        fun record(
            method: String,
            cost: Int,
            ok: Boolean,
            nowMs: Long,
            cause: String = ""
        ) {
            synchronized(lock) {
                val prev = methods[method] ?: MethodStat()
                methods[method] = prev.copy(
                    requests = prev.requests + 1,
                    units = prev.units + cost,
                    lastSuccessMs = if (ok) nowMs else prev.lastSuccessMs,
                    lastFailureMs = if (ok) prev.lastFailureMs else nowMs,
                    lastCause = cause.ifBlank { prev.lastCause }
                )
            }
        }

        /** Record a local guardrail refusal without treating it as a request or quota cost. */
        fun localRefusal(method: String) {
            require(method.isNotBlank())
            synchronized(lock) {
                val prev = methods[method] ?: MethodStat()
                methods[method] = prev.copy(localRefusals = prev.localRefusals + 1)
            }
        }

        fun totalLocalRefusals(): Int = synchronized(lock) {
            methods.values.sumOf { it.localRefusals }
        }

        /** Total estimated units this session (never an invented exact bill). */
        fun totalUnits(): Int = synchronized(lock) {
            methods.values.sumOf { it.units }
        }

        fun totalRequests(): Int = synchronized(lock) {
            methods.values.sumOf { it.requests }
        }

        fun stat(method: String): MethodStat? = synchronized(lock) { methods[method] }

        /** The small dashboard line. */
        fun toDisplay(): String = "YouTube API estimate: ~${totalUnits()} units this session"

        fun snapshot(): Map<String, MethodStat> = synchronized(lock) { methods.toMap() }
    }

    /**
     * Device-reported DAILY quota estimate across the coordinated
     * persisted day guardrails — the chat provider's ledger AND the
     * direct control-plane and viewer-stats ledgers (all
     * ChatQuotaLedger day buckets, persisted per PACIFIC midnight —
     * Google's reset boundary) — plus session-ledger units that live
     * outside those guardrails (Studio discovery's
     * liveBroadcasts.list).
     *
     * This is an ESTIMATE built from MGS's own ledgers, for honest
     * display ("today ≈ N units, device estimate"). It is NEVER a
     * Cloud Console measurement: the real bill is whatever Google
     * reports for the credential's project, which may include OTHER
     * apps sharing that project. Stale day buckets contribute zero.
     */
    fun combinedDailyUnits(
        chatLedgerEncoded: String?,
        directLedgerEncoded: String?,
        nowMs: Long,
        discoveryUnits: Int = 0,
        directStatsLedgerEncoded: String? = null
    ): Int {
        val chat = ChatQuotaLedger.decode(chatLedgerEncoded)?.spentAt(nowMs) ?: 0
        val direct = ChatQuotaLedger.decode(directLedgerEncoded)?.spentAt(nowMs) ?: 0
        val stats = ChatQuotaLedger.decode(directStatsLedgerEncoded)?.spentAt(nowMs) ?: 0
        return chat + direct + stats + discoveryUnits.coerceAtLeast(0)
    }
}
