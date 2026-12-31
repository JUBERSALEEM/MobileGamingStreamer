package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.wire.YouTubeChatWire
import io.grpc.CallOptions
import io.grpc.ConnectivityState
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Status
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.protobuf.lite.ProtoLiteUtils
import io.grpc.stub.MetadataUtils
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** TLS-only official StreamList RPC; bounded queue and manual inbound flow control. */
class GrpcYouTubeChatStream internal constructor(
    private val channelFactory: () -> ManagedChannel = {
        OkHttpChannelBuilder.forAddress("youtube.googleapis.com", 443).useTransportSecurity()
            .disableRetry().maxInboundMessageSize(2 * 1024 * 1024).build()
    }
) : YouTubeChatStream {
    @Volatile private var channel: ManagedChannel? = null
    @Volatile private var call: io.grpc.ClientCall<YouTubeChatWire.LiveChatMessageListRequest, YouTubeChatWire.LiveChatMessageListResponse>? = null
    private val queue = ArrayBlockingQueue<YouTubeChatWire.LiveChatMessageListResponse>(1)
    private val terminal = AtomicReference<YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>?>(null)
    @Volatile private var generation = 0L

    override val open: Boolean get() = call != null

    override val connectionState: YouTubeChatStream.ConnectionState
        get() {
            val current = channel ?: return YouTubeChatStream.ConnectionState.CLOSED
            return try {
                when (current.getState(false)) {
                    ConnectivityState.CONNECTING, ConnectivityState.IDLE -> YouTubeChatStream.ConnectionState.CONNECTING
                    ConnectivityState.READY -> YouTubeChatStream.ConnectionState.READY
                    ConnectivityState.TRANSIENT_FAILURE -> YouTubeChatStream.ConnectionState.TRANSIENT_FAILURE
                    ConnectivityState.SHUTDOWN -> YouTubeChatStream.ConnectionState.SHUTDOWN
                    else -> YouTubeChatStream.ConnectionState.UNKNOWN
                }
            } catch (_: Exception) {
                YouTubeChatStream.ConnectionState.UNKNOWN
            }
        }

    @Synchronized
    override fun start(token: String, chatId: String, pageToken: String?) {
        close()
        val epoch = generation
        val headers = Metadata().apply {
            put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), "Bearer $token")
        }
        val ch = channelFactory()
        channel = ch
        val request = YouTubeChatWire.LiveChatMessageListRequest.newBuilder()
            .setLiveChatId(chatId).addPart("id").addPart("snippet").addPart("authorDetails")
        if (!pageToken.isNullOrBlank()) request.pageToken = pageToken
        val rpc = io.grpc.ClientInterceptors.intercept(ch, MetadataUtils.newAttachHeadersInterceptor(headers))
            .newCall(METHOD, CallOptions.DEFAULT)
        call = rpc
        rpc.start(object : io.grpc.ClientCall.Listener<YouTubeChatWire.LiveChatMessageListResponse>() {
            override fun onMessage(message: YouTubeChatWire.LiveChatMessageListResponse) {
                val overflow = synchronized(this@GrpcYouTubeChatStream) {
                    if (generation != epoch) false else {
                        val accepted = queue.offer(message)
                        if (!accepted) terminal.compareAndSet(null, YouTubeChatApi.ApiOutcome.TransportFailed)
                        !accepted
                    }
                }
                if (overflow) rpc.cancel("bounded chat queue full", null)
            }

            override fun onClose(status: Status, trailers: Metadata) {
                synchronized(this@GrpcYouTubeChatStream) {
                    if (generation != epoch) return
                    // Never surface raw status descriptions: they may contain account/request data.
                    val outcome = when (status.code) {
                        // YouTube documents StreamList calls as short-lived; a clean
                        // server close is the normal cue to use its nextPageToken on a
                        // paced reopen, not a reason for a two-second reconnect loop.
                        Status.Code.OK -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(200, "stream_SERVER_CLOSED", "YouTube ended this short-lived chat stream.", "liveChatMessages.streamList")
                        )
                        Status.Code.UNAUTHENTICATED -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(401, "authError", "YouTube chat authorization expired.", "liveChatMessages.streamList")
                        )
                        Status.Code.PERMISSION_DENIED -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(403, "stream_PERMISSION_DENIED", "YouTube refused the chat stream.", "liveChatMessages.streamList")
                        )
                        Status.Code.NOT_FOUND -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(404, "stream_NOT_FOUND", "The YouTube chat stream was not found.", "liveChatMessages.streamList")
                        )
                        // RESOURCE_EXHAUSTED is a transport status, not proof of a daily
                        // quota decision. Treat it as a bounded 429 retry, not quotaExceeded.
                        Status.Code.RESOURCE_EXHAUSTED -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(429, "stream_RESOURCE_EXHAUSTED", "The chat stream is temporarily rate limited.", "liveChatMessages.streamList")
                        )
                        Status.Code.UNIMPLEMENTED -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(501, "stream_UNIMPLEMENTED", "This YouTube chat stream method is unavailable; switching transport.", "liveChatMessages.streamList")
                        )
                        else -> YouTubeChatApi.ApiOutcome.Error(
                            YouTubeChatApi.ApiError(503, "stream_${status.code.name}", "Chat connection ended (${status.code.name}).", "liveChatMessages.streamList")
                        )
                    }
                    terminal.compareAndSet(null, outcome)
                }
            }
        }, Metadata())
        rpc.request(1)
        rpc.sendMessage(request.build())
        rpc.halfClose()
    }

    override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? {
        val response = queue.poll(1, TimeUnit.SECONDS)
        if (response != null) {
            val messages = response.itemsList.mapNotNull { item ->
                val text = ChatModelLimits.sanitizeText(item.snippet.displayMessage, ChatModelLimits.MAX_CHAT_TEXT_CHARS)
                if (item.id.isBlank() || text.isBlank()) null else ChatMessage(
                    item.id, ChatProviderId.YOUTUBE,
                    ChatModelLimits.sanitizeText(item.authorDetails.displayName, 100), text, wallMs,
                    item.authorDetails.isChatOwner, item.authorDetails.isChatModerator, item.authorDetails.isChatSponsor)
            }
            // One response is consumed before requesting the next one. The one-slot
            // queue and manual inbound demand preserve server order without buffering.
            call?.request(1)
            return YouTubeChatApi.ApiOutcome.Ok(YouTubeChatApi.ChatPage(messages,
                response.nextPageToken.ifBlank { null }, 0,
                response.hasOfflineAt() || response.itemsList.any { it.snippet.type == 4 }))
        }
        val ended = terminal.getAndSet(null) ?: return null
        close()
        return ended
    }

    @Synchronized
    override fun close() {
        generation++
        call?.cancel("chat session released", null)
        call = null
        channel?.shutdownNow()
        channel = null
        queue.clear()
        terminal.set(null)
    }

    companion object {
        internal val METHOD = MethodDescriptor.newBuilder<YouTubeChatWire.LiveChatMessageListRequest, YouTubeChatWire.LiveChatMessageListResponse>()
            .setType(MethodDescriptor.MethodType.SERVER_STREAMING)
            .setFullMethodName("youtube.api.v3.V3DataLiveChatMessageService/StreamList")
            .setRequestMarshaller(ProtoLiteUtils.marshaller(YouTubeChatWire.LiveChatMessageListRequest.getDefaultInstance()))
            .setResponseMarshaller(ProtoLiteUtils.marshaller(YouTubeChatWire.LiveChatMessageListResponse.getDefaultInstance()))
            .build()
    }
}
