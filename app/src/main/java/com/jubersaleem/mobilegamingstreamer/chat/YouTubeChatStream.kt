package com.jubersaleem.mobilegamingstreamer.chat

/** One owned streaming RPC. A null read is an idle tick, never another billable request. */
interface YouTubeChatStream {
    enum class ConnectionState { CLOSED, CONNECTING, READY, TRANSIENT_FAILURE, SHUTDOWN, UNKNOWN }

    val open: Boolean
    /** Transport connectivity, distinct from whether the server has sent a chat page yet. */
    val connectionState: ConnectionState
        get() = if (open) ConnectionState.READY else ConnectionState.CLOSED

    fun start(token: String, chatId: String, pageToken: String?)
    /** Null is a quiet stream tick; it is not an API request or response. */
    fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>?
    fun close()
}
