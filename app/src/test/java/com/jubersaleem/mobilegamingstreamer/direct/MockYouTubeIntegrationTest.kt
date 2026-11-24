package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic mock YouTube Data API integration tests. Runs in JVM unit tests
 * (testDebugUnitTest) via OkHttp MockWebServer and OkHttpTestTransport
 * (bypasses Robolectric HttpURLConnection shadow). No real network/credentials.
 */
class MockYouTubeIntegrationTest {

    private fun withMock(block: (MockYouTubeApiServer, HttpTransport) -> Unit) {
        val mock = MockYouTubeApiServer().also { it.start() }
        val oldBase = YouTubeChatApi.API_BASE
        YouTubeChatApi.overrideApiBaseForTestOnly(mock.baseUrl)
        try {
            block(mock, OkHttpTestTransport())
        } finally {
            YouTubeChatApi.API_BASE = oldBase
            mock.stop()
        }
    }

    private fun <T> assertOk(outcome: YouTubeChatApi.ApiOutcome<T>, label: String): T {
        if (outcome is YouTubeChatApi.ApiOutcome.Error) {
            val e = outcome.error
            throw AssertionError("$label failed: code=${e.code} reason=${e.reason} message=${e.message}")
        }
        if (outcome is YouTubeChatApi.ApiOutcome.TransportFailed) {
            throw AssertionError("$label failed: TransportFailed")
        }
        @Suppress("UNCHECKED_CAST")
        return (outcome as YouTubeChatApi.ApiOutcome.Ok<T>).value
    }

    @Test
    fun accountIdentityAndProvisioningLifecycle() = withMock { mock, transport ->
        val title = assertOk(YouTubeChatApi.fetchOwnChannelTitle(transport, mock.authorizedToken), "fetchOwnChannelTitle")
        assertEquals("Test Channel", title)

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
        assertOk(live, "transition LIVE")
        val got = assertOk(YouTubeDirectApi.getBroadcast(transport, mock.authorizedToken, p.broadcastId), "getBroadcast after LIVE")
        assertEquals("live", got?.lifeCycleStatus)

        val complete = YouTubeDirectApi.transitionBroadcast(transport, mock.authorizedToken, p.broadcastId, YouTubeDirectApi.Transition.COMPLETE)
        assertOk(complete, "transition COMPLETE")
    }

    /**
     * Prompt §4.4/§13.1: the mock models the REAL transition rules, so
     * an optimistic transition is refused instead of silently
     * succeeded. Complete→live is not a legal edge.
     */
    @Test
    fun mockRefusesIllegalLifecycleEdges() = withMock { mock, transport ->
        val provision = DirectProvisioning.provision(
            transport = transport,
            accessToken = mock.authorizedToken,
            title = "Lifecycle",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z"
        ) { true }
        val p = (provision as DirectProvisioning.Outcome.Ok).provisioned

        assertOk(
            YouTubeDirectApi.transitionBroadcast(
                transport, mock.authorizedToken, p.broadcastId, YouTubeDirectApi.Transition.COMPLETE
            ),
            "complete"
        )
        // complete → live does not exist; YouTube answers 403, and the
        // app must not treat that as a live confirmation.
        val relive = YouTubeDirectApi.transitionBroadcast(
            transport, mock.authorizedToken, p.broadcastId, YouTubeDirectApi.Transition.LIVE
        )
        val refused = (relive as YouTubeChatApi.ApiOutcome.Error).error
        assertEquals(403, refused.code)
        assertEquals("invalidTransition", refused.reason)
        val got = assertOk(
            YouTubeDirectApi.getBroadcast(transport, mock.authorizedToken, p.broadcastId),
            "getBroadcast after refused transition"
        )
        assertEquals("complete", got?.lifeCycleStatus)
    }

    /**
     * Prompt §4.4: `directLiveConfirmed` may only be claimed from an
     * authoritative `live`. A monitor-stream broadcast rejects the
     * direct ready→live request, so the mock must NOT report live —
     * this is the "ingest is healthy, nothing is on YouTube" failure.
     */
    @Test
    fun monitorStreamBlocksDirectLiveExactlyLikeYouTube() = withMock { mock, transport ->
        mock.monitorStreamOn = true
        val provision = DirectProvisioning.provision(
            transport = transport,
            accessToken = mock.authorizedToken,
            title = "Monitor",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z"
        ) { true }
        // Provisioning itself must fail: the insert is validated
        // against what YouTube stored, and a stored monitor stream
        // cannot go live on ingest with this app's direct transition.
        assertTrue(
            "a monitor-gated broadcast must not be accepted silently: $provision",
            provision is DirectProvisioning.Outcome.Failed
        )
    }

    /**
     * Prompt §13.2: full provisioning over the mock API must carry a
     * CURRENT cdn declaration end-to-end, and the mock must refuse the
     * deprecated shape instead of faking success (which is how
     * `cdn.format` survived this long).
     */
    @Test
    fun provisioningDeclaresCurrentCdnAndMockRejectsLegacy() = withMock { mock, transport ->
        val outcome = DirectProvisioning.provision(
            transport = transport,
            accessToken = mock.authorizedToken,
            title = "1440 session",
            privacy = "private",
            scheduledStartIso = "2026-01-01T00:00:00Z",
            profile = CdnProfile.of("1440p", 60)
        ) { true }
        assertTrue("got $outcome", outcome is DirectProvisioning.Outcome.Ok)
        val provisioned = (outcome as DirectProvisioning.Outcome.Ok).provisioned

        // The wire carried exactly the session's rendition.
        assertEquals("1440p", mock.declaredCdnValue("resolution"))
        assertEquals("60fps", mock.declaredCdnValue("frameRate"))
        assertTrue(
            "must not send the deprecated field: ${mock.lastStreamCdnBody}",
            !mock.lastStreamCdnBody.orEmpty().contains("\"format\"")
        )
        // And the mock accepted it (never a rejection).
        assertEquals(0, mock.rejectedStreamInserts)
        assertEquals("1440p", provisioned.declaredProfile?.resolution)
        assertEquals("60fps", provisioned.declaredProfile?.frameRate)
    }

    @Test
    fun chatBindsToExactBroadcastAndSendsReceives() = withMock { mock, transport ->
        val chat = assertOk(YouTubeDirectApi.fetchBroadcastChat(transport, mock.authorizedToken, "bc-1"), "fetchBroadcastChat bc-1")
        assertNotNull("chat binding should exist", chat)
        val lcid = chat?.liveChatId
        assertEquals("mock-chat-1", lcid)

        mock.chatMessages.add("hello")
        val page = assertOk(YouTubeChatApi.listMessages(transport, mock.authorizedToken, lcid!!, null, 0L), "listMessages")
        assertTrue(page.messages.any { it.text == "hello" })

        val sent = YouTubeChatApi.insertMessage(transport, mock.authorizedToken, lcid, "hi")
        assertOk(sent, "insertMessage")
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
