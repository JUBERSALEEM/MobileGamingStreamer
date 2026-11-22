package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 provider contract. A provider owns exactly one platform session
 * (auth, wire, reconnect, send queue) and reports everything through
 * [ChatSessionHost] — it never touches UI, prefs, or other providers.
 * Threading: the session manager calls [start]/[stop]/[queueSend] from
 * its own serial executor; the provider may fan out internally but
 * must deliver host callbacks in occurrence order.
 */
interface ChatSessionHost {
    /** Wall clock (testable) for arrival stamps and schedules. */
    fun wallMs(): Long

    /** Monotonic clock for intervals and backoff. */
    fun elapsedMs(): Long

    /** A chat line arrived (dedupe + ring handled downstream). */
    fun postMessage(message: ChatMessage)

    /** Connection truth changed. */
    fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String? = null)

    /** An outbox entry changed state. */
    fun postSend(send: ChatSend)

    /** Provider-side note (quota spend, viewer count); keys are provider-defined. */
    fun postNote(provider: ChatProviderId, key: String, value: String)
}

interface ChatProvider {
    val id: ChatProviderId

    /**
     * Provider wire cap for one message (YouTube 200, Twitch 500);
     * the outbox clamps through [ChatModelLimits.sanitizeText].
     */
    val maxTextChars: Int

    /**
     * Begin connecting (auth → handshake → live). Idempotent: a
     * second start while starting/live is a no-op. Never throws.
     */
    fun start(host: ChatSessionHost)

    /**
     * Stop everything: close the wire, cancel timers, drop the queue
     * (QUEUED/SENDING entries report FAILED with "stopped"). Never
     * throws, never blocks long.
     */
    fun stop()

    /**
     * Enqueue an outgoing message (already sanitized). Returns the
     * client-minted local id; state flows through
     * [ChatSessionHost.postSend]. Never throws.
     */
    fun queueSend(text: String): String

    /**
     * Retry a FAILED send by local id (no-op for unknown ids or
     * non-FAILED states). Never throws.
     */
    fun retrySend(localId: String)
}
