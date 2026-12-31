package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.direct.YouTubeDirectApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * L2 YouTube live-chat provider (official Data API v3, Play-services
 * authorization, quota-ledgered receive). One daemon worker owns the
 * wire; callers ([start]/[stop]/[queueSend]/[retrySend]) are
 * non-blocking and never throw. All HTTP goes through the injected
 * [transport] (fakes in tests); access tokens come from [tokens]
 * (Play services silently re-mints after the first grant — nothing
 * token-shaped is persisted anywhere); quota spend persists via
 * [quotaStore] when supplied.
 *
 * Lifecycle: [beginLink] arms a link attempt (the UI opens
 * [YouTubeAuthActivity]: account picker + consent, first grant
 * only) → [onInteractiveGrant] authorizes → [start] resolves the
 * active broadcast's liveChatId and receives through gRPC StreamList
 * by default. Transient failures retry boundedly, and a documented normal
 * short-lived server close moves to quota-paced REST fallback; REST-only and
 * fallback polling honor the server interval and impose a 180-second local
 * minimum. Hourly
 * renewal is silent (no UI) and reopens transport when its token changes.
 * Quota errors are terminal-for-the-day (ERROR + halt); missing
 * broadcasts use a bounded recovery cadence; an ended stream (offlineAt)
 * halts as ERROR. [stop] fails the outbox as stopped
 * and reports DISCONNECTED. A halted worker is resurrectable: a
 * fresh grant restarts the loop ([ensureWorker]).
 *
 * Stuck-guard: an armed link that no grant/denial/failure completes
 * within [LINK_TIMEOUT_MS] fails itself ([linkWaitExpired]) so the
 * worker can never post CONNECTING forever — every surface
 * (Settings, Stream, overlay, Scenes) falls back to an honest
 * AUTH REQUIRED with a retry. A late grant still wins (the grant
 * callbacks overwrite Failed unconditionally).
 *
 * Batch 2d session window: [bindSessionMode] tells the worker what
 * the live RTMP session feeds. A custom-only window parks
 * broadcast resolution with an honest state and zero quota (no
 * `mine=true` spin for a session that cannot carry YouTube chat);
 * the park gates resolution only — a live chat keeps polling, and
 * stop/start cycles preserve the mode so a revive mid-session
 * re-parks instead of resolving. Null (or never bound) is legacy
 * behavior: resolve unconditionally.
 */
class YouTubeChatProvider(
    private val transport: HttpTransport,
    private val tokens: YouTubeTokenSupplier,
    private val quotaStore: ChatQuotaStore? = null,
    private val dayCap: Int = YouTubeChatApi.DEFAULT_DAY_CAP,
    private val linkTimeoutMs: Long = LINK_TIMEOUT_MS,
    /**
     * User-selected freshness for REST message polling: 20 s default,
     * with 5/30/60 s options. REST-only and fallback waits also have the
     * coordinator's 180 s quota floor, so these preferences cannot make
     * REST poll faster than once every three minutes. gRPC StreamList is
     * not paced by this preference; see [YouTubeChatApi.effectivePollDelayMs].
     */
    private val chatFreshnessMs: Long = YouTubeChatApi.FRESHNESS_DEFAULT_MS,
    private val stream: YouTubeChatStream? = null,
    private val networkChanges: ChatNetworkChangeSource = ChatNetworkChangeSource.NONE
) : LinkableChatProvider, SessionAwareChatProvider {
    override val id: ChatProviderId = ChatProviderId.YOUTUBE
    override val maxTextChars: Int = YouTubeChatApi.MAX_TEXT_CHARS

    @Volatile
    override var authState: ChatDeviceAuth.State = ChatDeviceAuth.State.Idle
        private set

    @Volatile
    private var running = false

    @Volatile
    private var worker: Thread? = null
    private val workerGeneration = AtomicLong(0L)
    @Volatile private var workerRunGeneration: Long = -1L

    @Volatile
    private var hostRef: ChatSessionHost? = null

    @Volatile
    private var linkArmed = false

    /**
     * True after an explicit [unlink] until the user arms a new
     * link. A disconnected account must NOT be silently re-granted:
     * Play services happily re-mints the same scopes with no prompt,
     * so without this the worker reconnected itself seconds after
     * "disconnect" (and the revoke raced it). Cold starts keep the
     * silent resume; only an intentional disconnect sets this.
     */
    @Volatile
    private var silentAuthSuppressed = false

    /** Once-per-episode latch for the "disconnected" guidance line. */
    @Volatile
    private var disconnectedPosted = false

    /**
     * Wall-ms when the current link armed (0 = none). Written with
     * [linkArmed] under [linkLock]; the worker reads it for the
     * [linkWaitExpired] stuck-guard.
     */
    @Volatile
    private var linkArmedAtMs = 0L

    /** Send spacing + burst guard (quota protection; worker thread only). */
    private var limiter: ChatRateLimiter = ChatRateLimiter.youtube()

    /**
     * Cached own-channel title (memory only). Nulled on every fresh
     * grant and on unlink so an account switch can never show a stale
     * name; the worker refetches it once per grant.
     */
    @Volatile
    private var identityTitle: String? = null

    /**
     * Guards the (authState, linkArmed) pair: mutators write both
     * under it, the worker snapshots both under it. Two separate
     * volatiles would tear (worker observing cleared-armed with
     * pre-grant Idle → a bogus "link your account" error mid-link).
     * UI reads of authState stay lock-free (a tick-stale read is
     * harmless there).
     */
    private val linkLock = Any()
    private val bindingLock = Any()
    // A response started before unlink/account change must never reinstall a grant.
    private var authGeneration = 0L
    private var disconnectGeneration = 0L

    /** OAuth UI completion ticket; disconnect invalidates even a later re-link. */
    fun interactiveGeneration(): Long = synchronized(linkLock) { disconnectGeneration }

    private val sendSeq = AtomicLong(0L)
    private val outbox = ConcurrentHashMap<String, ChatSend>()
    private val requestLedger = YouTubeApiRequestLedger()
    private val sessionQuotaGuard = ChatSessionQuotaGuard()
    private val messageDeduplicator = ChatMessageDeduplicator()
    private val transportCoordinator = YouTubeChatTransportCoordinator(grpcAvailable = stream != null)
    private val networkRegistrationLock = Any()
    @Volatile private var networkRegistration: AutoCloseable? = null
    private val networkGeneration = AtomicLong(0L)
    private val grpcRequestPending = AtomicBoolean(false)

    @Volatile
    private var ledger: ChatQuotaLedger = ChatQuotaLedger()

    private data class ReceiveFence(
        val bindingVersion: Long,
        val authGeneration: Long,
        val networkGeneration: Long,
        val workerGeneration: Long
    )

    private sealed interface ReceiveStep {
        data object Continue : ReceiveStep
        data object Halt : ReceiveStep
        data class Page(
            val outcome: YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>,
            val transport: YouTubeChatTransportCoordinator.ReceiveTransport,
            val grpcFailureAction: YouTubeChatTransportCoordinator.FailureAction? = null
        ) : ReceiveStep
    }

    /** Test/diagnostic snapshots contain counters only, never account or message data. */
    internal fun transportSnapshot(elapsedMs: Long): YouTubeChatTransportCoordinator.Snapshot =
        transportCoordinator.snapshot(elapsedMs)

    internal fun apiRequestSnapshot(): YouTubeApiRequestLedger.Snapshot = requestLedger.snapshot()

    /**
     * Batch 2d session window (null = no session info = resolve
     * unconditionally). Written from the manager executor, read by
     * the worker; deliberately NOT cleared by [stop] — the mode
     * belongs to the RTMP session (the service clears it at
     * session stop), so a revive mid-session re-parks.
     */
    @Volatile
    private var sessionMode: ChatSessionMode? = null

    /** Monotonic fence for every session-mode change, including non-Direct YouTube legs. */
    @Volatile
    private var chatBindingVersion: Long = 0L

    /**
     * True when the LAST resolve returned "signed in, nothing live"
     * (Ok with a blank chat id) — the only case the idle resolution
     * cadence applies to. Recoverable resolve errors keep the fast
     * reconnect ladder so auth renewal and transport blips recover
     * promptly (and the provider tests drive those flows without
     * waiting minutes). Single worker thread — no races.
     */
    private var lastResolveWasEmpty = false

    /** Worker-thread-only: the park line posts once per episode. */
    private var parkPosted = false

    /**
     * Bind the live session window. A changed binding invalidates the
     * current response fence and wakes the worker to resolve the new
     * session immediately; the interrupt is a wake/recheck signal, not
     * a request to stop the worker.
     */
    override fun bindSessionMode(mode: ChatSessionMode?) {
        var changed = false
        synchronized(bindingLock) {
            if (sessionMode != mode) {
                sessionMode = mode
                sessionQuotaGuard.bind(mode?.startedWallMs)
                chatBindingVersion += 1L
                changed = true
            }
        }
        if (changed) {
            cancelReceiveStream(markUnknown = true)
            transportCoordinator.resetForNewBinding()
            messageDeduplicator.clear()
            try { worker?.interrupt() } catch (_: Exception) { }
            hostRef?.let { postTransportTelemetry(it, safeElapsedNow(it)) }
        }
    }

    private fun currentFence(bindingVersion: Long, runGeneration: Long): ReceiveFence = ReceiveFence(
        bindingVersion = bindingVersion,
        authGeneration = synchronized(linkLock) { authGeneration },
        networkGeneration = networkGeneration.get(),
        workerGeneration = runGeneration
    )

    private fun isCurrent(fence: ReceiveFence): Boolean =
        running && Thread.currentThread() === worker &&
            workerGeneration.get() == fence.workerGeneration &&
            chatBindingVersion == fence.bindingVersion &&
            synchronized(linkLock) { authGeneration == fence.authGeneration } &&
            networkGeneration.get() == fence.networkGeneration

    private fun safeElapsedNow(host: ChatSessionHost): Long = try {
        host.elapsedMs()
    } catch (_: Exception) {
        0L
    }

    private fun postTransportTelemetry(host: ChatSessionHost, nowMs: Long) {
        try {
            val snapshot = transportCoordinator.snapshot(nowMs)
            val mode = when (snapshot.mode) {
                YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> "gRPC streamList"
                YouTubeChatTransportCoordinator.ReceiveTransport.REST -> "REST list fallback"
                YouTubeChatTransportCoordinator.ReceiveTransport.WAIT -> "waiting"
            }
            host.postNote(id, "chat_transport", mode)
            host.postNote(
                id,
                "chat_transport_metrics",
                "grpcOpens=${snapshot.grpcOpenAttempts},grpcPages=${snapshot.grpcPages}," +
                    "grpcFailures=${snapshot.grpcFailures},restRequests=${snapshot.restRequests}," +
                    "restResponses=${snapshot.restResponses},restFailures=${snapshot.restFailures}," +
                    "restPages=${snapshot.restPaginationResponses}," +
                    "fallbacks=${snapshot.fallbackTransitions},fallbackMs=${snapshot.fallbackDurationMs}," +
                    "restPaused=${snapshot.restPausedForQuota},grpcUnsupported=${snapshot.grpcUnsupported}," +
                    "grpcConsecutiveFailures=${snapshot.consecutiveGrpcFailures}," +
                    "recoveryProbeFailures=${snapshot.recoveryProbeFailures}," +
                    "networkChanges=${snapshot.networkChanges},authRetries=${snapshot.authRetries}," +
                    "staleIgnored=${snapshot.staleResponsesIgnored},streamEnds=${snapshot.streamTerminations}"
            )
            postApiRequestTelemetry(host)
        } catch (_: Exception) {
        }
    }

    private fun postApiRequestTelemetry(host: ChatSessionHost) {
        try {
            val snapshot = requestLedger.snapshot()
            val budget = sessionQuotaGuard.snapshot()
            host.postNote(
                id,
                "api_request_ledger",
                "reservations=${snapshot.reservations},estimatedUnits=${snapshot.estimatedUnits}," +
                    "abandoned=${snapshot.abandonedReservations},attempts=${snapshot.transportAttempts}," +
                    "responses=${snapshot.observedResponses}," +
                    "ambiguous=${snapshot.ambiguousAttempts},pendingReservations=${snapshot.pendingReservations}," +
                    "pendingAttempts=${snapshot.pendingAttempts},localRefusals=${snapshot.localRefusals}," +
                    "externallyConfirmed=${snapshot.externallyConfirmedRequests}," +
                    "sessionActive=${budget.active},sessionUnits=${budget.estimatedReservedUnits}," +
                    "sessionTarget=${budget.plannedTargetUnits},sessionHardLimit=${budget.hardLimitUnits}," +
                    "sessionSafetyHeadroom=${budget.safetyHeadroomUnits}," +
                    "sessionRecoveryUnits=${budget.recoveryOrUserActionUnits}," +
                    "sessionTargetRefusals=${budget.targetRefusals}," +
                    "sessionHardRefusals=${budget.hardLimitRefusals}," +
                    "dailyRefusals=${budget.dailyGuardRefusals}"
            )
        } catch (_: Exception) {
        }
    }

    private fun reserveApi(
        method: String,
        cost: Int,
        priority: ChatSessionQuotaGuard.Priority = ChatSessionQuotaGuard.Priority.ROUTINE
    ): ChatSessionQuotaGuard.Result {
        val result = sessionQuotaGuard.reserve(sessionMode?.startedWallMs, cost, priority) {
            spendQuota(cost) != null
        }
        if (result == ChatSessionQuotaGuard.Result.ACCEPTED) {
            requestLedger.reservationAccepted(method, cost)
        } else {
            requestLedger.localRefusal(method)
            hostRef?.let { host ->
                try { host.postNote(id, "chat_quota_refusal", "$method:${quotaRefusalReason(result)}") } catch (_: Exception) { }
            }
        }
        hostRef?.let(::postApiRequestTelemetry)
        return result
    }

    private fun quotaRefusalReason(result: ChatSessionQuotaGuard.Result): String = when (result) {
        ChatSessionQuotaGuard.Result.ACCEPTED -> "accepted"
        ChatSessionQuotaGuard.Result.DAILY_GUARD_REFUSAL ->
            "daily local estimate guardrail refused before transport"
        ChatSessionQuotaGuard.Result.SESSION_TARGET_REFUSAL ->
            "session planning target ${sessionQuotaGuard.plannedTargetUnits} estimated units reached"
        ChatSessionQuotaGuard.Result.SESSION_HARD_LIMIT_REFUSAL ->
            "session safety limit ${sessionQuotaGuard.hardLimitUnits} estimated units reached"
    }

    private fun requestStarted(method: String) {
        requestLedger.requestStarted(method)
        hostRef?.let(::postApiRequestTelemetry)
    }

    private fun abandonReservation(method: String) {
        try { requestLedger.reservationAbandoned(method) } catch (_: IllegalStateException) { return }
        hostRef?.let(::postApiRequestTelemetry)
    }

    private fun observeOutcome(method: String, outcome: YouTubeChatApi.ApiOutcome<*>) {
        when (outcome) {
            is YouTubeChatApi.ApiOutcome.Ok -> requestLedger.responseObserved(method, success = true)
            is YouTubeChatApi.ApiOutcome.Error -> requestLedger.responseObserved(method, success = false)
            YouTubeChatApi.ApiOutcome.TransportFailed -> requestLedger.attemptOutcomeUnknown(method)
        }
        hostRef?.let(::postApiRequestTelemetry)
    }

    private fun completeGrpcOutcome(outcome: YouTubeChatApi.ApiOutcome<*>?) {
        if (!grpcRequestPending.compareAndSet(true, false)) return
        if (outcome == null || outcome is YouTubeChatApi.ApiOutcome.TransportFailed) {
            requestLedger.attemptOutcomeUnknown("liveChatMessages.streamList")
        } else {
            requestLedger.responseObserved(
                "liveChatMessages.streamList",
                success = outcome is YouTubeChatApi.ApiOutcome.Ok
            )
        }
        hostRef?.let(::postApiRequestTelemetry)
    }

    private fun cancelReceiveStream(markUnknown: Boolean, invalidateCoordinator: Boolean = false) {
        if (markUnknown) completeGrpcOutcome(null)
        if (invalidateCoordinator) transportCoordinator.transportInvalidated(
            hostRef?.let(::safeElapsedNow) ?: System.nanoTime() / 1_000_000L
        )
        try { stream?.close() } catch (_: Exception) { }
        try { transport.cancelActiveRequests() } catch (_: Exception) { }
    }

    private fun ensureNetworkListener() {
        synchronized(networkRegistrationLock) {
            if (networkRegistration != null) return
            networkRegistration = try {
                networkChanges.register {
                    if (!running) return@register
                    networkGeneration.incrementAndGet()
                    val host = hostRef
                    val now = host?.let(::safeElapsedNow) ?: System.nanoTime() / 1_000_000L
                    transportCoordinator.networkChanged(now)
                    cancelReceiveStream(markUnknown = true)
                    try { worker?.interrupt() } catch (_: Exception) { }
                    if (host != null) postTransportTelemetry(host, now)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun closeNetworkListener() {
        val registration = synchronized(networkRegistrationLock) {
            networkRegistration.also { networkRegistration = null }
        }
        try { registration?.close() } catch (_: Exception) { }
    }

    override fun start(host: ChatSessionHost) {
        try {
            hostRef = host
            if (running) {
                // Resurrect a halted worker (quota/auth/ended
                // halts stop the loop but keep running=true).
                ensureNetworkListener()
                ensureWorker()
                return
            }
            // No token resume: the grant lives in the user's Google
            // account, and the worker silently re-authorizes.
            running = true
            ensureNetworkListener()
            host.postState(id, ChatConnectionState.CONNECTING)
            ensureWorker()
        } catch (_: Exception) {
            running = false
            try {
                host.postState(id, ChatConnectionState.ERROR, "Couldn't start YouTube chat.")
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Spawn the worker loop unless one is alive (idempotent — safe
     * from start(), beginLink(), and grant callbacks). A loop that
     * halted itself on a permanent API error left `running` true
     * with no worker, so every surface's periodic startAll() heals
     * it as soon as the cause is fixed.
     */
    @Synchronized
    private fun ensureWorker() {
        try {
            val host = hostRef ?: return
            val current = worker
            val activeRun = workerGeneration.get()
            if (current?.isAlive == true) {
                if (running && workerRunGeneration == activeRun) {
                    parkPosted = false
                    return
                }
                // A prior run can still be unwinding from a blocking HTTP call. Do not
                // start a second owner of the stream; its finally block starts the
                // current generation after it exits.
                try { current.join(1_000L) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                if (current.isAlive) return
            }
            running = true
            // Every worker owns a distinct generation. Responses from a stopped or
            // replaced worker are discarded before they can publish or mutate tokens.
            val generation = workerGeneration.incrementAndGet()
            parkPosted = false
            val thread = Thread({
                try {
                    runLoop(host, generation)
                } finally {
                    if (workerGeneration.get() == generation) cancelReceiveStream(
                        markUnknown = true, invalidateCoordinator = true
                    )
                    if (worker === Thread.currentThread()) {
                        worker = null
                        workerRunGeneration = -1L
                    }
                    if (running && workerGeneration.get() != generation) ensureWorker()
                }
            }, "mgs-yt-chat")
            thread.isDaemon = true
            workerRunGeneration = generation
            worker = thread
            thread.start()
            crashCrumb("chat worker started")
        } catch (_: Exception) {
        }
    }

    override fun stop() {
        running = false
        workerGeneration.incrementAndGet()
        networkGeneration.incrementAndGet()
        closeNetworkListener()
        cancelReceiveStream(markUnknown = true, invalidateCoordinator = true)
        try {
            worker?.interrupt()
        } catch (_: Exception) {
        }
        val stoppedWorker = worker
        try {
            stoppedWorker?.join(2_000L)
        } catch (_: Exception) {
        }
        if (stoppedWorker != null && !stoppedWorker.isAlive && worker === stoppedWorker) {
            worker = null
            workerRunGeneration = -1L
        }
        val host = hostRef
        hostRef = null
        for (entry in outbox.values) {
            if (entry.state == ChatSendState.QUEUED || entry.state == ChatSendState.SENDING) {
                val failed = entry.copy(state = ChatSendState.FAILED, error = "Stopped.")
                outbox[entry.localId] = failed
                try {
                    host?.postSend(failed)
                } catch (_: Exception) {
                }
            }
        }
        try {
            host?.postState(id, ChatConnectionState.DISCONNECTED)
        } catch (_: Exception) {
        }
    }

    override fun queueSend(text: String): String {
        val localId = "yt-" + sendSeq.incrementAndGet()
        try {
            val safe = ChatModelLimits.sanitizeText(text, maxTextChars)
            if (safe.isEmpty()) {
                outbox[localId] = ChatSend(localId, id, "", ChatSendState.FAILED, error = "Empty.")
            } else {
                outbox[localId] = ChatSend(localId, id, safe, ChatSendState.QUEUED)
            }
        } catch (_: Exception) {
            outbox[localId] = ChatSend(localId, id, "", ChatSendState.FAILED, error = "Couldn't queue.")
        }
        return localId
    }

    override fun retrySend(localId: String) {
        try {
            val entry = outbox[localId] ?: return
            if (entry.state != ChatSendState.FAILED) return
            if (entry.text.isEmpty()) return
            outbox[localId] = entry.copy(state = ChatSendState.QUEUED, error = null)
        } catch (_: Exception) {
        }
    }

    /**
     * Arm a link attempt (no-op while linked or one pends). The UI
     * opens [YouTubeAuthActivity] next; the grant lands in
     * [onInteractiveGrant]. Safe on any thread (never blocks). The
     * arm carries a timestamp: an attempt nobody completes within
     * [linkTimeoutMs] fails itself (see [linkWaitExpired]) instead
     * of posting CONNECTING forever.
     */
    override fun beginLink() {
        try {
            synchronized(linkLock) {
                if (authState is ChatDeviceAuth.State.Authorized) return
                if (linkArmed) return
                authGeneration += 1
                silentAuthSuppressed = false
                disconnectedPosted = false
                authState = ChatDeviceAuth.State.Idle
                linkArmed = true
                linkArmedAtMs = transport.wallMs()
            }
            ensureWorker()
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
            synchronized(linkLock) {
                authState = ChatDeviceAuth.State.Failed("Couldn't start linking.")
            }
        }
    }

    /** Track the newest token in the shared supplier (disconnect revokes it). */
    fun rememberToken(accessToken: String) {
        try {
            tokens.rememberToken(accessToken)
        } catch (_: Exception) {
        }
    }

    /** Interactive grant completed (account picker + consent UI). */
    fun onInteractiveGrant(accessToken: String, expectedGeneration: Long? = null) {
        try {
            if (accessToken.isBlank()) {
                onInteractiveFailed("Google sign-in returned no token.")
                return
            }
            synchronized(linkLock) {
                // An OAuth UI result may arrive after the user disconnected.
                if (silentAuthSuppressed ||
                    (expectedGeneration != null && expectedGeneration != disconnectGeneration)) return
                authGeneration += 1
                rememberToken(accessToken)
                silentAuthSuppressed = false
                disconnectedPosted = false
                linkArmed = false
                linkArmedAtMs = 0L
                identityTitle = null
                authState = ChatDeviceAuth.State.Authorized(
                    ChatDeviceAuth.Tokens(
                        accessToken = accessToken,
                        // Null refresh is the convention for
                        // Play-services-managed grants: renewal is a
                        // silent re-authorize, never a token call.
                        refreshToken = null,
                        accessExpiresAtMs = transport.wallMs() + TOKEN_SOFT_TTL_MS
                    )
                )
            }
            // Revoke any in-flight work fenced to the previous account before
            // the worker can issue a request with the newly installed grant.
            cancelReceiveStream(markUnknown = true)
            ensureWorker()
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
            synchronized(linkLock) {
                authState = ChatDeviceAuth.State.Failed("Couldn't complete sign-in.")
            }
        }
    }

    /** User cancelled or denied in the Google consent UI. */
    fun onInteractiveDenied(reason: String, expectedGeneration: Long? = null) {
        try {
            synchronized(linkLock) {
                if (silentAuthSuppressed ||
                    (expectedGeneration != null && expectedGeneration != disconnectGeneration)) return
                linkArmed = false
                linkArmedAtMs = 0L
                authState = ChatDeviceAuth.State.Denied(
                    if (reason.isBlank()) "Sign-in was cancelled." else reason
                )
            }
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
        }
    }

    /** Interactive grant failed (no Play services, network, …). */
    fun onInteractiveFailed(reason: String, expectedGeneration: Long? = null) {
        try {
            synchronized(linkLock) {
                if (silentAuthSuppressed ||
                    (expectedGeneration != null && expectedGeneration != disconnectGeneration)) return
                linkArmed = false
                linkArmedAtMs = 0L
                authState = ChatDeviceAuth.State.Failed(
                    if (reason.isBlank()) "Google sign-in failed — tap LINK to retry." else reason
                )
            }
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Forget the grant (in-memory token dropped, state idle) and
     * WAKE the worker so the new Idle state is observed at once.
     *
     * The wake matters: every UI "disconnect" disables the provider
     * too, but a surface that only unlinks (or a re-link issued while
     * the worker sat in its 30s idle park) used to keep the old
     * CONNECTING/reason on screen until the next unrelated tick —
     * reading as "disconnect/reconnect doesn't work". Interrupt is
     * the loop's documented wake signal (see [sleepInterruptibly]).
     */
    override fun unlink() {
        try {
            val stale = synchronized(linkLock) {
                val current = (authState as? ChatDeviceAuth.State.Authorized)?.tokens?.accessToken
                authGeneration += 1
                disconnectGeneration += 1
                silentAuthSuppressed = true
                outbox.clear()
                linkArmed = false
                linkArmedAtMs = 0L
                identityTitle = null
                authState = ChatDeviceAuth.State.Idle
                current
            }
            cancelReceiveStream(markUnknown = true)
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
            // Best-effort REVOKE off-thread: a bare cache drop would
            // let Play services silently re-mint the same grant on
            // the next start, so the account reconnected itself
            // after "disconnect". Revoking keeps the disconnect real.
            //
            // Capture the exact old token above. A delayed revoke must not
            // claim a token from a subsequent link/account switch.
            // Revoke precedes cache drop for suppliers using the legacy seam.
            Thread({
                try {
                    tokens.revokeGrant(stale)
                } catch (_: Exception) {
                }
                try {
                    // Suppliers without a revoke implementation still
                    // get the classic cache drop.
                    if (!stale.isNullOrBlank()) tokens.dropCached(stale)
                } catch (_: Exception) {
                }
            }, "mgs-yt-unlink").apply { isDaemon = true; start() }
        } catch (_: Exception) {
            synchronized(linkLock) {
                authState = ChatDeviceAuth.State.Idle
            }
        }
    }

    private fun grpcFailureKind(error: YouTubeChatApi.ApiError): YouTubeChatTransportCoordinator.FailureKind = when {
        error.reason == "stream_SERVER_CLOSED" -> YouTubeChatTransportCoordinator.FailureKind.SERVER_CLOSED
        error.isAuth() -> YouTubeChatTransportCoordinator.FailureKind.AUTH
        error.isQuota() -> YouTubeChatTransportCoordinator.FailureKind.QUOTA
        error.code == 501 || error.reason == "stream_UNIMPLEMENTED" ->
            YouTubeChatTransportCoordinator.FailureKind.UNSUPPORTED
        error.isChatEnded() || error.isChatDisabled() || error.isChatNotFound() ||
            error.isNotFound() || isTerminalClientError(error) ->
            YouTubeChatTransportCoordinator.FailureKind.TERMINAL
        else -> YouTubeChatTransportCoordinator.FailureKind.TRANSIENT
    }

    private fun onGrpcFailure(
        host: ChatSessionHost,
        nowMs: Long,
        kind: YouTubeChatTransportCoordinator.FailureKind
    ): YouTubeChatTransportCoordinator.FailureAction {
        transportCoordinator.recordStreamTerminated()
        val wasFallback = transportCoordinator.snapshot(nowMs).fallbackActive
        val jitterWindow = if (wasFallback) {
            YouTubeChatTransportCoordinator.MAX_JITTER_MS
        } else {
            ChatBackoff.BASE_DELAY_MS
        }
        val jitter = try { (Math.random() * (jitterWindow + 1L)).toLong() } catch (_: Exception) { 0L }
        val action = transportCoordinator.grpcFailed(nowMs, kind, jitter)
        cancelReceiveStream(markUnknown = false)
        when (action) {
            YouTubeChatTransportCoordinator.FailureAction.USE_REST -> {
                try { host.postState(id, ChatConnectionState.RECONNECTING, "Using REST chat fallback.") } catch (_: Exception) { }
                postTransportTelemetry(host, nowMs)
            }
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC -> {
                try { host.postState(id, ChatConnectionState.RECONNECTING, "Chat stream interrupted; retrying.") } catch (_: Exception) { }
                postTransportTelemetry(host, nowMs)
            }
            else -> Unit // shared API error handler owns auth/quota/terminal user state
        }
        return action
    }

    private fun receivePage(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        chatId: String,
        pageToken: String?,
        fence: ReceiveFence
    ): ReceiveStep {
        val nowMs = safeElapsedNow(host)
        val plan = transportCoordinator.next(nowMs)
        return when (plan.transport) {
                YouTubeChatTransportCoordinator.ReceiveTransport.WAIT ->
                    return if (sleepInterruptibly(plan.waitMs)) ReceiveStep.Continue else ReceiveStep.Halt
                YouTubeChatTransportCoordinator.ReceiveTransport.GRPC -> {
                    val activeStream = stream ?: return ReceiveStep.Halt
                    if (!activeStream.open) {
                        val method = "liveChatMessages.streamList"
                        val reservation = reserveApi(
                            method, YouTubeChatApi.COST_CHAT_LIST,
                            ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION
                        )
                        if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
                            haltQuota(host, quotaRefusalReason(reservation))
                            return ReceiveStep.Halt
                        }
                        var attemptStarted = false
                        var startFailed = false
                        // Serialize the final fence check with session-mode replacement. If a
                        // mode change wins this lock, no stale StreamList RPC is opened; if the
                        // open wins, the replacement immediately closes that owned stream.
                        synchronized(bindingLock) {
                            if (isCurrent(fence)) {
                                requestStarted(method)
                                grpcRequestPending.set(true)
                                attemptStarted = true
                                try {
                                    transportCoordinator.grpcOpenAttemptStarted(nowMs)
                                    activeStream.start(tokens.accessToken, chatId, pageToken)
                                    try { host.postNote(id, "chat_transport", "gRPC streamList") } catch (_: Exception) { }
                                    try { host.postState(id, ChatConnectionState.CONNECTING) } catch (_: Exception) { }
                                } catch (_: Exception) {
                                    startFailed = true
                                }
                            }
                        }
                        if (!attemptStarted) {
                            abandonReservation(method)
                            return ReceiveStep.Continue
                        }
                        if (startFailed) {
                            completeGrpcOutcome(null)
                            val action = onGrpcFailure(
                                host, safeElapsedNow(host), YouTubeChatTransportCoordinator.FailureKind.TRANSIENT
                            )
                            if (action == YouTubeChatTransportCoordinator.FailureAction.HALT_QUOTA ||
                                action == YouTubeChatTransportCoordinator.FailureAction.HALT_TERMINAL
                            ) return ReceiveStep.Halt
                            return ReceiveStep.Continue
                        }
                        if (!isCurrent(fence)) {
                            completeGrpcOutcome(null)
                            transportCoordinator.recordStaleResponseIgnored()
                            cancelReceiveStream(markUnknown = true)
                            postTransportTelemetry(host, safeElapsedNow(host))
                            return ReceiveStep.Continue
                        }
                    }

                    val state = activeStream.connectionState
                    if (state == YouTubeChatStream.ConnectionState.READY) {
                        // Channel connectivity alone does not confirm that
                        // StreamList was accepted; only grpcPageReceived ends
                        // fallback or clears the open/retry deadline.
                        transportCoordinator.grpcConnectionReady()
                    }
                    val outcome = try {
                        activeStream.next(host.wallMs())
                    } catch (interrupted: InterruptedException) {
                        throw interrupted
                    } catch (_: Exception) {
                        YouTubeChatApi.ApiOutcome.TransportFailed
                    }
                    if (!isCurrent(fence)) {
                        if (outcome != null) {
                            completeGrpcOutcome(outcome)
                            transportCoordinator.recordStaleResponseIgnored()
                        }
                        cancelReceiveStream(markUnknown = true)
                        postTransportTelemetry(host, safeElapsedNow(host))
                        return ReceiveStep.Continue
                    }
                    if (outcome == null) {
                        val elapsed = safeElapsedNow(host)
                        when (activeStream.connectionState) {
                            YouTubeChatStream.ConnectionState.TRANSIENT_FAILURE,
                            YouTubeChatStream.ConnectionState.SHUTDOWN,
                            YouTubeChatStream.ConnectionState.CLOSED -> {
                                completeGrpcOutcome(null)
                                onGrpcFailure(host, elapsed, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
                            }
                            else -> if (transportCoordinator.grpcConnectionTimedOut(elapsed)) {
                                completeGrpcOutcome(null)
                                onGrpcFailure(host, elapsed, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
                            } else {
                                // A healthy but quiet live stream is not a failure and not a new request.
                                if (!sleepInterruptibly(50L)) return ReceiveStep.Halt
                            }
                        }
                        return ReceiveStep.Continue
                    }

                    when (outcome) {
                        is YouTubeChatApi.ApiOutcome.Ok -> {
                            completeGrpcOutcome(outcome)
                            val recovered = transportCoordinator.grpcPageReceived(safeElapsedNow(host))
                            if (recovered != null) postTransportTelemetry(host, safeElapsedNow(host))
                            return ReceiveStep.Page(outcome, YouTubeChatTransportCoordinator.ReceiveTransport.GRPC)
                        }
                        is YouTubeChatApi.ApiOutcome.Error -> {
                            completeGrpcOutcome(outcome)
                            val action = onGrpcFailure(host, safeElapsedNow(host), grpcFailureKind(outcome.error))
                            return if (action == YouTubeChatTransportCoordinator.FailureAction.USE_REST ||
                                action == YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC
                            ) ReceiveStep.Continue else ReceiveStep.Page(
                                outcome, YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, action
                            )
                        }
                        YouTubeChatApi.ApiOutcome.TransportFailed -> {
                            completeGrpcOutcome(outcome)
                            val action = onGrpcFailure(
                                host, safeElapsedNow(host), YouTubeChatTransportCoordinator.FailureKind.TRANSIENT
                            )
                            return if (action == YouTubeChatTransportCoordinator.FailureAction.USE_REST ||
                                action == YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC
                            ) ReceiveStep.Continue else ReceiveStep.Page(
                                outcome, YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, action
                            )
                        }
                    }
                }
                YouTubeChatTransportCoordinator.ReceiveTransport.REST -> {
                    // REST is either the configured transport or the bounded fallback. A failed
                    // gRPC probe has already closed its RPC before this branch is selected.
                    if (stream?.open == true) cancelReceiveStream(markUnknown = true)
                    val method = "liveChatMessages.list"
                    val reservation = reserveApi(method, YouTubeChatApi.COST_CHAT_LIST)
                    if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
                        if (reservation == ChatSessionQuotaGuard.Result.SESSION_TARGET_REFUSAL &&
                            transportCoordinator.canAttemptGrpcRecovery
                        ) {
                            transportCoordinator.pauseRestForQuota()
                            try {
                                host.postState(
                                    id, ChatConnectionState.RECONNECTING,
                                    "REST fallback paused at the ${sessionQuotaGuard.plannedTargetUnits}-unit session target; waiting for gRPC recovery."
                                )
                            } catch (_: Exception) { }
                            postTransportTelemetry(host, safeElapsedNow(host))
                            return ReceiveStep.Continue
                        }
                        haltQuota(host, quotaRefusalReason(reservation))
                        return ReceiveStep.Halt
                    }
                    if (!isCurrent(fence)) {
                        abandonReservation(method)
                        return ReceiveStep.Continue
                    }
                    requestStarted(method)
                    transportCoordinator.restRequestStarted()
                    val outcome = try {
                        YouTubeChatApi.listMessages(
                            transport, tokens.accessToken, chatId, pageToken, host.wallMs(),
                            isCurrent = { isCurrent(fence) }
                        )
                    } catch (_: Exception) {
                        YouTubeChatApi.ApiOutcome.TransportFailed
                    }
                    observeOutcome("liveChatMessages.list", outcome)
                    val elapsed = safeElapsedNow(host)
                    if (!isCurrent(fence)) {
                        transportCoordinator.recordStaleResponseIgnored()
                        postTransportTelemetry(host, elapsed)
                        return ReceiveStep.Continue
                    }
                    when (outcome) {
                        is YouTubeChatApi.ApiOutcome.Ok -> transportCoordinator.restResponseReceived(
                            elapsed, outcome.value.pollDelayMs, chatFreshnessMs,
                            hasNextPageToken = !outcome.value.nextPageToken.isNullOrBlank()
                        )
                        is YouTubeChatApi.ApiOutcome.Error -> transportCoordinator.restRequestFailed(
                            elapsed, ChatBackoff.delayFor(1)
                        )
                        YouTubeChatApi.ApiOutcome.TransportFailed -> transportCoordinator.restRequestFailed(
                            elapsed, ChatBackoff.delayFor(1)
                        )
                    }
                    postTransportTelemetry(host, elapsed)
                    return ReceiveStep.Page(outcome, YouTubeChatTransportCoordinator.ReceiveTransport.REST)
                }
        }
    }

    private fun runLoop(host: ChatSessionHost, runGeneration: Long) {
        var failures = 0
        var streamToken: String? = null
        var nextIdentityAttemptMs = 0L
        var liveChatId: String? = null
        var pageToken: String? = null
        var notFoundRetries = 0
        var seenBindingVersion = chatBindingVersion
        loadLedger()
        while (running && workerGeneration.get() == runGeneration && Thread.currentThread() === worker) {
            try {
                val currentBindingVersion = chatBindingVersion
                if (currentBindingVersion != seenBindingVersion) {
                    seenBindingVersion = currentBindingVersion
                    cancelReceiveStream(markUnknown = true)
                    transportCoordinator.resetForNewBinding()
                    messageDeduplicator.clear()
                    liveChatId = null
                    pageToken = null
                }
                val fence = currentFence(currentBindingVersion, runGeneration)

                // 1. Authorization (silent re-authorize; UI only for the first grant).
                val tokens = ensureAuthorized(host)
                if (!isCurrent(fence)) continue
                if (tokens == null) {
                    cancelReceiveStream(markUnknown = true)
                    continue
                }
                if (streamToken != tokens.accessToken) {
                    cancelReceiveStream(markUnknown = true, invalidateCoordinator = true)
                    streamToken = tokens.accessToken
                    nextIdentityAttemptMs = 0L
                    // The previous credential may have left REST behind its
                    // 180 s quota/freshness floor or gRPC behind an auth
                    // retry deadline. A fresh grant is a recovery boundary:
                    // make the next authorized request eligible immediately.
                    transportCoordinator.authenticationRecovered(safeElapsedNow(host))
                }

                // 1b. Channel identity for the "connected as" line (once per grant).
                if (identityTitle == null && safeElapsedNow(host) >= nextIdentityAttemptMs) {
                    nextIdentityAttemptMs = safeElapsedNow(host) + 600_000L
                    val title = tryIdentity(host, tokens, fence)
                    if (title != null && isCurrent(fence)) identityTitle = title
                }
                if (!isCurrent(fence)) continue

                // 2. Resolve the exact session chat (or the active channel chat when unbound).
                if (liveChatId == null) {
                    val resolvedChatId = ensureLiveChatId(host, tokens, fence)
                    if (!isCurrent(fence)) continue
                    liveChatId = resolvedChatId
                    if (liveChatId == null) {
                        val waited = if (sessionMode == null && lastResolveWasEmpty) {
                            sleepInterruptibly(ChatBackoff.IDLE_RESOLVE_DELAY_MS)
                        } else {
                            sleepBackoff(host, ++failures)
                        }
                        if (!waited) return
                        continue
                    }
                    failures = 0
                }
                if (!isCurrent(fence)) continue

                // 3. Outbox drain, then one coordinated receive step.
                drainOutbox(host, tokens, liveChatId!!, fence)
                if (!isCurrent(fence)) continue
                val received = when (val step = receivePage(host, tokens, liveChatId!!, pageToken, fence)) {
                    ReceiveStep.Continue -> continue
                    ReceiveStep.Halt -> return
                    is ReceiveStep.Page -> step
                }
                if (!isCurrent(fence)) {
                    transportCoordinator.recordStaleResponseIgnored()
                    postTransportTelemetry(host, safeElapsedNow(host))
                    continue
                }

                when (val page = received.outcome) {
                    is YouTubeChatApi.ApiOutcome.Ok -> {
                        failures = 0
                        notFoundRetries = 0
                        host.postState(id, ChatConnectionState.LIVE)
                        val safeChatId = liveChatId ?: continue
                        for (message in messageDeduplicator.filter(safeChatId, page.value.messages)) {
                            if (!isCurrent(fence)) break
                            host.postMessage(message)
                        }
                        if (!isCurrent(fence)) continue
                        pageToken = page.value.nextPageToken
                        host.postNote(id, "quota_spent", ledgerSpent().toString())
                        if (page.value.offline) {
                            if (received.transport == YouTubeChatTransportCoordinator.ReceiveTransport.GRPC) {
                                transportCoordinator.recordStreamTerminated()
                            }
                            host.postState(id, ChatConnectionState.ERROR, "The stream ended.")
                            return
                        }
                        // REST cadence is scheduled by the coordinator; gRPC has no polling loop.
                    }
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        cancelReceiveStream(markUnknown = true)
                        if (page.error.isQuota()) {
                            haltQuota(host, "YouTube quota exceeded for today.")
                            return
                        }
                        if (page.error.isAuth() && silentRenew(host)) {
                            failures = 0
                            continue
                        }
                        if (page.error.isAuth()) {
                            host.postState(id, ChatConnectionState.RECONNECTING, apiErrorLine(page.error))
                            val reason = (authState as? ChatDeviceAuth.State.Failed)?.reason
                                ?: "YouTube sign-in expired — relink."
                            host.postState(id, ChatConnectionState.ERROR, reason)
                            return
                        }
                        when (ChatRecoveryPolicy.forMessagesError(page.error, notFoundRetries)) {
                            ChatRecoveryPolicy.Action.RE_RESOLVE -> {
                                notFoundRetries += 1
                                liveChatId = null
                                pageToken = null
                                host.postState(id, ChatConnectionState.RECONNECTING,
                                    "Re-checking the YouTube live chat…")
                                if (!sleepInterruptibly(ChatRecoveryPolicy.reResolveDelayMs(notFoundRetries))) return
                                continue
                            }
                            ChatRecoveryPolicy.Action.GIVE_UP_NOT_FOUND -> {
                                host.postState(id, ChatConnectionState.ERROR,
                                    "The YouTube live chat was not found after several checks. " +
                                        "The broadcast may have ended or chat changed. " + apiErrorLine(page.error))
                                return
                            }
                            ChatRecoveryPolicy.Action.NOT_FOUND_UNEXPLAINED -> {
                                host.postState(id, ChatConnectionState.ERROR, apiErrorLine(page.error))
                                return
                            }
                            ChatRecoveryPolicy.Action.CHAT_ENDED -> {
                                host.postState(id, ChatConnectionState.ERROR, "The YouTube live chat ended.")
                                return
                            }
                            ChatRecoveryPolicy.Action.CHAT_DISABLED -> {
                                host.postState(id, ChatConnectionState.ERROR,
                                    "Live chat is disabled for this YouTube broadcast.")
                                return
                            }
                            ChatRecoveryPolicy.Action.PERMANENT_API_ERROR -> {
                                haltWithApiError(host, page.error)
                                return
                            }
                            else -> {
                                host.postState(id, ChatConnectionState.RECONNECTING, apiErrorLine(page.error))
                                if (!sleepBackoff(host, ++failures)) return
                            }
                        }
                    }
                    YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        cancelReceiveStream(markUnknown = true)
                        host.postState(id, ChatConnectionState.RECONNECTING, "Network blip.")
                        if (!sleepBackoff(host, ++failures)) return
                    }
                }
            } catch (_: InterruptedException) {
                if (!running || workerGeneration.get() != runGeneration) return
                continue
            } catch (_: Exception) {
                if (!running || workerGeneration.get() != runGeneration) return
                cancelReceiveStream(markUnknown = true, invalidateCoordinator = true)
                try {
                    host.postState(id, ChatConnectionState.RECONNECTING, "Retrying…")
                    if (!sleepBackoff(host, ++failures)) return
                } catch (_: Exception) {
                    return
                }
            }
        }
    }

    private fun ensureAuthorized(host: ChatSessionHost): ChatDeviceAuth.Tokens? {
        // Atomic snapshot: the grant callbacks rewrite the pair
        // together, so a torn read (fresh linkArmed=false with a
        // stale Idle) can't post a bogus "link your account" error.
        val state = synchronized(linkLock) { authState to linkArmed }
        when (val auth = state.first) {
            is ChatDeviceAuth.State.Authorized -> {
                if (ChatDeviceAuth.needsRefresh(auth.tokens, host.wallMs())) {
                    // Hourly silent renewal (no UI after first grant).
                    return if (silentRenew(host)) {
                        (authState as? ChatDeviceAuth.State.Authorized)?.tokens
                    } else {
                        null
                    }
                }
                return auth.tokens
            }
            is ChatDeviceAuth.State.CodeIssued -> {
                // Unreachable: this provider never issues device
                // codes (Twitch owns that state). Fail loud, not stuck.
                synchronized(linkLock) {
                    authState = ChatDeviceAuth.State.Failed("Restart linking (tap LINK).")
                }
                host.postState(id, ChatConnectionState.ERROR, "Restart linking (tap LINK).")
                sleepInterruptibly(IDLE_PARK_MS)
                return null
            }
            is ChatDeviceAuth.State.Idle -> {
                if (!state.second && silentAuthSuppressed) {
                    // Explicitly disconnected: do NOT silently
                    // re-grant (that would reconnect the account the
                    // user just removed). Wait for a real link. Post
                    // once per episode, not once per idle park.
                    if (!disconnectedPosted) {
                        disconnectedPosted = true
                        host.postState(
                            id, ChatConnectionState.ERROR,
                            "Link your YouTube account to read chat."
                        )
                    }
                    sleepInterruptibly(IDLE_PARK_MS)
                    return null
                }
                if (!state.second) {
                    // Cold start with a prior grant: one silent
                    // authorize (the grant survives restarts in the
                    // user's Google account — nothing stored here).
                    val generation = synchronized(linkLock) { authGeneration }
                    when (val silent = safeSilentAuth()) {
                        is SilentAuth.Granted -> {
                            val fresh = ChatDeviceAuth.Tokens(
                                silent.accessToken, null,
                                host.wallMs() + TOKEN_SOFT_TTL_MS
                            )
                            synchronized(linkLock) {
                                if (silentAuthSuppressed || generation != authGeneration) return null
                                rememberToken(silent.accessToken)
                                authState = ChatDeviceAuth.State.Authorized(fresh)
                            }
                            return fresh
                        }
                        is SilentAuth.NeedsInteraction -> {
                            // Re-read the arming flags AFTER the silent
                            // attempt, not from the snapshot taken
                            // before it. authorizeSilently() can block
                            // for a while, and a user (or the GO LIVE
                            // path) arming a link during that window
                            // must not be answered with "link your
                            // account" — that posted a bogus
                            // AUTH-REQUIRED on a healthy sign-in and
                            // would then sit in a 30 s park, which is
                            // exactly the "it connected but still says
                            // link" symptom. A grant landing here is
                            // picked up by the next iteration.
                            val armedNow = synchronized(linkLock) {
                                linkArmed to silentAuthSuppressed
                            }
                            if (!armedNow.first && !armedNow.second) {
                                host.postState(
                                    id, ChatConnectionState.ERROR,
                                    "Link your YouTube account to read chat."
                                )
                            }
                            // Short wake-up, not a long park: an armed
                            // link is waiting for the next iteration
                            // (and it is interruptible either way).
                            sleepInterruptibly(if (armedNow.first) LINK_WAIT_MS else IDLE_PARK_MS)
                            return null
                        }
                        is SilentAuth.Failed -> {
                            host.postState(id, ChatConnectionState.RECONNECTING, silent.reason)
                            sleepInterruptibly(RETRY_PARK_MS)
                            return null
                        }
                    }
                }
                if (linkWaitExpired(linkArmedAtMs, host.wallMs(), linkTimeoutMs)) {
                    // Nobody completed the attempt (sign-in UI lost,
                    // stalled, or never opened): fail it so every
                    // surface falls back to AUTH REQUIRED with a
                    // retry instead of CONNECTING forever. A grant
                    // landing later still wins (it overwrites Failed).
                    synchronized(linkLock) {
                        linkArmed = false
                        linkArmedAtMs = 0L
                        authState = ChatDeviceAuth.State.Failed(LINK_TIMEOUT_REASON)
                    }
                    host.postState(id, ChatConnectionState.ERROR, LINK_TIMEOUT_REASON)
                    sleepInterruptibly(IDLE_PARK_MS)
                    return null
                }
                host.postState(id, ChatConnectionState.CONNECTING, "Waiting for Google sign-in…")
                sleepInterruptibly(LINK_WAIT_MS)
                return null
            }
            is ChatDeviceAuth.State.Denied -> {
                host.postState(id, ChatConnectionState.ERROR, auth.reason)
                sleepInterruptibly(IDLE_PARK_MS)
                return null
            }
            is ChatDeviceAuth.State.Expired,
            is ChatDeviceAuth.State.Failed -> {
                val reason = (auth as? ChatDeviceAuth.State.Failed)?.reason
                host.postState(
                    id, ChatConnectionState.ERROR,
                    if (reason.isNullOrBlank()) {
                        "Link your YouTube account to read chat."
                    } else {
                        reason
                    }
                )
                sleepInterruptibly(IDLE_PARK_MS)
                return null
            }
        }
    }

    private fun safeSilentAuth(): SilentAuth {
        return try {
            tokens.authorizeSilently()
        } catch (_: Exception) {
            SilentAuth.Failed("Couldn't reach Google Play services.")
        }
    }

    /**
     * Best-effort identity fetch (1 quota unit): posts the
     * `channel_title` bus note the account surfaces read. Null on any
     * failure or quota exhaustion — the UI shows a nameless Connected.
     */
    private fun tryIdentity(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        fence: ReceiveFence
    ): String? {
        val method = "channels.list"
        if (reserveApi(method, YouTubeChatApi.COST_CHANNEL_LIST) != ChatSessionQuotaGuard.Result.ACCEPTED) return null
        if (!isCurrent(fence)) {
            abandonReservation(method)
            return null
        }
        requestStarted(method)
        val fetched = try {
            YouTubeChatApi.fetchOwnChannelTitle(transport, tokens.accessToken) { isCurrent(fence) }
        } catch (_: Exception) {
            YouTubeChatApi.ApiOutcome.TransportFailed
        }
        observeOutcome(method, fetched)
        if (!isCurrent(fence)) {
            transportCoordinator.recordStaleResponseIgnored()
            postTransportTelemetry(host, safeElapsedNow(host))
            return null
        }
        return when (fetched) {
            is YouTubeChatApi.ApiOutcome.Ok -> {
                val title = fetched.value
                try {
                    if (title.isNullOrBlank()) {
                        host.postNote(id, "channel_missing", "1")
                    } else {
                        host.postNote(id, "channel_title", title)
                        host.postNote(id, "channel_missing", "0")
                    }
                } catch (_: Exception) { }
                title?.takeUnless { it.isBlank() }
            }
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (fetched.error.isChannelMissing()) {
                    try { host.postNote(id, "channel_missing", "1") } catch (_: Exception) { }
                }
                null
            }
            YouTubeChatApi.ApiOutcome.TransportFailed -> null
        }
    }

    private fun ensureLiveChatId(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        fence: ReceiveFence
    ): String? {
        val mode = sessionMode
        if (mode != null && mode.isCustomOnly) {
            // Batch 2d: this session feeds no YouTube leg — park
            // with an honest state (once per episode) and zero
            // quota. Re-checks ride the caller's capped backoff;
            // a live chat never reaches here (a resolved
            // liveChatId skips resolution entirely).
            if (!parkPosted && isCurrent(fence)) {
                parkPosted = true
                host.postState(id, ChatConnectionState.RECONNECTING, PARKED_NO_YOUTUBE_LEG)
            }
            return null
        }
        parkPosted = false
        val boundBroadcastId = mode?.directBroadcastId?.ifBlank { null }
        if (boundBroadcastId != null) {
            return resolveBoundBroadcastChat(host, tokens, boundBroadcastId, fence)
        }
        val method = "liveBroadcasts.list"
        val reservation = reserveApi(method, YouTubeChatApi.COST_BROADCAST_LIST)
        if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
            haltQuota(host, quotaRefusalReason(reservation))
            return null
        }
        if (!isCurrent(fence)) {
            abandonReservation(method)
            return null
        }
        requestStarted(method)
        // Idle (no bound session): stage-strict resolve. An archived
        // or completed broadcast's chat must NOT be attached while
        // idle — REST-only polling would keep requesting it at the local
        // 180-second minimum (or a slower server interval), wasting quota.
        // An in-session resolve keeps the fallback so a broadcast that
        // starts mid-session is never missed.
        val resolvedResponse = try {
            if (sessionMode == null) {
                YouTubeChatApi.resolveLiveChatIdStrict(transport, tokens.accessToken) { isCurrent(fence) }
            } else {
                YouTubeChatApi.resolveLiveChatId(transport, tokens.accessToken) { isCurrent(fence) }
            }
        } catch (_: Exception) {
            YouTubeChatApi.ApiOutcome.TransportFailed
        }
        observeOutcome(method, resolvedResponse)
        if (!isCurrent(fence)) {
            transportCoordinator.recordStaleResponseIgnored()
            postTransportTelemetry(host, safeElapsedNow(host))
            return null
        }
        lastResolveWasEmpty = false
        return when (val resolved = resolvedResponse) {
            is YouTubeChatApi.ApiOutcome.Ok -> {
                if (resolved.value.isNullOrBlank()) {
                    // Nothing live to attach to: the ONE case where the
                    // idle cadence applies (the worker has nothing to
                    // do until a broadcast appears). Recoverable API
                    // errors below keep the fast reconnect ladder so
                    // auth renewal / transport blips recover promptly.
                    lastResolveWasEmpty = true
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        "Waiting for your YouTube broadcast…"
                    )
                    null
                } else {
                    resolved.value
                }
            }
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (resolved.error.isQuota()) {
                    haltQuota(host, "YouTube quota exceeded for today.")
                    null
                } else if (resolved.error.isChannelMissing()) {
                    // Signed in, but the Google account has no
                    // YouTube channel: permanent until the user
                    // creates one. Stop the loop (re-linking the
                    // same account changes nothing) and say so.
                    host.postNote(id, "channel_missing", "1")
                    haltWithApiError(host, resolved.error)
                    null
                } else if (resolved.error.isAuth() && silentRenew(host)) {
                    null // Retry next loop with fresh tokens.
                } else if (resolved.error.isAuth()) {
                    val reason = (authState as? ChatDeviceAuth.State.Failed)?.reason
                        ?: "YouTube sign-in expired — relink."
                    host.postState(id, ChatConnectionState.ERROR, reason)
                    null
                } else if (resolved.error.isGateway()) {
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        resolved.error.message
                    )
                    null
                } else if (resolved.error.isChatEnded() || resolved.error.isChatDisabled() ||
                    resolved.error.isChatNotFound() || resolved.error.isNotFound()
                ) {
                    val reason = when {
                        resolved.error.isChatEnded() -> "The YouTube live chat ended."
                        resolved.error.isChatDisabled() -> "Live chat is disabled for this YouTube broadcast."
                        resolved.error.isChatNotFound() -> "The YouTube live chat was not found."
                        else -> apiErrorLine(resolved.error)
                    }
                    host.postState(id, ChatConnectionState.ERROR, reason)
                    null
                } else if (isTerminalClientError(resolved.error)) {
                    // Permanent 4xx (permission, invalid request,
                    // disabled API): retrying the same call can never
                    // heal it, and a hot RECONNECTING loop with the
                    // same line reads as "connecting forever". Halt
                    // with the API truth instead.
                    haltWithApiError(host, resolved.error)
                    null
                } else {
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        apiErrorLine(resolved.error)
                    )
                    null
                }
            }
            is YouTubeChatApi.ApiOutcome.TransportFailed -> {
                host.postState(id, ChatConnectionState.RECONNECTING, "Network blip.")
                null
            }
        }
    }

    /**
     * Direct-session chat binding: resolve liveChatId from the exact
     * provisioned broadcast only. Never fall back to an independent
     * channel-wide pick — that could attach chat to the wrong
     * broadcast. A missing/null liveChatId means chat is not attached
     * to that broadcast yet (pre-ingest/testing); keep waiting.
     */
    private fun resolveBoundBroadcastChat(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        broadcastId: String,
        fence: ReceiveFence
    ): String? {
        val method = "liveBroadcasts.list"
        val reservation = reserveApi(method, YouTubeDirectApi.COST_BROADCAST_GET)
        if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
            haltQuota(host, quotaRefusalReason(reservation))
            return null
        }
        if (!isCurrent(fence)) {
            abandonReservation(method)
            return null
        }
        requestStarted(method)
        val result = try {
            YouTubeDirectApi.fetchBroadcastChat(transport, tokens.accessToken, broadcastId) { isCurrent(fence) }
        } catch (_: Exception) {
            YouTubeChatApi.ApiOutcome.TransportFailed
        }
        observeOutcome(method, result)
        if (!isCurrent(fence)) {
            transportCoordinator.recordStaleResponseIgnored()
            postTransportTelemetry(host, safeElapsedNow(host))
            return null
        }
        return when (val resolved = result) {
            is YouTubeChatApi.ApiOutcome.Ok -> {
                val chat = resolved.value
                val liveChatId = chat?.liveChatId?.ifBlank { null }
                if (liveChatId != null) {
                    liveChatId
                } else {
                    val reason = when {
                        chat == null -> "Waiting for the session YouTube broadcast…"
                        else -> "Waiting for session chat to attach to the YouTube broadcast…"
                    }
                    host.postState(id, ChatConnectionState.RECONNECTING, reason)
                    null
                }
            }
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (resolved.error.isQuota()) {
                    haltQuota(host, "YouTube quota exceeded for today.")
                    null
                } else if (resolved.error.isChannelMissing()) {
                    host.postNote(id, "channel_missing", "1")
                    haltWithApiError(host, resolved.error)
                    null
                } else if (resolved.error.isAuth() && silentRenew(host)) {
                    null
                } else if (resolved.error.isAuth()) {
                    val reason = (authState as? ChatDeviceAuth.State.Failed)?.reason
                        ?: "YouTube sign-in expired — relink."
                    host.postState(id, ChatConnectionState.ERROR, reason)
                    null
                } else if (resolved.error.isGateway()) {
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        resolved.error.message
                    )
                    null
                } else if (resolved.error.isChatEnded() || resolved.error.isChatDisabled() ||
                    resolved.error.isChatNotFound() || resolved.error.isNotFound()
                ) {
                    val reason = when {
                        resolved.error.isChatEnded() -> "The YouTube live chat ended."
                        resolved.error.isChatDisabled() -> "Live chat is disabled for this YouTube broadcast."
                        resolved.error.isChatNotFound() -> "The YouTube live chat was not found for this broadcast."
                        else -> apiErrorLine(resolved.error)
                    }
                    host.postState(id, ChatConnectionState.ERROR, reason)
                    null
                } else if (isTerminalClientError(resolved.error)) {
                    haltWithApiError(host, resolved.error)
                    null
                } else {
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        apiErrorLine(resolved.error)
                    )
                    null
                }
            }
            is YouTubeChatApi.ApiOutcome.TransportFailed -> {
                host.postState(id, ChatConnectionState.RECONNECTING, "Network blip.")
                null
            }
        }
    }

    private fun drainOutbox(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        chatId: String,
        fence: ReceiveFence
    ) {
        // Numeric send order ("yt-10" after "yt-9" — lexicographic would misorder).
        val ordered = outbox.values.sortedBy {
            it.localId.substringAfter("yt-", "").toLongOrNull() ?: Long.MAX_VALUE
        }
        for (entry in ordered) {
            if (!isCurrent(fence)) return
            if (entry.state != ChatSendState.QUEUED) continue
            val take = try {
                limiter.tryTake(host.elapsedMs())
            } catch (_: Exception) {
                null
            } ?: return // Rate-limited: stays QUEUED, retry on a later tick.
            limiter = take
            val method = "liveChatMessages.insert"
            val reservation = reserveApi(
                method, YouTubeChatApi.COST_CHAT_INSERT,
                ChatSessionQuotaGuard.Priority.RECOVERY_OR_USER_ACTION
            )
            if (reservation != ChatSessionQuotaGuard.Result.ACCEPTED) {
                val reason = quotaRefusalReason(reservation)
                failQueuedSend(host, entry, reason)
                haltQuota(host, reason)
                return
            }
            if (!isCurrent(fence)) {
                abandonReservation(method)
                return
            }
            val sending = entry.copy(state = ChatSendState.SENDING, attempts = entry.attempts + 1)
            outbox[entry.localId] = sending
            host.postSend(sending)
            requestStarted(method)
            val result = try {
                YouTubeChatApi.insertMessage(transport, tokens.accessToken, chatId, entry.text) {
                    isCurrent(fence)
                }
            } catch (_: Exception) {
                YouTubeChatApi.ApiOutcome.TransportFailed
            }
            observeOutcome(method, result)
            // A completed send is reported only if the outbox still owns this entry. Unlink
            // and stop clear/replace it, so an old worker cannot resurrect a stale send.
            if (outbox[entry.localId] != sending) continue
            when (result) {
                is YouTubeChatApi.ApiOutcome.Ok -> {
                    val sent = sending.copy(state = ChatSendState.SENT)
                    outbox[entry.localId] = sent
                    host.postSend(sent)
                }
                is YouTubeChatApi.ApiOutcome.Error -> {
                    if (result.error.isQuota()) {
                        failSend(host, entry, "YouTube quota exceeded for today.")
                        haltQuota(host, "YouTube quota exceeded for today.")
                        return
                    }
                    failSend(host, entry, "YouTube refused the message (${result.error.reason}).")
                }
                is YouTubeChatApi.ApiOutcome.TransportFailed -> {
                    failSend(host, entry, "Network error — delivery status unknown; check chat before retrying.")
                }
            }
        }
    }

    /**
     * Honest one-line API error: parameter rejections are named as
     * request-shape problems (never auth), everything else keeps the
     * HTTP status, API reason, and useful diagnostic details.
     */
    private fun apiErrorLine(error: YouTubeChatApi.ApiError): String {
        val reason = error.reason.takeUnless { it.isBlank() || it == "unknown" }
        val message = error.message
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(140)
            .takeUnless { it.isBlank() }
        // The machine reason is kept in brackets so the ONE exact
        // string the account card shows stays short, and the raw
        // YouTube reason (e.g. `youtubeSignupRequired` or
        // `insufficientPermissions`) is still always visible — it
        // used to be dropped when the human message just repeated
        // or contradicted it.
        val reasonHint = reason?.let { " [$it]" } ?: ""
        val detail = listOfNotNull(reason, message).distinct().joinToString(" — ")
            .ifBlank { "No diagnostic message was returned." }
        val endpointHint = error.endpoint.takeIf { it.isNotBlank() }?.let { " [$it]" } ?: ""
        return if (error.isParams()) {
            "YouTube API HTTP ${error.code}: parameter error (invalid request parameters) — $detail$reasonHint$endpointHint"
        } else {
            "YouTube API HTTP ${error.code}: $detail$reasonHint$endpointHint"
        }
    }

    /**
     * Client-side API failures (permissions, invalid requests and
     * disabled APIs) will not heal by retrying the same request.
     * Keep network/server/rate-limit/auth/quota failures on their
     * dedicated recovery paths. Invalid parameters are permanent because
     * retrying the same deterministic request cannot heal them.
     */
    private fun isTerminalClientError(error: YouTubeChatApi.ApiError): Boolean {
        return error.code in 400..499 &&
            !error.isAuth() &&
            !error.isQuota() &&
            !error.isRateLimited() &&
            // A gateway page (non-JSON proxy/CDN body) is transient
            // infrastructure, never a permanent client error.
            !error.isGateway() &&
            !error.isChannelMissing() &&
            !error.isChatEnded() &&
            !error.isChatDisabled() &&
            !error.isChatNotFound() &&
            !error.isNotFound()
    }

    /**
     * Halt the loop on a permanent failure. `running` stays true (a
     * later grant/enable revives the worker via [start] →
     * [ensureWorker]); only this run ends, so the status line never
     * spins RECONNECTING forever on an error that cannot heal.
     */
    private fun haltWithApiError(host: ChatSessionHost, error: YouTubeChatApi.ApiError) {
        try {
            host.postState(id, ChatConnectionState.ERROR, apiErrorLine(error))
        } catch (_: Exception) {
        }
        crashCrumb("chat halted: " + error.reason + " HTTP " + error.code)
        running = false
        // This run has ended: drop the reference so ensureWorker()
        // can spawn a replacement once the cause is fixed.
        val current = Thread.currentThread()
        if (worker === current) worker = null
    }

    /** Diagnostics breadcrumb (never token-shaped). Never throws. */
    private fun crashCrumb(event: String) {
        try {
            com.jubersaleem.mobilegamingstreamer.diagnostics.RuntimeBreadcrumbs.crumb(event)
        } catch (_: Exception) {
        }
    }

    private fun failSend(host: ChatSessionHost, entry: ChatSend, error: String) {
        val failed = entry.copy(
            state = ChatSendState.FAILED,
            attempts = entry.attempts + 1,
            error = error
        )
        outbox[entry.localId] = failed
        host.postSend(failed)
    }

    /** A guardrail refusal happened before the wire, so it is not a wire attempt. */
    private fun failQueuedSend(host: ChatSessionHost, entry: ChatSend, error: String) {
        val failed = entry.copy(state = ChatSendState.FAILED, error = error)
        outbox[entry.localId] = failed
        host.postSend(failed)
    }

    private fun haltQuota(host: ChatSessionHost, reason: String) {
        try {
            host.postState(id, ChatConnectionState.ERROR, reason)
        } catch (_: Exception) {
        }
        running = false
        cancelReceiveStream(markUnknown = true, invalidateCoordinator = true)
        workerGeneration.incrementAndGet()
    }

    /**
     * Silent renewal (hourly schedule or post-401): drop the stale
     * token, re-authorize with no UI. True = fresh tokens in
     * [authState]; false = the user must (re)link (grant revoked
     * or consent needed) — callers halt with guidance. A transient
     * failure parks and retries once inside, so a blip never kills
     * a stream (and never hot-loops: every exit sleeps or halts).
     */
    private fun silentRenew(host: ChatSessionHost): Boolean {
        val generation = synchronized(linkLock) {
            if (silentAuthSuppressed) return false
            authGeneration
        }
        val current = (authState as? ChatDeviceAuth.State.Authorized)?.tokens
        if (current != null) {
            try {
                tokens.dropCached(current.accessToken)
            } catch (_: Exception) {
            }
        }
        repeat(2) { attempt ->
            if (synchronized(linkLock) { silentAuthSuppressed || generation != authGeneration }) return false
            when (val silent = safeSilentAuth()) {
                is SilentAuth.Granted -> {
                    synchronized(linkLock) {
                        if (silentAuthSuppressed || generation != authGeneration) return false
                        rememberToken(silent.accessToken)
                        authState = ChatDeviceAuth.State.Authorized(
                            ChatDeviceAuth.Tokens(
                                silent.accessToken, null,
                                host.wallMs() + TOKEN_SOFT_TTL_MS
                            )
                        )
                    }
                    // The auth recovery is valid even if Play services returns
                    // the same token string; wake REST/gRPC scheduling after
                    // the failed credential attempt in either case.
                    transportCoordinator.authenticationRecovered(safeElapsedNow(host))
                    return true
                }
                is SilentAuth.NeedsInteraction -> {
                    synchronized(linkLock) {
                        if (silentAuthSuppressed || generation != authGeneration) return false
                        authState = ChatDeviceAuth.State.Failed(
                            "YouTube sign-in needs attention — tap LINK."
                        )
                    }
                    return false
                }
                is SilentAuth.Failed -> {
                    if (attempt == 0) {
                        try {
                            host.postState(id, ChatConnectionState.RECONNECTING, silent.reason)
                        } catch (_: Exception) {
                        }
                        sleepInterruptibly(RETRY_PARK_MS)
                    } else {
                        synchronized(linkLock) {
                            if (silentAuthSuppressed || generation != authGeneration) return false
                            authState = ChatDeviceAuth.State.Failed(
                                "Couldn't reach Google Play services — tap LINK to retry."
                            )
                        }
                        return false
                    }
                }
            }
        }
        return false
    }

    private fun loadLedger() {
        try {
            quotaStore?.load()?.let { ledger = it }
        } catch (_: Exception) {
        }
    }

    private fun spendQuota(cost: Int): ChatQuotaLedger? {
        val wallMs = try { transport.wallMs() } catch (_: Exception) { System.currentTimeMillis() }
        val next = try {
            if (quotaStore == null) ledger.trySpend(wallMs, cost, dayCap)
            else quotaStore.reserve(wallMs, cost, dayCap)
        } catch (_: Exception) {
            null
        } ?: return null
        ledger = next
        return next
    }

    private fun ledgerSpent(): Int = try {
        ledger.spentAt(transport.wallMs())
    } catch (_: Exception) {
        0
    }

    private fun sleepBackoff(host: ChatSessionHost, failures: Int): Boolean {
        // No state post here: callers already posted their specific
        // reason — a generic line would clobber it.
        // Half-jitter on device (tests pin the pure math).
        val jitter = try {
            (Math.random() * ChatBackoff.BASE_DELAY_MS).toLong()
        } catch (_: Exception) {
            0L
        }
        return sleepInterruptibly(ChatBackoff.delayFor(failures, jitter))
    }

    private fun sleepInterruptibly(ms: Long): Boolean {
        if (!running) return false
        return try {
            Thread.sleep(ms.coerceAtLeast(0L))
            running
        } catch (_: InterruptedException) {
            // beginLink() and interactive grants use interrupt() as a
            // wake-and-recheck signal, NOT as a request to kill this
            // worker. Returning running keeps the loop alive and lets
            // the next iteration observe the new auth state immediately.
            // stop() sets running=false before interrupting, so it still
            // exits cleanly. Thread.sleep clears the interrupt flag.
            running
        }
    }

    companion object {
        /** Soft access-token TTL (server tokens live ~1h; renew early, silently). */
        const val TOKEN_SOFT_TTL_MS = 50 * 60_000L

        /**
         * Bound on one armed link attempt (3 min — generous for a
         * slow account picker + consent round-trip, finite so a lost
         * sign-in UI can never wedge the status on CONNECTING).
         */
        const val LINK_TIMEOUT_MS = 180_000L

        /** Failed reason when [linkWaitExpired] trips (link-oriented: maps to AUTH REQUIRED). */
        const val LINK_TIMEOUT_REASON = "Google sign-in timed out — tap CONNECT to retry."

        /**
         * Batch 2d park line: posted (once per park episode) when
         * the bound session window feeds no YouTube leg.
         */
        const val PARKED_NO_YOUTUBE_LEG = "No YouTube destination in this session."

        /**
         * Pure stuck-guard: true once an armed attempt ([armedAtMs],
         * 0 = none) has waited [timeoutMs] with no completion. A
         * negative timeout disables the guard (never expires).
         */
        fun linkWaitExpired(armedAtMs: Long, nowMs: Long, timeoutMs: Long): Boolean {
            if (timeoutMs < 0L || armedAtMs <= 0L) return false
            return nowMs - armedAtMs >= timeoutMs
        }

        private const val IDLE_PARK_MS = 30_000L
        private const val LINK_WAIT_MS = 5_000L
        private const val RETRY_PARK_MS = 15_000L
    }
}

/** Quota-ledger persistence (prefs-backed in the session manager; memory-only in tests). */
interface ChatQuotaStore {
    fun load(): ChatQuotaLedger?
    fun save(ledger: ChatQuotaLedger)

    /** Reserve before I/O. Persistent stores should override atomically across instances. */
    fun reserve(wallMs: Long, cost: Int, dayCap: Int): ChatQuotaLedger? {
        val next = (load() ?: ChatQuotaLedger()).trySpend(wallMs, cost, dayCap) ?: return null
        save(next)
        return next
    }
}
