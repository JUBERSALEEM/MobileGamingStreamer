package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeChatTransportCoordinatorTest {
    @Test
    fun anUnterminatedStreamUsesOneOpenUntilTheServerClosesIt() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(0L).transport)
        coordinator.grpcOpenAttemptStarted(0L)
        assertNull(coordinator.grpcPageReceived(1L))

        var now = 1L
        while (now < SIX_HOURS_MS) {
            assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(now).transport)
            assertNull(coordinator.grpcPageReceived(now))
            now += 20_000L
        }
        val snapshot = coordinator.snapshot(SIX_HOURS_MS)
        assertEquals(1, snapshot.grpcOpenAttempts)
        assertEquals(0, snapshot.reconnectAttempts)
        assertTrue(snapshot.grpcPages > 1)
        assertEquals(0, snapshot.restRequests)
        assertEquals(0, snapshot.fallbackTransitions)
        assertTrue(snapshot.grpcConnected)
    }

    @Test
    fun transientFailuresFallBackThenProbeAndRecoverWithoutOverlappingRestCalls() {
        val coordinator = YouTubeChatTransportCoordinator(
            grpcAvailable = true,
            probeIntervalMs = 300_000L
        )
        coordinator.grpcOpenAttemptStarted(0L)
        coordinator.grpcConnectionReady()
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC,
            coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT, 0L)
        )
        assertEquals(2_000L, coordinator.next(1L).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(2_001L).transport)
        coordinator.grpcOpenAttemptStarted(2_001L)
        coordinator.grpcConnectionReady()
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            coordinator.grpcFailed(2_002L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT, 0L)
        )
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(2_002L).transport)

        coordinator.restRequestStarted()
        coordinator.restResponseReceived(2_003L, 5_000L, 20_000L, hasNextPageToken = true)
        assertEquals(YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS, coordinator.next(2_003L).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(302_002L).transport)
        coordinator.grpcOpenAttemptStarted(302_002L)
        coordinator.grpcConnectionReady()
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.snapshot(302_002L).mode)
        assertEquals(300_000L, coordinator.snapshot(302_002L).fallbackDurationMs)
        assertNull(coordinator.grpcPageReceived(302_003L))
        assertTrue("one response must not end fallback", coordinator.snapshot(302_003L).fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(302_004L).transport)
        // Only a data-bearing connection that remains up beyond the documented
        // short-lived lifetime qualifies as recovered. The window begins at the
        // first page (302003), not at the earlier RPC open (302002).
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(332_002L).transport)
        assertTrue(coordinator.snapshot(332_002L).fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(332_003L).transport)

        val snapshot = coordinator.snapshot(332_003L)
        assertEquals(3, snapshot.grpcOpenAttempts)
        assertEquals(2, snapshot.grpcFailures)
        assertEquals(1, snapshot.restRequests)
        assertEquals(1, snapshot.restResponses)
        assertEquals(1, snapshot.restPaginationResponses)
        assertEquals(1, snapshot.fallbackTransitions)
        assertFalse(snapshot.fallbackActive)
        assertTrue(snapshot.grpcConnected)
        assertEquals(330_001L, snapshot.fallbackDurationMs)
    }

    @Test
    fun recoveryStabilityStartsAtFirstDataPageNotTheRpcOpen() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        coordinator.grpcOpenAttemptStarted(2_001L)
        coordinator.grpcFailed(2_002L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        assertTrue(coordinator.snapshot(2_002L).fallbackActive)

        // This recovery RPC opened at 302002 but delivered its first page 38 seconds
        // later. Opening/READY time alone cannot satisfy a 30-second data stability gate.
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC,
            coordinator.next(302_002L).transport)
        coordinator.grpcOpenAttemptStarted(302_002L)
        coordinator.grpcConnectionReady()
        assertNull(coordinator.grpcPageReceived(340_002L))
        assertTrue(coordinator.snapshot(340_002L).fallbackActive)
        assertTrue(coordinator.snapshot(370_001L).fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC,
            coordinator.next(370_002L).transport)
        assertFalse(coordinator.snapshot(370_002L).fallbackActive)
    }

    @Test
    fun documentedShortLivedServerCloseFallsBackAndOneProbePageIsNotStableRecovery() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        assertNull(coordinator.grpcPageReceived(1L))
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(1L).transport)

        coordinator.recordStreamTerminated()
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            coordinator.grpcFailed(10_000L, YouTubeChatTransportCoordinator.FailureKind.SERVER_CLOSED)
        )
        assertTrue(coordinator.snapshot(10_000L).fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(10_000L).transport)
        coordinator.restRequestStarted()
        coordinator.restResponseReceived(10_000L, 5_000L, 20_000L, hasNextPageToken = true)
        assertEquals(180_000L, coordinator.next(10_000L).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(190_000L).transport)
        coordinator.restRequestStarted()
        coordinator.restResponseReceived(190_000L, 5_000L, 20_000L, hasNextPageToken = true)
        assertEquals(120_000L, coordinator.next(190_000L).waitMs) // recovery probe at 310 seconds

        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(310_000L).transport)
        coordinator.grpcOpenAttemptStarted(310_000L)
        assertNull(coordinator.grpcPageReceived(310_001L))
        assertTrue("a short-lived probe page must keep REST fallback active",
            coordinator.snapshot(310_001L).fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(310_001L).transport)

        coordinator.recordStreamTerminated()
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            coordinator.grpcFailed(320_000L, YouTubeChatTransportCoordinator.FailureKind.SERVER_CLOSED)
        )
        assertEquals(1, coordinator.snapshot(320_000L).recoveryProbeFailures)
        assertEquals(50_000L, coordinator.next(320_000L).waitMs) // next REST page at 370 seconds
    }

    @Test
    fun unsupportedRpcUsesRestImmediatelyAndNetworkChangesNeverRetryAProvenUnsupportedMethod() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.USE_REST,
            coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.UNSUPPORTED, 2_000L)
        )
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(1L).transport)
        coordinator.networkChanged(2L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(2L).transport)
        assertTrue(coordinator.snapshot(3L).grpcUnsupported)
        assertEquals(1, coordinator.snapshot(3L).networkChanges)
    }

    @Test
    fun noGrpcConfigurationUsesOnlyQuotaAndServerPacedRest() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = false)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(0L).transport)
        coordinator.restRequestStarted()
        coordinator.restResponseReceived(0L, 5_000L, 30_000L, hasNextPageToken = false)
        assertEquals(YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS - 1L, coordinator.next(1L).waitMs)
        coordinator.networkChanged(2L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.WAIT, coordinator.next(2L).transport)
        assertEquals(YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS - 2L, coordinator.next(2L).waitMs)
    }

    @Test
    fun aNetworkHandoffPromptsOneReconnectAndRapidCallbacksAreDebounced() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        coordinator.grpcConnectionReady()
        coordinator.networkChanged(100L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(100L).transport)
        coordinator.grpcOpenAttemptStarted(100L)

        coordinator.networkChanged(101L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.WAIT, coordinator.next(101L).transport)
        assertEquals(29_999L, coordinator.next(101L).waitMs)
        coordinator.networkChanged(102L)
        assertEquals(29_999L, coordinator.next(102L).waitMs)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(30_101L).transport)
        assertEquals(3, coordinator.snapshot(30_101L).networkChanges)
    }

    @Test
    fun aReadyChannelWithoutStreamListDataTimesOutAndRetriesWithBackoff() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        coordinator.grpcConnectionReady()
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(19_999L).transport)
        assertFalse(coordinator.grpcConnectionTimedOut(19_999L))
        assertTrue(coordinator.grpcConnectionTimedOut(20_000L))
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RETRY_GRPC,
            coordinator.grpcFailed(20_000L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        )
        assertEquals(2_000L, coordinator.next(20_000L).waitMs)
        assertEquals(0, coordinator.snapshot(20_000L).grpcPages)
    }

    @Test
    fun authFailuresTakeRenewalPathAndFreshCredentialsResumeImmediately() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.RENEW_AUTH,
            coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.AUTH)
        )
        val snapshot = coordinator.snapshot(1L)
        assertEquals(1, snapshot.authRetries)
        assertFalse(snapshot.fallbackActive)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.WAIT, coordinator.next(1L).transport)
        coordinator.authenticationRecovered(2L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(2L).transport)

        val restOnly = YouTubeChatTransportCoordinator(grpcAvailable = false)
        restOnly.restRequestStarted()
        restOnly.restRequestFailed(0L, 2_000L)
        assertEquals(
            YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS - 1L,
            restOnly.next(1L).waitMs
        )
        restOnly.authenticationRecovered(2L)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, restOnly.next(2L).transport)
    }

    @Test
    fun terminalStreamErrorsReleaseTheOpenDeadlineForProviderRecovery() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(0L).transport)
        coordinator.grpcOpenAttemptStarted(0L)
        assertEquals(
            YouTubeChatTransportCoordinator.FailureAction.HALT_TERMINAL,
            coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.TERMINAL)
        )
        // A terminal RPC result is returned to the provider, whose bounded
        // chat-not-found policy may resolve a new ID and open another stream.
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.GRPC, coordinator.next(1L).transport)
    }

    @Test
    fun restErrorsRespectFallbackFloorAndLongServerIntervalsWin() {
        val coordinator = YouTubeChatTransportCoordinator(grpcAvailable = true)
        coordinator.grpcOpenAttemptStarted(0L)
        coordinator.grpcFailed(1L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        coordinator.grpcOpenAttemptStarted(2_001L)
        coordinator.grpcFailed(2_002L, YouTubeChatTransportCoordinator.FailureKind.TRANSIENT)
        coordinator.restRequestStarted()
        coordinator.restRequestFailed(2_003L, 2_000L)
        assertEquals(YouTubeChatTransportCoordinator.REST_FALLBACK_MIN_POLL_MS, coordinator.next(2_003L).waitMs)

        val nextPollAt = 182_003L
        assertEquals(YouTubeChatTransportCoordinator.ReceiveTransport.REST, coordinator.next(nextPollAt).transport)
        coordinator.restRequestStarted()
        coordinator.restResponseReceived(nextPollAt, 5_000L, 20_000L, hasNextPageToken = true)
        assertEquals(119_999L, coordinator.next(nextPollAt).waitMs) // next recovery probe wins first
        assertEquals(1, coordinator.snapshot(nextPollAt).restPaginationResponses)

        val restOnly = YouTubeChatTransportCoordinator(grpcAvailable = false)
        restOnly.restRequestStarted()
        restOnly.restResponseReceived(0L, 240_000L, 20_000L, hasNextPageToken = true)
        assertEquals(240_000L, restOnly.next(0L).waitMs) // a longer server interval always wins
    }

    companion object { private const val SIX_HOURS_MS = 6 * 60 * 60 * 1_000L }
}
