package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.UrlConnectionTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic mock YouTube Data API integration tests. Runs in JVM unit tests
 * (testDebugUnitTest) via OkHttp MockWebServer; no real network/credentials.
 */
class MockYouTubeIntegrationTest {

    private fun withMock(block: (MockYouTubeApiServer, UrlConnectionTransport) -> Unit) {
        val mock = MockYouTubeApiServer().also { it.start() }
        val oldBase = YouTubeChatApi.API_BASE
        YouTubeChatApi.overrideApiBaseForTestOnly(mock.baseUrl)
        try {
            block(mock, UrlConnectionTransport())
        } finally {
            YouTubeChatApi.API_BASE = oldBase
            mock.stop()
        }
    }

    @Test
    fun accountIdentityAndProvisioningLifecycle() = withMock { mock, transport ->
        val identity = YouTubeChatApi.fetchOwnChannelTitle(transport, mock.authorizedToken)
        assertTrue("got $identity", identity is YouTubeChatApi.ApiOutcome.Ok)
        assertEquals("Test Channel", (identity as YouTubeChatApi.ApiOutcome.Ok).value)

        val provision = DirectProvisioning.provision(
            transport = transport,
            accessToken = mock.authorizedToken,
            title = "Test Stream",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z"
        ) { true }
        assertTrue("got $provision", provision is DirectProvisioning.Outcome.Ok)
        val p = (provision as DirectProvisioning.Outcome.Ok).provisioned
        assertTrue(p.broadcastId.isNotBlank())
        assertTrue(p.rtmpUrl.contains("rtmp://"))

        val live = YouTubeDirectApi.transitionBroadcast(transport, mock.authorizedToken, p.broadcastId, YouTubeDirectApi.Transition.LIVE)
        assertTrue(live is YouTubeChatApi.ApiOutcome.Ok)
        val got = YouTubeDirectApi.getBroadcast(transport, mock.authorizedToken, p.broadcastId)
        val bc = (got as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals("live", bc?.lifeCycleStatus)

        val complete = YouTubeDirectApi.transitionBroadcast(transport, mock.authorizedToken, p.broadcastId, YouTubeDirectApi.Transition.COMPLETE)
        assertTrue(complete is YouTubeChatApi.ApiOutcome.Ok)
    }

    @Test
    fun chatBindsToExactBroadcastAndSendsReceives() = withMock { mock, transport ->
        val chat = YouTubeDirectApi.fetchBroadcastChat(transport, mock.authorizedToken, "bc-1")
        val lcid = (chat as YouTubeChatApi.ApiOutcome.Ok).value?.liveChatId
        assertEquals("mock-chat-1", lcid)

        mock.chatMessages.add("hello")
        val page = YouTubeChatApi.listMessages(transport, mock.authorizedToken, lcid!!, null, 0L)
        val msgs = (page as YouTubeChatApi.ApiOutcome.Ok).value.messages
        assertTrue(msgs.any { it.text == "hello" })

        val sent = YouTubeChatApi.insertMessage(transport, mock.authorizedToken, lcid, "hi")
        assertTrue(sent is YouTubeChatApi.ApiOutcome.Ok)
        assertTrue(mock.sentMessages.contains("hi"))
    }

    @Test
    fun apiErrorsAreClassified() = withMock { mock, transport ->
        mock.failNextWith = MockYouTubeApiServer.MockError(401, "authError", "bad token")
        val err401 = YouTubeChatApi.fetchOwnChannelTitle(transport, mock.authorizedToken)
        assertTrue(err401 is YouTubeChatApi.ApiOutcome.Error)
        assertTrue((err401 as YouTubeChatApi.ApiOutcome.Error).error.isAuth())

        mock.failNextWith = MockYouTubeApiServer.MockError(403, "quotaExceeded", "quota")
        val errQuota = YouTubeChatApi.fetchOwnChannelTitle(transport, mock.authorizedToken)
        assertTrue((errQuota as YouTubeChatApi.ApiOutcome.Error).error.isQuota())

        mock.failNextWith = MockYouTubeApiServer.MockError(403, "forbidden", "forbidden")
        val err403 = YouTubeChatApi.fetchOwnChannelTitle(transport, mock.authorizedToken)
        assertEquals(403, (err403 as YouTubeChatApi.ApiOutcome.Error).error.code)

        mock.failNextWith = MockYouTubeApiServer.MockError(404, "liveChatNotFound", "missing")
        val err404 = YouTubeChatApi.listMessages(transport, mock.authorizedToken, "bad", null, 0L)
        assertTrue(err404 is YouTubeChatApi.ApiOutcome.Error)
    }
}
