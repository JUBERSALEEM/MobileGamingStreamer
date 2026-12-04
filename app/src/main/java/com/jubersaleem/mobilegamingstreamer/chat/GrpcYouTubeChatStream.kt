package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.wire.YouTubeChatWire
import io.grpc.CallOptions
import io.grpc.ManagedChannel
import io.grpc.Metadata
import io.grpc.MethodDescriptor
import io.grpc.Status
import io.grpc.okhttp.OkHttpChannelBuilder
import io.grpc.protobuf.lite.ProtoLiteUtils
import io.grpc.stub.MetadataUtils
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit

/** TLS-only official StreamList RPC; bounded queue and manual inbound flow control. */
class GrpcYouTubeChatStream internal constructor(
    private val channelFactory: () -> ManagedChannel = {
        OkHttpChannelBuilder.forAddress("youtube.googleapis.com", 443).useTransportSecurity()
            .disableRetry().maxInboundMessageSize(2 * 1024 * 1024).build()
    }
) : YouTubeChatStream {
    private var channel: ManagedChannel? = null
    private var call: io.grpc.ClientCall<YouTubeChatWire.LiveChatMessageListRequest, YouTubeChatWire.LiveChatMessageListResponse>? = null
    private val queue = ArrayBlockingQueue<YouTubeChatWire.LiveChatMessageListResponse>(1)
    @Volatile private var terminal: YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? = null
    @Volatile private var generation = 0L
    override val open: Boolean get() = call != null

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
                if (generation == epoch && !queue.offer(message)) {
                    terminal = YouTubeChatApi.ApiOutcome.TransportFailed
                    rpc.cancel("bounded chat queue full", null)
                }
            }
            override fun onClose(status: Status, trailers: Metadata) {
                if (generation != epoch) return
                // Never surface raw status descriptions: they may contain account/request data.
                val code = when (status.code) {
                    Status.Code.UNAUTHENTICATED -> 401
                    Status.Code.PERMISSION_DENIED -> 403
                    Status.Code.NOT_FOUND -> 404
                    Status.Code.RESOURCE_EXHAUSTED -> 429
                    else -> 503
                }
                terminal = if (status.code == Status.Code.RESOURCE_EXHAUSTED)
                    YouTubeChatApi.ApiOutcome.Error(YouTubeChatApi.ApiError(code, "quotaExceeded", "Chat quota/rate limit reached.", "liveChatMessages.streamList"))
                else YouTubeChatApi.ApiOutcome.Error(YouTubeChatApi.ApiError(code,
                    if (code == 401) "authError" else "stream_${status.code.name}",
                    "Chat connection ended (${status.code.name}).", "liveChatMessages.streamList"))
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
            call?.request(1)
            return YouTubeChatApi.ApiOutcome.Ok(YouTubeChatApi.ChatPage(messages,
                response.nextPageToken.ifBlank { null }, 0,
                response.hasOfflineAt() || response.itemsList.any { it.snippet.type == 4 }))
        }
        return terminal?.also { close() }
    }

    override fun close() {
        generation++
        call?.cancel("chat session released", null)
        call = null
        channel?.shutdownNow()
        channel = null
        queue.clear()
        terminal = null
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
