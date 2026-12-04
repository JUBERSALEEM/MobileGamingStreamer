package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.direct.YouTubeDirectApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * L2 YouTube live-chat provider (official Data API v3, Play-services
 * authorization, quota-ledgered polling). One daemon worker owns the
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
 * active broadcast's liveChatId and polls (honoring
 * pollingIntervalMillis over a 5s floor). Hourly renewal is a
 * silent re-authorize (no UI, no stream interruption). Quota errors
 * are terminal-for-the-day (ERROR + halt); transport blips and a
 * missing broadcast reconnect with [ChatBackoff]; an ended stream
 * (offlineAt) halts as ERROR. [stop] fails the outbox as stopped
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
     * User-selected chat freshness (message-poll cadence floor): 20 s
     * default, 30/60 s selectable; the legacy 5 s server floor applies
     * only when explicitly selected. The effective wait is
     * max(server pollingIntervalMillis, this) — see [YouTubeChatApi
     * .effectivePollDelayMs].
     */
    private val chatFreshnessMs: Long = YouTubeChatApi.FRESHNESS_DEFAULT_MS,
    private val stream: YouTubeChatStream? = null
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
    // A response started before unlink/account change must never reinstall a grant.
    private var authGeneration = 0L
    private var disconnectGeneration = 0L

    /** OAuth UI completion ticket; disconnect invalidates even a later re-link. */
    fun interactiveGeneration(): Long = synchronized(linkLock) { disconnectGeneration }

    private val sendSeq = AtomicLong(0L)
    private val outbox = ConcurrentHashMap<String, ChatSend>()

    @Volatile
    private var ledger: ChatQuotaLedger = ChatQuotaLedger()

    /**
     * Batch 2d session window (null = no session info = resolve
     * unconditionally). Written from the manager executor, read by
     * the worker; deliberately NOT cleared by [stop] — the mode
     * belongs to the RTMP session (the service clears it at
     * session stop), so a revive mid-session re-parks.
     */
    @Volatile
    private var sessionMode: ChatSessionMode? = null

    /**
     * Exact Direct broadcast the session is bound to. When it
     * changes the worker drops any cached liveChatId so it cannot
     * report chat from a different broadcast.
     */
    @Volatile
    private var boundDirectBroadcastId: String? = null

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
     * Bind the live session window. The worker picks it up on its
     * next resolve tick — no interrupt (interrupting a backoff or
     * poll sleep would kill the worker, and bind has no revive
     * path; the 60s backoff cap bounds the lag).
     */
    override fun bindSessionMode(mode: ChatSessionMode?) {
        sessionMode = mode
        val nextBound = mode?.directBroadcastId?.ifBlank { null }
        if (nextBound != boundDirectBroadcastId) {
            boundDirectBroadcastId = nextBound
            chatBindingVersion += 1L
        }
    }

    override fun start(host: ChatSessionHost) {
        try {
            hostRef = host
            if (running) {
                // Resurrect a halted worker (quota/auth/ended
                // halts stop the loop but keep running=true).
                ensureWorker()
                return
            }
            // No token resume: the grant lives in the user's Google
            // account, and the worker silently re-authorizes.
            running = true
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
    private fun ensureWorker() {
        try {
            val host = hostRef ?: return
            // Covers both a resurrectable halt and a self-halting
            // loop (permanent API error): only a LIVE thread counts
            // as a worker, so a halted run can never wedge the
            // revive path on a stale reference.
            // Exactly ONE worker. This used to spawn a fresh thread on
            // every call, so start() + beginLink() + a grant left
            // several loops running at once: duplicate chat polls,
            // duplicate messages, and state posts arriving out of
            // order — and the interrupt() that should wake the loop
            // ("wake and recheck") landed on whichever thread was
            // newest while the older ones kept sleeping out their
            // park. An ALIVE worker is nudged by the caller's
            // interrupt() instead of being duplicated.
            val current = worker
            if (current?.isAlive == true && running) {
                // New park episode: let the loop re-post if it parks.
                parkPosted = false
                return
            }
            if (current?.isAlive == true) {
                // stop() cleared `running` but its thread has not
                // finished unwinding yet. Let it exit instead of
                // running two loops, then start the replacement.
                try {
                    current.join(1_000L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                if (current.isAlive) return
            }
            running = true
            // A new worker run is a new park episode: the latch
            // resets so a revive mid-session re-posts the park
            // line (without this, surfaces would stick on the
            // CONNECTING that start() posted).
            parkPosted = false
            val thread = Thread({ try { runLoop(host) } finally { stream?.close() } }, "mgs-yt-chat")
            thread.isDaemon = true
            worker = thread
            thread.start()
            crashCrumb("chat worker started")
        } catch (_: Exception) {
        }
    }

    override fun stop() {
        running = false
        try {
            worker?.interrupt()
        } catch (_: Exception) {
        }
        try {
            worker?.join(2_000L)
        } catch (_: Exception) {
        }
        worker = null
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

    private fun runLoop(host: ChatSessionHost) {
        var failures = 0
        var streamToken: String? = null
        var nextIdentityAttemptMs = 0L
        var liveChatId: String? = null
        var pageToken: String? = null
        // Re-resolutions spent on a not-found chat; reset by a good page.
        var notFoundRetries = 0
        var seenBindingVersion = chatBindingVersion
        loadLedger()
        while (running && Thread.currentThread() === worker) {
            try {
                val currentBindingVersion = chatBindingVersion
                if (currentBindingVersion != seenBindingVersion) {
                    seenBindingVersion = currentBindingVersion
                    stream?.close()
                    liveChatId = null
                    pageToken = null
                }
                // 1. Authorization (silent re-authorize; UI only
                // for the very first grant, via YouTubeAuthActivity).
                val tokens = ensureAuthorized(host)
                if (tokens == null) { stream?.close(); continue }
                if (streamToken != tokens.accessToken) {
                    stream?.close(); streamToken = tokens.accessToken; nextIdentityAttemptMs = 0L
                }
                // 1b. Channel identity for the "connected as" line
                // (once per grant; failures retry quietly next loop).
                if (identityTitle == null && host.elapsedMs() >= nextIdentityAttemptMs) {
                    nextIdentityAttemptMs = host.elapsedMs() + 600_000L
                    tryIdentity(host, tokens)?.let { identityTitle = it }
                }
                // 2. Live-chat resolve (retried: the YT broadcast may
                // start after our RTMP session does).
                if (liveChatId == null) {
                    liveChatId = ensureLiveChatId(host, tokens)
                    if (liveChatId == null) {
                        // Idle (no bound session): wait on the slow
                        // idle cadence — every fast-ladder retry is a
                        // billable liveBroadcasts.list, and with no
                        // session there is nothing to attach to yet.
                        // A bindSessionMode(...) call flips the worker
                        // back to the fast ladder (chatBindingVersion
                        // bump resets the resolve state immediately).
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
                // 3. Outbox drain, then one page.
                drainOutbox(host, tokens, liveChatId!!)
                if (!running) break
                val pageResult = if (stream != null) {
                    if (!stream.open) {
                        if (spendQuota(YouTubeChatApi.COST_CHAT_LIST) == null) {
                            haltQuota(host, "YouTube quota spent for today."); return
                        }
                        stream.start(tokens.accessToken, liveChatId!!, pageToken)
                        host.postNote(id, "chat_transport", "streamList · continuous receive")
                        host.postState(id, ChatConnectionState.CONNECTING)
                    }
                    stream.next(host.wallMs()) ?: continue
                } else {
                    if (spendQuota(YouTubeChatApi.COST_CHAT_LIST) == null) {
                        haltQuota(host, "YouTube quota spent for today."); return
                    }
                    YouTubeChatApi.listMessages(transport, tokens.accessToken, liveChatId!!, pageToken, host.wallMs())
                }
                when (val page = pageResult) {
                    is YouTubeChatApi.ApiOutcome.Ok -> {
                        failures = 0
                        notFoundRetries = 0
                        host.postState(id, ChatConnectionState.LIVE)
                        for (message in page.value.messages) host.postMessage(message)
                        pageToken = page.value.nextPageToken
                        host.postNote(id, "quota_spent", ledgerSpent().toString())
                        if (page.value.offline) {
                            host.postState(id, ChatConnectionState.ERROR, "The stream ended.")
                            return
                        }
                        // Chat freshness (quota-optimization task): the
                        // user's requested cadence is a FLOOR — the
                        // effective wait is max(server interval, user
                        // freshness), so a slower request never
                        // undercuts the server and a faster one never
                        // goes below it either.
                        if (stream == null && !sleepInterruptibly(
                            maxOf(page.value.pollDelayMs, chatFreshnessMs)
                        )) return
                    }
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        stream?.close()
                        if (page.error.isQuota()) {
                            haltQuota(host, "YouTube quota exceeded for today.")
                            return
                        }
                        if (page.error.isAuth() && silentRenew(host)) {
                            failures = 0
                            continue
                        }
                        if (page.error.isAuth()) {
                            host.postState(
                                id, ChatConnectionState.RECONNECTING,
                                apiErrorLine(page.error)
                            )
                            val reason = (authState as? ChatDeviceAuth.State.Failed)?.reason
                                ?: "YouTube sign-in expired — relink."
                            host.postState(id, ChatConnectionState.ERROR, reason)
                            return
                        }
                        // One decision for every message-list error, from
                        // ChatRecoveryPolicy (unit-tested). A not-found chat
                        // is re-resolved a bounded number of times before it
                        // is declared gone; ended/disabled chats are terminal.
                        when (ChatRecoveryPolicy.forMessagesError(page.error, notFoundRetries)) {
                            ChatRecoveryPolicy.Action.RE_RESOLVE -> {
                                notFoundRetries += 1
                                liveChatId = null
                                pageToken = null
                                host.postState(
                                    id, ChatConnectionState.RECONNECTING,
                                    "Re-checking the YouTube live chat…"
                                )
                                if (!sleepInterruptibly(ChatRecoveryPolicy.reResolveDelayMs(notFoundRetries))) return
                                continue
                            }
                            ChatRecoveryPolicy.Action.GIVE_UP_NOT_FOUND -> {
                                host.postState(
                                    id, ChatConnectionState.ERROR,
                                    "The YouTube live chat was not found after several checks. " +
                                        "The broadcast may have ended or chat changed. " +
                                        apiErrorLine(page.error)
                                )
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
                                host.postState(
                                    id, ChatConnectionState.ERROR,
                                    "Live chat is disabled for this YouTube broadcast."
                                )
                                return
                            }
                            else -> {
                                host.postState(
                                    id, ChatConnectionState.RECONNECTING,
                                    apiErrorLine(page.error)
                                )
                                if (!sleepBackoff(host, ++failures)) return
                            }
                        }
                    }
                    is YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        stream?.close()
                        host.postState(id, ChatConnectionState.RECONNECTING, "Network blip.")
                        if (!sleepBackoff(host, ++failures)) return
                    }
                }
            } catch (_: InterruptedException) {
                // An interrupt is a wake-up unless stop() has already
                // cleared running. Do not let a transient wake terminate
                // the only YouTube worker.
                if (!running) return
                continue
            } catch (_: Exception) {
                stream?.close()
                if (!running) return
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
    private fun tryIdentity(host: ChatSessionHost, tokens: ChatDeviceAuth.Tokens): String? {
        if (spendQuota(YouTubeChatApi.COST_CHANNEL_LIST) == null) return null
        return when (val fetched = YouTubeChatApi.fetchOwnChannelTitle(transport, tokens.accessToken)) {
            is YouTubeChatApi.ApiOutcome.Ok -> {
                val title = fetched.value
                if (title.isNullOrBlank()) {
                    // Signed in but no channel resolves: remember it
                    // so the account surfaces can say why live chat
                    // will never attach, instead of a nameless
                    // "reconnecting".
                    try {
                        host.postNote(id, "channel_missing", "1")
                    } catch (_: Exception) {
                    }
                    null
                } else {
                    try {
                        host.postNote(id, "channel_title", title)
                        host.postNote(id, "channel_missing", "0")
                    } catch (_: Exception) {
                    }
                    title
                }
            }
            is YouTubeChatApi.ApiOutcome.Error -> {
                if (fetched.error.isChannelMissing()) {
                    try {
                        host.postNote(id, "channel_missing", "1")
                    } catch (_: Exception) {
                    }
                }
                null
            }
            YouTubeChatApi.ApiOutcome.TransportFailed -> null
        }
    }

    private fun ensureLiveChatId(host: ChatSessionHost, tokens: ChatDeviceAuth.Tokens): String? {
        val mode = sessionMode
        if (mode != null && mode.isCustomOnly) {
            // Batch 2d: this session feeds no YouTube leg — park
            // with an honest state (once per episode) and zero
            // quota. Re-checks ride the caller's capped backoff;
            // a live chat never reaches here (a resolved
            // liveChatId skips resolution entirely).
            if (!parkPosted) {
                parkPosted = true
                host.postState(id, ChatConnectionState.RECONNECTING, PARKED_NO_YOUTUBE_LEG)
            }
            return null
        }
        parkPosted = false
        val boundBroadcastId = mode?.directBroadcastId?.ifBlank { null }
        if (boundBroadcastId != null) {
            return resolveBoundBroadcastChat(host, tokens, boundBroadcastId)
        }
        val spend = spendQuota(YouTubeChatApi.COST_BROADCAST_LIST)
        if (spend == null) {
            haltQuota(host, "YouTube quota spent for today.")
            return null
        }
        // Idle (no bound session): stage-strict resolve. An archived
        // or completed broadcast's chat must NOT be attached while
        // idle — the server floor would poll a dead chat for hours
        // (pure quota burn, the shape behind unexplained daily usage).
        // An in-session resolve keeps the fallback so a broadcast that
        // starts mid-session is never missed.
        val resolvedResponse = if (sessionMode == null) {
            YouTubeChatApi.resolveLiveChatIdStrict(transport, tokens.accessToken)
        } else {
            YouTubeChatApi.resolveLiveChatId(transport, tokens.accessToken)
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
        broadcastId: String
    ): String? {
        val spend = spendQuota(YouTubeDirectApi.COST_BROADCAST_GET)
        if (spend == null) {
            haltQuota(host, "YouTube quota spent for today.")
            return null
        }
        return when (val resolved = YouTubeDirectApi.fetchBroadcastChat(transport, tokens.accessToken, broadcastId)) {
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

    private fun drainOutbox(host: ChatSessionHost, tokens: ChatDeviceAuth.Tokens, chatId: String) {
        // Numeric send order ("yt-10" after "yt-9" — lexicographic would misorder).
        val ordered = outbox.values.sortedBy {
            it.localId.substringAfter("yt-", "").toLongOrNull() ?: Long.MAX_VALUE
        }
        for (entry in ordered) {
            if (!running) return
            if (entry.state != ChatSendState.QUEUED) continue
            val take = try {
                limiter.tryTake(host.elapsedMs())
            } catch (_: Exception) {
                null
            } ?: return // Rate-limited: stays QUEUED, retry on a later tick.
            limiter = take
            val sending = entry.copy(state = ChatSendState.SENDING, attempts = entry.attempts + 1)
            outbox[entry.localId] = sending
            host.postSend(sending)
            val spend = spendQuota(YouTubeChatApi.COST_CHAT_INSERT)
            if (spend == null) {
                failSend(host, entry, "YouTube quota spent for today.")
                haltQuota(host, "YouTube quota spent for today.")
                return
            }
            when (val result = YouTubeChatApi.insertMessage(
                transport, tokens.accessToken, chatId, entry.text
            )) {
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
                    failSend(host, entry, "Network error — tap to retry.")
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
     * dedicated recovery paths.
     */
    private fun isTerminalClientError(error: YouTubeChatApi.ApiError): Boolean {
        return error.code in 400..499 &&
            !error.isAuth() &&
            !error.isQuota() &&
            !error.isRateLimited() &&
            // A gateway page (non-JSON proxy/CDN body) is transient
            // infrastructure, never a permanent client error.
            !error.isGateway() &&
            // Parameter rejections keep their dedicated retry path
            // (named as a request problem, never a re-auth ask).
            !error.isParams() &&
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

    private fun haltQuota(host: ChatSessionHost, reason: String) {
        try {
            host.postState(id, ChatConnectionState.ERROR, reason)
        } catch (_: Exception) {
        }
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
        val next = ledger.trySpend(transport.wallMs(), cost, dayCap) ?: return null
        ledger = next
        try {
            quotaStore?.save(next)
        } catch (_: Exception) {
        }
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
}
