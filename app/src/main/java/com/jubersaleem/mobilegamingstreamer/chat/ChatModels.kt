package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 provider-independent chat model. Providers (YouTube, Twitch, …)
 * translate their wire formats into these records; every surface
 * (popup, overlay, status panel) renders ONLY these records. Pure
 * Kotlin: no Android, threads, or I/O.
 */

/** Chat source. Providers register under exactly one id. */
enum class ChatProviderId {
    YOUTUBE,
    TWITCH
}

/**
 * Provider connection truth. DISCONNECTED is the rest state (never
 * linked, or cleanly stopped); CONNECTING covers auth + handshake;
 * LIVE means messages flow; RECONNECTING means the backoff driver
 * owns the next attempt; ERROR is terminal-for-now with a reason
 * (quota, revoked token, fatal config) and needs user action.
 */
enum class ChatConnectionState {
    DISCONNECTED,
    CONNECTING,
    LIVE,
    RECONNECTING,
    ERROR
}

/**
 * Outgoing message truth. QUEUED waits for the provider (offline or
 * rate-limited); SENDING is on the wire; SENT is acked/delivered;
 * FAILED carries a reason and re-arms for retry.
 */
enum class ChatSendState {
    QUEUED,
    SENDING,
    SENT,
    FAILED
}

/**
 * One chat line. [id] is provider-scoped (dedupe key within a
 * provider, never global); [wallMs] is wall-clock arrival for
 * display ordering; [mine] marks the streamer's own sends.
 */
data class ChatMessage(
    val id: String,
    val provider: ChatProviderId,
    val author: String,
    val text: String,
    val wallMs: Long,
    val mine: Boolean = false,
    val moderator: Boolean = false,
    val sponsor: Boolean = false
)

/**
 * One outbox entry. [localId] is client-minted (send states track by
 * it even before any provider id exists); [attempts] counts wire
 * tries; [error] explains FAILED.
 */
data class ChatSend(
    val localId: String,
    val provider: ChatProviderId,
    val text: String,
    val state: ChatSendState,
    val attempts: Int = 0,
    val error: String? = null
)

internal object ChatModelLimits {
    /** Ring capacity per provider (oldest drops — memory-bounded). */
    const val MAX_MESSAGES_PER_PROVIDER = 100

    /** Hardest wire cap wins (Twitch 500); providers clamp further. */
    const val MAX_CHAT_TEXT_CHARS = 500

    /** Author names truncate for display (never for identity). */
    const val MAX_AUTHOR_CHARS = 50

    fun sanitizeText(raw: String, providerMax: Int = MAX_CHAT_TEXT_CHARS): String {
        val cap = providerMax.coerceAtMost(MAX_CHAT_TEXT_CHARS).coerceAtLeast(1)
        return raw.replace("\r\n", " ").replace("\r", " ").replace("\n", " ").trim().take(cap)
    }
}
