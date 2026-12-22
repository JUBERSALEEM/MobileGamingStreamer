package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.wire.YouTubeChatWire as W
import io.grpc.ServerServiceDefinition
import io.grpc.Status
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import io.grpc.stub.ServerCalls
import org.junit.Assert.*
import org.junit.Test

class GrpcYouTubeChatStreamTest {
    @Test fun realGrpcMarshallingResumptionAndCancellation() {
        val name = InProcessServerBuilder.generateName()
        val requests = java.util.concurrent.LinkedBlockingQueue<W.LiveChatMessageListRequest>()
        val cancelled = java.util.concurrent.CountDownLatch(1)
        val server = InProcessServerBuilder.forName(name).directExecutor().addService(
            ServerServiceDefinition.builder("youtube.api.v3.V3DataLiveChatMessageService")
                .addMethod(GrpcYouTubeChatStream.METHOD, ServerCalls.asyncServerStreamingCall<W.LiveChatMessageListRequest, W.LiveChatMessageListResponse> { request, observer ->
                    requests.offer(request)
                    (observer as io.grpc.stub.ServerCallStreamObserver<W.LiveChatMessageListResponse>).setOnCancelHandler { cancelled.countDown() }
                    observer.onNext(W.LiveChatMessageListResponse.newBuilder().setNextPageToken("resume2")
                        .addItems(W.LiveChatMessage.newBuilder().setId("m1")
                            .setSnippet(W.Snippet.newBuilder().setDisplayMessage("hello"))
                            .setAuthorDetails(W.Author.newBuilder().setDisplayName("A").setIsChatModerator(true))).build())
                }).build()).build().start()
        val client = GrpcYouTubeChatStream { InProcessChannelBuilder.forName(name).directExecutor().build() }
        try {
            client.start("private-test-token", "chat", "resume1")
            val request = requests.poll(2, java.util.concurrent.TimeUnit.SECONDS)!!
            assertEquals("resume1", request.pageToken)
            assertEquals(listOf("id", "snippet", "authorDetails"), request.partList)
            val page = client.next(1000) as YouTubeChatApi.ApiOutcome.Ok<YouTubeChatApi.ChatPage>
            assertEquals("resume2", page.value.nextPageToken)
            assertEquals("hello", page.value.messages.single().text)
            assertTrue(page.value.messages.single().moderator)
            assertNull(client.next(2000)) // No synthetic request or response on idle.
            client.close()
            assertTrue(cancelled.await(2, java.util.concurrent.TimeUnit.SECONDS))
            assertFalse(client.open)
        } finally { client.close(); server.shutdownNow() }
    }
    @Test fun cleanServerCompletionMapsToNormalShortLivedClose() {
        val name = InProcessServerBuilder.generateName()
        val server = InProcessServerBuilder.forName(name).directExecutor().addService(
            ServerServiceDefinition.builder("youtube.api.v3.V3DataLiveChatMessageService")
                .addMethod(GrpcYouTubeChatStream.METHOD, ServerCalls.asyncServerStreamingCall<W.LiveChatMessageListRequest, W.LiveChatMessageListResponse> { _, observer ->
                    observer.onCompleted()
                }).build()).build().start()
        val client = GrpcYouTubeChatStream { InProcessChannelBuilder.forName(name).directExecutor().build() }
        try {
            client.start("token", "chat", null)
            val ended = client.next(1000) as YouTubeChatApi.ApiOutcome.Error
            assertEquals(200, ended.error.code)
            assertEquals("stream_SERVER_CLOSED", ended.error.reason)
            assertEquals("liveChatMessages.streamList", ended.error.endpoint)
            assertFalse(client.open)
        } finally { client.close(); server.shutdownNow() }
    }

    @Test fun authFailureMapsToExistingRenewalWithoutExposingServerDescription() {
        val name = InProcessServerBuilder.generateName()
        val server = InProcessServerBuilder.forName(name).directExecutor().addService(
            ServerServiceDefinition.builder("youtube.api.v3.V3DataLiveChatMessageService")
                .addMethod(GrpcYouTubeChatStream.METHOD, ServerCalls.asyncServerStreamingCall<W.LiveChatMessageListRequest, W.LiveChatMessageListResponse> { _, observer ->
                    observer.onError(Status.UNAUTHENTICATED.withDescription("private-server-detail").asRuntimeException())
                }).build()).build().start()
        val client = GrpcYouTubeChatStream { InProcessChannelBuilder.forName(name).directExecutor().build() }
        try {
            client.start("token", "chat", null)
            val error = client.next(1000) as YouTubeChatApi.ApiOutcome.Error
            assertTrue(error.error.isAuth())
            assertFalse(error.error.message.contains("private-server-detail"))
            assertFalse(client.open)
        } finally { client.close(); server.shutdownNow() }
    }
}
