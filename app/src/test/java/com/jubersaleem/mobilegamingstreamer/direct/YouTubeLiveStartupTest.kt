package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** Replay the API protocol, not just a next-state table. No YouTube credentials required. */
class YouTubeLiveStartupTest {
    private class Server : HttpTransport {
        var lifecycle = "ready"
        var bound: String? = "exact-stream"
        var monitor = false
        var ingest = "active"
        var error = "invalidTransition"
        var onWrite: () -> Unit = {}
        var onRead: () -> Unit = {}
        var loseWriteResponse = false
        var writes = 0
        var reads = 0
        val targets = mutableListOf<String>()
        val ingests = mutableListOf<String>()
        override fun wallMs() = 0L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result {
            onRead()
            return if (url.contains("/liveBroadcasts?")) {
                reads++
                val binding = bound?.let { ",\"boundStreamId\":\"$it\"" }.orEmpty()
                HttpTransport.Result(200, """{"items":[{"id":"exact-broadcast","status":{"lifeCycleStatus":"$lifecycle"},"contentDetails":{"monitorStream":{"enableMonitorStream":$monitor}$binding}}]}""")
            } else {
                assertTrue(url.contains("/liveStreams?"))
                ingests.add(url)
                HttpTransport.Result(200, """{"items":[{"status":{"streamStatus":"$ingest"}}]}""")
            }
        }
        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = throw IllegalStateException("Unexpected form request")
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? {
            assertTrue(url.contains("/liveBroadcasts/transition?"))
            assertTrue(url.contains("id=exact-broadcast"))
            writes++
            targets.add(if (url.contains("broadcastStatus=testing")) "testing" else "live")
            onWrite()
            if (loseWriteResponse) return null
            return if (error.isEmpty()) HttpTransport.Result(200, """{"status":{"lifeCycleStatus":"$lifecycle"}}""")
            else HttpTransport.Result(403, """{"error":{"code":403,"errors":[{"reason":"$error","message":"Refused"}]}}""")
        }
    }
    private fun poll(controller: YouTubeLiveStartup, server: Server, now: Long = 0L, owns: () -> Boolean = { true }) =
        controller.poll(server, "secret-not-for-diagnostics", now, owns, { true }, { _, _ -> })

    @Test fun inProgressPollsOnlyBroadcastAtEquivalentReadQuotaRate() {
        for (lifecycle in listOf("testStarting", "liveStarting")) {
            val controller = YouTubeLiveStartup("exact-broadcast")
            val server = Server().apply { this.lifecycle = lifecycle }
            assertEquals(YouTubeLiveStartup.State.WAITING, poll(controller, server).state)
            assertEquals(1, server.reads)
            assertEquals(0, server.ingests.size)
            assertEquals(0, server.writes)
            assertEquals(7_500L, controller.nextPollDelayMs())
            server.lifecycle = "live"
            assertEquals(YouTubeLiveStartup.State.LIVE, poll(controller, server, 7_500).state)
            assertEquals(0, server.ingests.size)
        }
    }
    @Test fun readyStillRequiresActiveIngestAndUsesNormalPollCadence() {
        val controller = YouTubeLiveStartup("exact-broadcast")
        val server = Server().apply { ingest = "inactive" }
        poll(controller, server)
        assertEquals(15_000L, controller.nextPollDelayMs())
        assertEquals(1, server.ingests.size)
        assertEquals(0, server.writes)
    }

    @Test fun invalidTransitionRacingAutoStartIsReconciledAsLive() {
        val server = Server().apply { onWrite = { lifecycle = "live" } }
        val result = poll(YouTubeLiveStartup("exact-broadcast"), server)
        assertEquals(YouTubeLiveStartup.State.LIVE, result.state)
        assertEquals(2, server.reads)
        assertEquals(1, server.writes)
    }
    @Test fun capturedReadyActiveInvalidTransitionDoesNotInventCauseOrClaimLive() {
        val result = poll(YouTubeLiveStartup("exact-broadcast"), Server())
        assertEquals(YouTubeLiveStartup.State.WAITING, result.state)
        assertTrue(result.detail.contains("lifecycle=ready"))
        assertTrue(result.detail.contains("invalidTransition"))
        assertFalse(result.detail.contains("fresh broadcast"))
        assertFalse(result.detail.contains("secret-not-for-diagnostics"))
    }
    @Test fun rejectedStateHasBackoffAndBoundedWrites() {
        val controller = YouTubeLiveStartup("exact-broadcast")
        val server = Server()
        poll(controller, server, 0)
        poll(controller, server, 15_000)
        assertEquals(1, server.writes)
        poll(controller, server, 30_000)
        poll(controller, server, 60_000)
        assertEquals(YouTubeLiveStartup.State.FAILED, poll(controller, server, 90_000).state)
        assertEquals(3, server.writes)
        assertTrue(controller.timeoutDetail().contains("invalidTransition"))
    }
    @Test fun ambiguousWriteThatCommittedIsConfirmedByRead() {
        val server = Server().apply { loseWriteResponse = true; onWrite = { lifecycle = "live" } }
        assertEquals(YouTubeLiveStartup.State.LIVE, poll(YouTubeLiveStartup("exact-broadcast"), server).state)
    }
    @Test fun acceptedWriteWithoutLiveReadIsNotConfirmation() {
        val server = Server().apply { error = "" }
        assertEquals(YouTubeLiveStartup.State.WAITING, poll(YouTubeLiveStartup("exact-broadcast"), server).state)
    }
    @Test fun endedDuringTransitionIsTerminalNotAnotherRetry() {
        val server = Server().apply { onWrite = { lifecycle = "complete" } }
        assertEquals(YouTubeLiveStartup.State.FAILED, poll(YouTubeLiveStartup("exact-broadcast"), server).state)
    }
    @Test fun monitorEnabledSequencesTestingThenLiveWithoutWaitingForRetryBackoff() {
        val controller = YouTubeLiveStartup("exact-broadcast")
        val server = Server().apply { monitor = true; error = ""; onWrite = { lifecycle = if (lifecycle == "ready") "testing" else "live" } }
        assertEquals(YouTubeLiveStartup.State.WAITING, poll(controller, server).state)
        assertEquals(YouTubeLiveStartup.State.LIVE, poll(controller, server, 15_000).state)
        assertEquals(listOf("testing", "live"), server.targets)
    }
    @Test fun monitorDisabledNeverFallsBackToTestingAfterRejection() {
        val server = Server()
        val controller = YouTubeLiveStartup("exact-broadcast")
        poll(controller, server)
        poll(controller, server, 30_000)
        assertEquals(listOf("live", "live"), server.targets)
    }
    @Test fun exactBoundStreamAndActiveIngestAreRequired() {
        val server = Server().apply { ingest = "inactive" }
        assertEquals(YouTubeLiveStartup.State.WAITING, poll(YouTubeLiveStartup("exact-broadcast"), server).state)
        assertEquals(0, server.writes)
        assertTrue(server.ingests.single().endsWith("id=exact-stream"))
    }
    @Test fun unboundBroadcastCannotBeTransitioned() {
        val server = Server().apply { bound = null }
        assertEquals(YouTubeLiveStartup.State.FAILED, poll(YouTubeLiveStartup("exact-broadcast"), server).state)
        assertEquals(0, server.writes)
    }
    @Test fun stoppingDuringReadPreventsWrite() {
        var owned = true
        val server = Server().apply { onRead = { owned = false } }
        assertEquals(YouTubeLiveStartup.State.CANCELLED, poll(YouTubeLiveStartup("exact-broadcast"), server) { owned }.state)
        assertEquals(0, server.writes)
    }
    @Test fun stoppingDuringWritePreventsRereadAndPublication() {
        var owned = true
        val server = Server().apply { onWrite = { lifecycle = "live"; owned = false } }
        assertEquals(YouTubeLiveStartup.State.CANCELLED, poll(YouTubeLiveStartup("exact-broadcast"), server) { owned }.state)
        assertEquals(1, server.reads)
    }
    @Test fun permissionRejectionIsTerminalAndAuthRejectionRequestsTokenRefresh() {
        val forbidden = Server().apply { error = "insufficientLivePermissions" }
        assertEquals(YouTubeLiveStartup.State.FAILED, poll(YouTubeLiveStartup("exact-broadcast"), forbidden).state)
        val expired = Server().apply { error = "invalidCredentials" }
        val result = poll(YouTubeLiveStartup("exact-broadcast"), expired)
        assertTrue(result.authRejected)
        assertEquals(YouTubeLiveStartup.State.WAITING, result.state)
    }
    @Test fun noQuotaMeansNoNetworkWrites() {
        val server = Server()
        val result = YouTubeLiveStartup("exact-broadcast").poll(server, "token", 0, { true }, { false }, { _, _ -> })
        assertEquals(YouTubeLiveStartup.State.FAILED, result.state)
        assertEquals(0, server.reads)
        assertEquals(0, server.writes)
    }
}
