package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * L2 YouTube live-chat provider (official Data API v3, device-flow
 * OAuth, quota-ledgered polling). One daemon worker owns the wire;
 * callers ([start]/[stop]/[queueSend]/[retrySend]) are non-blocking
 * and never throw. All HTTP goes through the injected [transport]
 * (fakes in tests); tokens persist via [tokenStore]; quota spend
 * persists via [quotaStore] when supplied.
 *
 * Lifecycle: [beginLink] issues a device code (the UI shows
 * [authState] + opens the browser) → approval grants tokens →
 * [start] resolves the active broadcast's liveChatId and polls
 * (honoring pollingIntervalMillis over a 5s floor). Quota errors
 * are terminal-for-the-day (ERROR + halt); transport blips and a
 * missing broadcast reconnect with [ChatBackoff]; an ended stream
 * (offlineAt) halts as ERROR. [stop] fails the outbox as stopped
 * and reports DISCONNECTED.
 */
class YouTubeChatProvider(
    private val transport: HttpTransport,
    private val tokenStore: ChatTokenStore,
    private val clientId: () -> String,
    private val quotaStore: ChatQuotaStore? = null,
    private val dayCap: Int = YouTubeChatApi.DEFAULT_DAY_CAP
) : LinkableChatProvider {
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

    private val sendSeq = AtomicLong(0L)
    private val outbox = ConcurrentHashMap<String, ChatSend>()

    @Volatile
    private var ledger: ChatQuotaLedger = ChatQuotaLedger()

    override fun start(host: ChatSessionHost) {
        try {
            if (running) return
            // Resume persisted tokens (a linked account survives restarts).
            if (authState is ChatDeviceAuth.State.Idle) {
                ChatTokenBundle.decode(tokenStore.load(TOKEN_SLOT))?.let { tokens ->
                    authState = ChatDeviceAuth.State.Authorized(tokens)
                }
            }
            running = true
            hostRef = host
            host.postState(id, ChatConnectionState.CONNECTING)
            val thread = Thread({ runLoop(host) }, "mgs-yt-chat")
            thread.isDaemon = true
            worker = thread
            thread.start()
        } catch (_: Exception) {
            running = false
            try {
                host.postState(id, ChatConnectionState.ERROR, "Couldn't start YouTube chat.")
            } catch (_: Exception) {
            }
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

    /** Issue a device code (no-op while linked or one pends). Wakes a parked worker. */
    override fun beginLink() {
        try {
            if (authState is ChatDeviceAuth.State.CodeIssued) return
            if (authState is ChatDeviceAuth.State.Authorized) return
            val code = YouTubeChatApi.requestDeviceCode(transport, clientId())
                ?: run {
                    authState = ChatDeviceAuth.State.Failed("Couldn't reach Google. Check the network.")
                    return
                }
            authState = ChatDeviceAuth.next(
                ChatDeviceAuth.State.Idle,
                ChatDeviceAuth.Event.CodeReceived(code)
            )
            try {
                worker?.interrupt()
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
            authState = ChatDeviceAuth.State.Failed("Couldn't start linking.")
        }
    }

    /** Forget the grant (tokens wiped, state idle). */
    override fun unlink() {
        try {
            tokenStore.clear(TOKEN_SLOT)
        } catch (_: Exception) {
        }
        authState = ChatDeviceAuth.State.Idle
    }

    private fun runLoop(host: ChatSessionHost) {
        var failures = 0
        var liveChatId: String? = null
        var pageToken: String? = null
        loadLedger()
        while (running) {
            try {
                // 1. Authorization (device poll while a code pends).
                val tokens = ensureAuthorized(host) ?: continue
                // 2. Live-chat resolve (retried: the YT broadcast may
                // start after our RTMP session does).
                if (liveChatId == null) {
                    liveChatId = ensureLiveChatId(host, tokens)
                    if (liveChatId == null) {
                        if (!sleepBackoff(host, ++failures)) return
                        continue
                    }
                    failures = 0
                }
                // 3. Outbox drain, then one page.
                drainOutbox(host, tokens, liveChatId!!)
                if (!running) break
                val spend = spendQuota(YouTubeChatApi.COST_CHAT_LIST)
                if (spend == null) {
                    haltQuota(host, "YouTube quota spent for today.")
                    return
                }
                when (val page = YouTubeChatApi.listMessages(
                    transport, tokens.accessToken, liveChatId!!, pageToken, host.wallMs()
                )) {
                    is YouTubeChatApi.ApiOutcome.Ok -> {
                        failures = 0
                        host.postState(id, ChatConnectionState.LIVE)
                        for (message in page.value.messages) host.postMessage(message)
                        pageToken = page.value.nextPageToken
                        host.postNote(id, "quota_spent", ledgerSpent().toString())
                        if (page.value.offline) {
                            host.postState(id, ChatConnectionState.ERROR, "The stream ended.")
                            return
                        }
                        if (!sleepInterruptibly(page.value.pollDelayMs)) return
                    }
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        if (page.error.isQuota()) {
                            haltQuota(host, "YouTube quota exceeded for today.")
                            return
                        }
                        if (page.error.isAuth() && tryRefresh(host)) {
                            failures = 0
                            continue
                        }
                        host.postState(
                            id, ChatConnectionState.RECONNECTING,
                            "YouTube error: ${page.error.reason}"
                        )
                        if (page.error.isAuth()) {
                            // Refresh failed or no refresh token: re-link.
                            host.postState(id, ChatConnectionState.ERROR, "YouTube sign-in expired — relink.")
                            return
                        }
                        if (!sleepBackoff(host, ++failures)) return
                    }
                    is YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        host.postState(id, ChatConnectionState.RECONNECTING, "Network blip.")
                        if (!sleepBackoff(host, ++failures)) return
                    }
                }
            } catch (_: InterruptedException) {
                return
            } catch (_: Exception) {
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
        when (val state = authState) {
            is ChatDeviceAuth.State.Authorized -> {
                if (ChatDeviceAuth.needsRefresh(state.tokens, host.wallMs())) {
                    return if (tryRefresh(host)) {
                        (authState as? ChatDeviceAuth.State.Authorized)?.tokens
                    } else {
                        null
                    }
                }
                return state.tokens
            }
            is ChatDeviceAuth.State.CodeIssued -> {
                if (host.wallMs() >= state.code.expiresAtMs) {
                    authState = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.CodeLapsed)
                    host.postState(id, ChatConnectionState.ERROR, "The link code expired.")
                    return null
                }
                when (val poll = YouTubeChatApi.pollDeviceGrant(
                    transport, clientId(), state.code.deviceCode
                )) {
                    is YouTubeChatApi.DevicePoll.Granted -> {
                        authState = ChatDeviceAuth.next(
                            state, ChatDeviceAuth.Event.PollGranted, poll.tokens
                        )
                        ChatTokenBundle.encode(poll.tokens)?.let { tokenStore.save(TOKEN_SLOT, it) }
                        return poll.tokens
                    }
                    is YouTubeChatApi.DevicePoll.Pending -> {
                        host.postState(id, ChatConnectionState.CONNECTING, "Waiting for browser approval…")
                        sleepInterruptibly(state.code.pollIntervalMs)
                        return null
                    }
                    is YouTubeChatApi.DevicePoll.SlowDown -> {
                        authState = ChatDeviceAuth.next(
                            state, ChatDeviceAuth.Event.PollSlowDown(poll.extraDelayMs)
                        )
                        sleepInterruptibly(state.code.pollIntervalMs + poll.extraDelayMs)
                        return null
                    }
                    is YouTubeChatApi.DevicePoll.Denied -> {
                        authState = ChatDeviceAuth.next(
                            state, ChatDeviceAuth.Event.PollDenied(poll.reason)
                        )
                        host.postState(id, ChatConnectionState.ERROR, poll.reason)
                        return null
                    }
                    is YouTubeChatApi.DevicePoll.Lapsed -> {
                        authState = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.CodeLapsed)
                        host.postState(id, ChatConnectionState.ERROR, "The link code expired.")
                        return null
                    }
                    is YouTubeChatApi.DevicePoll.Failed -> {
                        host.postState(id, ChatConnectionState.CONNECTING, poll.reason)
                        sleepInterruptibly(state.code.pollIntervalMs)
                        return null
                    }
                }
            }
            // Idle/terminal: nothing to do until the user (re)links.
            // Park as ERROR with guidance (start() while unlinked).
            is ChatDeviceAuth.State.Idle,
            is ChatDeviceAuth.State.Denied,
            is ChatDeviceAuth.State.Expired,
            is ChatDeviceAuth.State.Failed -> {
                host.postState(id, ChatConnectionState.ERROR, "Link your YouTube account to read chat.")
                sleepInterruptibly(IDLE_PARK_MS)
                return null
            }
        }
    }

    private fun ensureLiveChatId(host: ChatSessionHost, tokens: ChatDeviceAuth.Tokens): String? {
        val spend = spendQuota(YouTubeChatApi.COST_BROADCAST_LIST)
        if (spend == null) {
            haltQuota(host, "YouTube quota spent for today.")
            return null
        }
        return when (val resolved = YouTubeChatApi.resolveLiveChatId(transport, tokens.accessToken)) {
            is YouTubeChatApi.ApiOutcome.Ok -> {
                if (resolved.value.isNullOrBlank()) {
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
                } else if (resolved.error.isAuth() && tryRefresh(host)) {
                    null // Retry next loop with fresh tokens.
                } else if (resolved.error.isAuth()) {
                    host.postState(id, ChatConnectionState.ERROR, "YouTube sign-in expired — relink.")
                    null
                } else {
                    host.postState(
                        id, ChatConnectionState.RECONNECTING,
                        "YouTube error: ${resolved.error.reason}"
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

    private fun tryRefresh(host: ChatSessionHost): Boolean {
        val current = (authState as? ChatDeviceAuth.State.Authorized)?.tokens ?: return false
        val refresh = current.refreshToken
        if (refresh.isNullOrBlank()) return false
        val fresh = YouTubeChatApi.refreshAccessToken(transport, clientId(), refresh) ?: return false
        authState = ChatDeviceAuth.State.Authorized(fresh)
        ChatTokenBundle.encode(fresh)?.let {
            try {
                tokenStore.save(TOKEN_SLOT, it)
            } catch (_: Exception) {
            }
        }
        return true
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
            Thread.currentThread().interrupt()
            false
        }
    }

    companion object {
        const val TOKEN_SLOT = "youtube"
        private const val IDLE_PARK_MS = 30_000L
    }
}

/** Quota-ledger persistence (prefs-backed in the session manager; memory-only in tests). */
interface ChatQuotaStore {
    fun load(): ChatQuotaLedger?
    fun save(ledger: ChatQuotaLedger)
}
