package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P5 session-chat binding + getBroadcast envelope-fix pins. The Data
 * API always answers list envelopes — even filtered to one id.
 */
class BroadcastChatTest {
    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = 1_000L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls.add("GET $url")
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls.add("POST $url")
            return handler("POST", url)
        }

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            calls.add("POST $url")
            return handler("POST", url)
        }
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun envelope(vararg items: String): String =
        "{\"items\":[" + items.joinToString(",") + "]}"

    private fun broadcastItem(id: String, lifecycle: String, chatId: String?): String =
        "{\"id\":\"$id\",\"snippet\":{\"title\":\"B\",\"liveChatId\":" +
            (if (chatId == null) "null" else "\"$chatId\"") + "}," +
            "\"status\":{\"lifeCycleStatus\":\"$lifecycle\"}," +
            "\"contentDetails\":{}}"

    @Test fun fetchBroadcastChatReadsExactBroadcast() {
        val transport = FakeTransport { _, url ->
            check("liveBroadcasts" in url && "id=b9" in url) { url }
            ok(envelope(broadcastItem("b9", "live", "chat-1")))
        }
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "b9")
        val chat = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("chat-1", chat.liveChatId)
        assertEquals("live", chat.lifeCycleStatus)
    }

    @Test fun fetchBroadcastChatReportsTestingWithoutChatId() {
        val transport = FakeTransport { _, _ ->
            ok(envelope(broadcastItem("b9", "testing", null)))
        }
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "b9")
        val chat = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertNull(chat.liveChatId)
        assertEquals("testing", chat.lifeCycleStatus)
    }

    @Test fun fetchBroadcastChatReadsGoneAsNull() {
        val transport = FakeTransport { _, _ -> ok(envelope()) }
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "gone")
        assertNull((outcome as YouTubeChatApi.ApiOutcome.Ok).value)
    }

    @Test fun fetchBroadcastChatRejectsBlankIdLocally() {
        val transport = FakeTransport { _, _ -> ok(envelope()) }
        val outcome = YouTubeDirectApi.fetchBroadcastChat(transport, "tok", "  ")
        assertTrue(outcome is YouTubeChatApi.ApiOutcome.Error)
        assertTrue(transport.calls.isEmpty())
    }

    @Test fun getBroadcastParsesListEnvelope() {
        val transport = FakeTransport { _, url ->
            check("id=b7" in url) { url }
            ok(
                envelope(
                    "{\"id\":\"b7\",\"snippet\":{\"title\":\"B\",\"description\":\"D\"}," +
                        "\"status\":{\"lifeCycleStatus\":\"testing\",\"privacyStatus\":\"unlisted\"}," +
                        "\"contentDetails\":{\"boundStreamId\":\"s2\"}}"
                )
            )
        }
        val outcome = YouTubeDirectApi.getBroadcast(transport, "tok", "b7")
        val current = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("testing", current.lifeCycleStatus)
        assertEquals("s2", current.boundStreamId)
    }

    @Test fun getBroadcastReadsEmptyEnvelopeAsNull() {
        val transport = FakeTransport { _, _ -> ok(envelope()) }
        val outcome = YouTubeDirectApi.getBroadcast(transport, "tok", "gone")
        assertNull((outcome as YouTubeChatApi.ApiOutcome.Ok).value)
    }
}
