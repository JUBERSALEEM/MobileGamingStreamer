package com.jubersaleem.mobilegamingstreamer.chat

/** One owned streaming RPC. A null read is an idle tick, never another billable request. */
interface YouTubeChatStream {
    val open: Boolean
    fun start(token: String, chatId: String, pageToken: String?)
    fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>?
    fun close()
}
