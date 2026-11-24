package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectBroadcastChatBindingApiTest {
    private class FakeTransport(private val result: HttpTransport.Result?) : HttpTransport {
        var lastUrl: String? = null
        override fun wallMs(): Long = 0L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            lastUrl = url
            return result
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    @Test
    fun fetchBroadcastChatReadsExactBroadcastById() {
        val transport = FakeTransport(
            HttpTransport.Result(
                200,
                """{"items":[{"snippet":{"liveChatId":"LC123"},"status":{"lifeCycleStatus":"live"}}]}"""
            )
        )
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "BC123")
        assertTrue(outcome is YouTubeChatApi.ApiOutcome.Ok)
        val chat = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals("LC123", chat?.liveChatId)
        assertEquals("live", chat?.lifeCycleStatus)
        assertTrue(transport.lastUrl?.contains("id=BC123") == true)
        assertTrue(transport.lastUrl?.contains("liveBroadcasts") == true)
    }

    @Test
    fun fetchBroadcastChatReturnsNullChatWhenNotAttachedYet() {
        val transport = FakeTransport(
            HttpTransport.Result(
                200,
                """{"items":[{"snippet":{},"status":{"lifeCycleStatus":"testing"}}]}"""
            )
        )
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "BC123")
        val chat = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertNull(chat?.liveChatId)
        assertEquals("testing", chat?.lifeCycleStatus)
    }
}
