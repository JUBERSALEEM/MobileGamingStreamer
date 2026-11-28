package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * L3 Twitch chat provider: TLS IRC (own channel) + Helix viewer count
 * (fed to the K9 bus via the "viewer_count" note). Same worker
 * discipline as [YouTubeChatProvider]: one daemon owns the wire,
 * callers never block or throw, device-flow OAuth persists in the
 * vault, sends are rate-limited ([ChatRateLimiter.twitch]).
 *
 * Reconnect: EOF/errors back off ([ChatBackoff]); a server RECONNECT
 * reconnects immediately (routine, no penalty); auth failures try one
 * token refresh, then halt as ERROR (re-link). An idle wire (no line
 * for [idleTimeoutMs]) reconnects defensively. Own message echoes are
 * skipped — the SENT outbox entry is the record.
 */
class TwitchChatProvider(
    private val transport: HttpTransport,
    private val sockets: TwitchSocketFactory,
    private val tokenStore: ChatTokenStore,
    private val clientId: () -> String,
    private val idleTimeoutMs: Long = 600_000L
) : LinkableChatProvider {
    override val id: ChatProviderId = ChatProviderId.TWITCH
    override val maxTextChars: Int = TwitchChatApi.MAX_TEXT_CHARS

    @Volatile
    override var authState: ChatDeviceAuth.State = ChatDeviceAuth.State.Idle
        private set

    @Volatile
    private var running = false

    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var socket: TwitchSocket? = null

    @Volatile
    private var hostRef: ChatSessionHost? = null

    private val authLock = Any()
    private var authGeneration = 0L

    private val sendSeq = AtomicLong(0L)
    private val outbox = ConcurrentHashMap<String, ChatSend>()

    @Volatile
    private var limiter: ChatRateLimiter = ChatRateLimiter.twitch()

    override fun start(host: ChatSessionHost) {
        try {
            if (running) return
            if (authState is ChatDeviceAuth.State.Idle) {
                ChatTokenBundle.decode(tokenStore.load(TOKEN_SLOT))?.let { tokens ->
                    authState = ChatDeviceAuth.State.Authorized(tokens)
                }
            }
            running = true
            hostRef = host
            host.postState(id, ChatConnectionState.CONNECTING)
            val thread = Thread({ runLoop(host) }, "mgs-tw-chat")
            thread.isDaemon = true
            worker = thread
            thread.start()
        } catch (_: Exception) {
            running = false
            try {
                host.postState(id, ChatConnectionState.ERROR, "Couldn't start Twitch chat.")
            } catch (_: Exception) {
            }
        }
    }

    override fun stop() {
        running = false
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        try {
            worker?.interrupt()
        } catch (_: Exception) {
        }
        try {
            worker?.join(2_000L)
        } catch (_: Exception) {
        }
        worker = null
        socket = null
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
        val localId = "tw-" + sendSeq.incrementAndGet()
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
        val generation = synchronized(authLock) {
            if (authState is ChatDeviceAuth.State.CodeIssued ||
                authState is ChatDeviceAuth.State.Authorized) return
            authGeneration
        }
        try {
            val code = TwitchChatApi.requestDeviceCode(transport, clientId())
            synchronized(authLock) {
                if (generation != authGeneration) return
                authState = if (code == null) {
                    ChatDeviceAuth.State.Failed("Couldn't reach Twitch. Check the network.")
                } else {
                    ChatDeviceAuth.next(ChatDeviceAuth.State.Idle, ChatDeviceAuth.Event.CodeReceived(code))
                }
            }
            worker?.interrupt()
        } catch (_: Exception) {
            synchronized(authLock) {
                if (generation == authGeneration) {
                    authState = ChatDeviceAuth.State.Failed("Couldn't start linking.")
                }
            }
        }
    }

    /** Forget the grant (tokens wiped, state idle). */
    override fun unlink() {
        // Invalidate network results BEFORE waiting for socket/worker shutdown.
        synchronized(authLock) {
            authGeneration += 1
            authState = ChatDeviceAuth.State.Idle
            try { tokenStore.clear(TOKEN_SLOT) } catch (_: Exception) { }
        }
        stop()
        outbox.clear()
    }

    private fun runLoop(host: ChatSessionHost) {
        var failures = 0
        var lastViewersMs = 0L
        while (running && Thread.currentThread() === worker) {
            try {
                val tokens = ensureAuthorized(host) ?: continue
                val identity = ensureIdentity(host, tokens) ?: continue
                pollViewers(host, tokens, identity, lastViewersMs)?.let { lastViewersMs = it }
                val session = openSession(host, tokens, identity) ?: run {
                    if (!sleepBackoff(++failures)) return
                    continue
                }
                failures = 0
                // Bound sessions hop: a session ends on EOF/RECONNECT/
                // idle (reconnect) or auth death (halt as ERROR).
                when (readSession(host, session, identity)) {
                    SessionEnd.ReconnectNow -> {
                        closeQuietly()
                        continue
                    }
                    SessionEnd.Backoff -> {
                        closeQuietly()
                        host.postState(id, ChatConnectionState.RECONNECTING, "Retrying…")
                        if (!sleepBackoff(++failures)) return
                    }
                    SessionEnd.AuthDead -> {
                        closeQuietly()
                        host.postState(id, ChatConnectionState.ERROR, "Twitch sign-in expired — relink.")
                        return
                    }
                    SessionEnd.Stopped -> {
                        closeQuietly()
                        return
                    }
                }
            } catch (_: InterruptedException) {
                closeQuietly()
                return
            } catch (_: Exception) {
                closeQuietly()
                if (!running) return
                try {
                    host.postState(id, ChatConnectionState.RECONNECTING, "Retrying…")
                    if (!sleepBackoff(++failures)) return
                } catch (_: Exception) {
                    return
                }
            }
        }
    }

    private enum class SessionEnd {
        ReconnectNow,
        Backoff,
        AuthDead,
        Stopped
    }

    private fun ensureAuthorized(host: ChatSessionHost): ChatDeviceAuth.Tokens? {
        val (generation, state) = synchronized(authLock) { authGeneration to authState }
        when (state) {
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
                when (val poll = TwitchChatApi.pollDeviceGrant(
                    transport, clientId(), state.code.deviceCode
                )) {
                    is TwitchChatApi.DevicePoll.Granted -> {
                        synchronized(authLock) {
                            if (generation != authGeneration) return null
                            authState = ChatDeviceAuth.next(
                                state, ChatDeviceAuth.Event.PollGranted, poll.tokens
                            )
                            ChatTokenBundle.encode(poll.tokens)?.let { tokenStore.save(TOKEN_SLOT, it) }
                        }
                        return poll.tokens
                    }
                    is TwitchChatApi.DevicePoll.Pending -> {
                        host.postState(id, ChatConnectionState.CONNECTING, "Waiting for browser approval…")
                        sleepInterruptibly(state.code.pollIntervalMs)
                        return null
                    }
                    is TwitchChatApi.DevicePoll.Denied -> {
                        authState = ChatDeviceAuth.next(
                            state, ChatDeviceAuth.Event.PollDenied(poll.reason)
                        )
                        host.postState(id, ChatConnectionState.ERROR, poll.reason)
                        return null
                    }
                    is TwitchChatApi.DevicePoll.Lapsed -> {
                        authState = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.CodeLapsed)
                        host.postState(id, ChatConnectionState.ERROR, "The link code expired.")
                        return null
                    }
                    is TwitchChatApi.DevicePoll.Failed -> {
                        host.postState(id, ChatConnectionState.CONNECTING, poll.reason)
                        sleepInterruptibly(state.code.pollIntervalMs)
                        return null
                    }
                }
            }
            is ChatDeviceAuth.State.Idle,
            is ChatDeviceAuth.State.Denied,
            is ChatDeviceAuth.State.Expired,
            is ChatDeviceAuth.State.Failed -> {
                host.postState(id, ChatConnectionState.ERROR, "Link your Twitch account to read chat.")
                sleepInterruptibly(IDLE_PARK_MS)
                return null
            }
        }
    }

    private fun ensureIdentity(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens
    ): TwitchChatApi.Identity? {
        val identity = TwitchChatApi.validateToken(transport, tokens.accessToken)
        if (identity != null) return identity
        // Invalid token: one refresh, then re-link.
        if (tryRefresh(host)) {
            val fresh = (authState as? ChatDeviceAuth.State.Authorized)?.tokens ?: return null
            return TwitchChatApi.validateToken(transport, fresh.accessToken)
        }
        host.postState(id, ChatConnectionState.ERROR, "Twitch sign-in expired — relink.")
        return null
    }

    private fun pollViewers(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        identity: TwitchChatApi.Identity,
        lastMs: Long
    ): Long? {
        val now = host.elapsedMs()
        if (now - lastMs < TwitchChatApi.VIEWERS_POLL_MS) return null
        val count = TwitchChatApi.viewerCount(transport, clientId(), tokens.accessToken, identity.login)
        if (count != null) host.postNote(id, "viewer_count", count.toString())
        return now
    }

    private fun openSession(
        host: ChatSessionHost,
        tokens: ChatDeviceAuth.Tokens,
        identity: TwitchChatApi.Identity
    ): TwitchSocket? {
        host.postState(id, ChatConnectionState.CONNECTING, "Connecting to Twitch…")
        val session = try {
            sockets.connect(TwitchIrc.HOST, TwitchIrc.TLS_PORT, 15_000)
        } catch (_: Exception) {
            null
        } ?: return null
        synchronized(authLock) {
            if (!running || Thread.currentThread() !== worker ||
                (authState as? ChatDeviceAuth.State.Authorized)?.tokens != tokens) {
                try { session.close() } catch (_: Exception) { }
                return null
            }
            socket = session
        }
        for (line in TwitchIrc.loginLines(tokens.accessToken, identity.login, identity.login)) {
            try {
                if (!session.sendLine(line)) {
                    closeQuietly()
                    return null
                }
            } catch (_: Exception) {
                closeQuietly()
                return null
            }
        }
        return session
    }

    private fun readSession(
        host: ChatSessionHost,
        session: TwitchSocket,
        identity: TwitchChatApi.Identity
    ): SessionEnd {
        var joined = false
        var lastLineMs = host.elapsedMs()
        var lastViewersMs = 0L
        while (running && Thread.currentThread() === worker) {
            // Outbox drains only once joined (Twitch drops pre-JOIN sends).
            if (joined) drainOutbox(host, session, identity)
            if (!running) return SessionEnd.Stopped
            val line = try {
                session.readLine(READ_TICK_MS)
            } catch (_: Exception) {
                return SessionEnd.Backoff // EOF / socket death.
            }
            if (line == null) {
                // Idle tick: watchdog the wire, refresh viewers (60s).
                if (host.elapsedMs() - lastLineMs > idleTimeoutMs) return SessionEnd.Backoff
                val now = host.elapsedMs()
                if (now - lastViewersMs >= TwitchChatApi.VIEWERS_POLL_MS) {
                    lastViewersMs = now
                    val tokens = (authState as? ChatDeviceAuth.State.Authorized)?.tokens
                    if (tokens != null) {
                        val count = TwitchChatApi.viewerCount(
                            transport, clientId(), tokens.accessToken, identity.login
                        )
                        if (count != null) host.postNote(id, "viewer_count", count.toString())
                    }
                }
                continue
            }
            lastLineMs = host.elapsedMs()
            when (val inbound = TwitchIrc.parseLine(line, host.wallMs(), identity.login)) {
                is TwitchIrc.Inbound.Ping -> {
                    try {
                        session.sendLine(TwitchIrc.pongLine(inbound.payload))
                    } catch (_: Exception) {
                        return SessionEnd.Backoff
                    }
                }
                is TwitchIrc.Inbound.Welcome -> {
                    host.postState(id, ChatConnectionState.CONNECTING, "Joining chat…")
                }
                is TwitchIrc.Inbound.Joined -> {
                    if (!joined) {
                        joined = true
                        host.postState(id, ChatConnectionState.LIVE)
                    }
                }
                is TwitchIrc.Inbound.Chat -> host.postMessage(inbound.message)
                is TwitchIrc.Inbound.Reconnect -> return SessionEnd.ReconnectNow
                is TwitchIrc.Inbound.AuthFailed -> {
                    // One refresh + validate, then death (the outer
                    // loop re-enters cleanly on the next start).
                    if (tryRefresh(host)) {
                        val fresh = (authState as? ChatDeviceAuth.State.Authorized)?.tokens
                        if (fresh != null &&
                            TwitchChatApi.validateToken(transport, fresh.accessToken) != null
                        ) {
                            return SessionEnd.ReconnectNow
                        }
                    }
                    return SessionEnd.AuthDead
                }
                is TwitchIrc.Inbound.Ignored -> {
                    // numerics, ROOMSTATE, CLEARCHAT, notices — nothing to do.
                }
            }
        }
        return SessionEnd.Stopped
    }

    private fun drainOutbox(host: ChatSessionHost, session: TwitchSocket, identity: TwitchChatApi.Identity) {
        val ordered = outbox.values.sortedBy {
            it.localId.substringAfter("tw-", "").toLongOrNull() ?: Long.MAX_VALUE
        }
        for (entry in ordered) {
            if (!running) return
            if (entry.state != ChatSendState.QUEUED) continue
            val take = try {
                limiter.tryTake(host.elapsedMs())
            } catch (_: Exception) {
                null
            } ?: return // Rate-limited: retry on a later tick.
            limiter = take
            val sending = entry.copy(state = ChatSendState.SENDING, attempts = entry.attempts + 1)
            outbox[entry.localId] = sending
            host.postSend(sending)
            val ok = try {
                session.sendLine(TwitchIrc.sendLine(identity.login, entry.text))
            } catch (_: Exception) {
                false
            }
            if (ok) {
                val sent = sending.copy(state = ChatSendState.SENT)
                outbox[entry.localId] = sent
                host.postSend(sent)
            } else {
                val failed = sending.copy(state = ChatSendState.FAILED, error = "Send failed — tap to retry.")
                outbox[entry.localId] = failed
                host.postSend(failed)
            }
        }
    }

    private fun tryRefresh(host: ChatSessionHost): Boolean {
        val (generation, current) = synchronized(authLock) {
            authGeneration to ((authState as? ChatDeviceAuth.State.Authorized)?.tokens ?: return false)
        }
        val refresh = current.refreshToken
        if (refresh.isNullOrBlank()) return false
        val fresh = TwitchChatApi.refreshAccessToken(transport, clientId(), refresh) ?: return false
        synchronized(authLock) {
            if (generation != authGeneration) return false
            authState = ChatDeviceAuth.State.Authorized(fresh)
            ChatTokenBundle.encode(fresh)?.let {
                try { tokenStore.save(TOKEN_SLOT, it) } catch (_: Exception) { }
            }
        }
        return true
    }

    private fun closeQuietly() {
        val owned = synchronized(authLock) {
            // A superseded worker must never close the replacement worker's socket.
            if (Thread.currentThread() !== worker) return
            socket.also { socket = null }
        }
        try { owned?.close() } catch (_: Exception) { }
    }

    private fun sleepBackoff(failures: Int): Boolean {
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
            // Consumed, never re-set: beginLink() uses interrupt()
            // to wake a parked worker (idle wait → device-grant
            // polling), and stop() is observed via running=false at
            // the loop head (plus socket close). A sticky flag would
            // make every poll-interval sleep throw at once, spinning
            // the pending loop at network speed and ignoring the
            // server's interval.
            false
        }
    }

    companion object {
        const val TOKEN_SLOT = "twitch"
        private const val IDLE_PARK_MS = 30_000L
        private const val READ_TICK_MS = 5_000
    }
}

/** Injected socket surface (TLS in production, loopback fakes in tests). */
interface TwitchSocketFactory {
    fun connect(host: String, port: Int, timeoutMs: Int): TwitchSocket?
}

interface TwitchSocket {
    /** Send one line (CRLF appended). False = broken pipe. */
    fun sendLine(line: String): Boolean

    /**
     * Next line without the terminator; null on quiet tick
     * ([timeoutMs]); throws on EOF/closed (the caller reconnects).
     */
    fun readLine(timeoutMs: Int): String?
    fun close()
}

/** Production TLS sockets (timeout-bounded, UTF-8). Internal: never in a public signature. */
internal class TlsTwitchSocketFactory : TwitchSocketFactory {
    override fun connect(host: String, port: Int, timeoutMs: Int): TwitchSocket? {
        try {
            val raw = javax.net.ssl.SSLSocketFactory.getDefault()
                .createSocket() as? javax.net.ssl.SSLSocket ?: return null
            try {
                raw.connect(java.net.InetSocketAddress(host, port), timeoutMs)
                raw.soTimeout = timeoutMs
                // A trusted certificate must also identify the requested IRC host.
                raw.sslParameters = raw.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                raw.startHandshake()
            } catch (_: Exception) {
                try {
                    raw.close()
                } catch (_: Exception) {
                }
                return null
            }
            return TlsTwitchSocket(raw)
        } catch (_: Exception) {
            return null
        }
    }

    private class TlsTwitchSocket(val socket: javax.net.ssl.SSLSocket) : TwitchSocket {
        private val reader = socket.inputStream.bufferedReader(Charsets.UTF_8)
        private val writer = socket.outputStream.bufferedWriter(Charsets.UTF_8)

        override fun sendLine(line: String): Boolean {
            return try {
                // No CR/LF: one line is one command, always.
                val safe = line.replace("\r", "").replace("\n", "")
                writer.write(safe)
                writer.write("\r\n")
                writer.flush()
                true
            } catch (_: Exception) {
                false
            }
        }

        override fun readLine(timeoutMs: Int): String? {
            return try {
                try {
                    socket.soTimeout = timeoutMs.coerceAtLeast(1)
                } catch (_: Exception) {
                }
                reader.readLine() ?: throw java.io.IOException("eof")
            } catch (e: java.net.SocketTimeoutException) {
                null
            }
        }

        override fun close() {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }
}
