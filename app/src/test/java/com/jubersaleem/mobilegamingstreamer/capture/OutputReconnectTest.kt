package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Independent reconnection, as a pure model: the retry policy, the per-output
 * lifecycle transitions it drives, and the session-level state it produces.
 *
 * What this proves: the rules, in isolation, exactly as the engine applies
 * them. What it does NOT prove: that a real socket reconnects, that the
 * encoder keeps running through an outage, or that a receiver shows the
 * stream again. Those are device and receiver evidence, reported separately.
 */
class OutputReconnectTest {

    private val horizontal = "horizontal"
    private val vertical = "vertical"

    /** Both outputs live, as a fully started dual session. */
    private fun bothLive(): PipelineSet = PipelineSet(
        listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical))
    ).startAll()
        .onConnected(horizontal).onMediaSent(horizontal)
        .onConnected(vertical).onMediaSent(vertical)

    @Test
    fun repeatedReconnectHandshakesWithoutMediaDoNotResetRetryBudgetOrSibling() {
        var set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        repeat(OutputReconnectPolicy.MAX_ATTEMPTS) { index ->
            set = set.reconnectAttemptStarted(vertical).onConnected(vertical)
            assertEquals(PipelineState.CONNECTED, set.byId(vertical)!!.state)
            assertEquals(index + 1, set.byId(vertical)!!.reconnectAttempts)
            assertEquals(PipelineState.LIVE, set.byId(horizontal)!!.state)
            // The media deadline expired: handshake alone is not a successful recovery.
            set = set.beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        }
        assertTrue(OutputReconnectPolicy.decide(
            FailureReason.TRANSPORT_FAILED, set.byId(vertical)!!.reconnectAttempts
        ) is OutputReconnectPolicy.Decision.GiveUp)
        assertEquals(PipelineState.LIVE, set.byId(horizontal)!!.state)
    }

    @Test
    fun startupTransportFailureRecoversWithoutStoppingLiveSibling() {
        var set = PipelineSet(listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical)))
            .startAll().onConnected(horizontal).onMediaSent(horizontal)
        set = set.beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.RECONNECTING, set.byId(vertical)!!.state)
        assertTrue(set.sessionShouldContinue)
        set = set.reconnectAttemptStarted(vertical).onConnected(vertical).onMediaSent(vertical)
        assertTrue(set.allLive)
        assertEquals(0, set.byId(vertical)!!.reconnectAttempts)
    }

    @Test
    fun startupRetryExhaustionPreservesHealthySibling() {
        var set = PipelineSet(listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical)))
            .startAll().onConnected(horizontal).onMediaSent(horizontal)
        repeat(OutputReconnectPolicy.MAX_ATTEMPTS) {
            set = set.beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
                .reconnectAttemptStarted(vertical)
        }
        assertTrue(OutputReconnectPolicy.decide(FailureReason.TRANSPORT_FAILED,
            set.byId(vertical)!!.reconnectAttempts) is OutputReconnectPolicy.Decision.GiveUp)
        set = set.fail(vertical, FailureReason.TRANSPORT_FAILED)
        assertTrue(set.sessionShouldContinue)
        assertEquals(PipelineState.LIVE, set.byId(horizontal)!!.state)
    }

    // ---- backoff and budget ------------------------------------------------

    @Test
    fun backoffDoublesFromTwoSecondsAndStopsAtThirtySeconds() {
        assertEquals(2_000L, OutputReconnectPolicy.delayFor(1))
        assertEquals(4_000L, OutputReconnectPolicy.delayFor(2))
        assertEquals(8_000L, OutputReconnectPolicy.delayFor(3))
        assertEquals(16_000L, OutputReconnectPolicy.delayFor(4))
        assertEquals(30_000L, OutputReconnectPolicy.delayFor(5))
        assertEquals(30_000L, OutputReconnectPolicy.delayFor(40))
    }

    @Test
    fun backoffNeverExceedsTheCapForAnyAttempt() {
        for (attempt in 1..100) {
            assertTrue(attempt.toString(), OutputReconnectPolicy.delayFor(attempt) <= OutputReconnectPolicy.MAX_DELAY_MS)
        }
    }

    @Test
    fun backoffRejectsAZeroBasedAttempt() {
        try {
            OutputReconnectPolicy.delayFor(0)
            fail("attempt numbers are 1-based")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun aRecoverableLossIsRetriedWithinTheBudget() {
        val decision = OutputReconnectPolicy.decide(FailureReason.TRANSPORT_FAILED, attemptsUsed = 0)
        assertEquals(OutputReconnectPolicy.Decision.Retry(attempt = 1, delayMs = 2_000L), decision)
    }

    @Test
    fun theRetryBudgetIsBoundedAndNeverRetriesForever() {
        // Simulate a flapping endpoint: every attempt fails recoverably.
        var used = 0
        var retries = 0
        while (true) {
            when (val decision = OutputReconnectPolicy.decide(FailureReason.TRANSPORT_FAILED, used)) {
                is OutputReconnectPolicy.Decision.Retry -> {
                    retries++
                    used = decision.attempt
                    if (retries > 1_000) fail("retry loop is unbounded")
                }
                is OutputReconnectPolicy.Decision.GiveUp -> break
            }
        }
        assertEquals(OutputReconnectPolicy.MAX_ATTEMPTS, retries)
    }

    @Test
    fun everyPermanentFailureGivesUpAtOnce() {
        val permanent = listOf(
            FailureReason.TLS_VALIDATION_FAILED,
            FailureReason.TLS_DOWNGRADE_BLOCKED,
            FailureReason.INVALID_ENDPOINT,
            FailureReason.SERVER_REJECTED,
            FailureReason.AUTH_REFUSED,
            FailureReason.ENCODER_UNAVAILABLE,
            FailureReason.CAPTURE_LOST,
            FailureReason.INTERNAL
        )
        for (reason in permanent) {
            assertFalse("$reason must not be recoverable", reason.isRecoverable)
            assertTrue(
                "$reason must not be retried",
                OutputReconnectPolicy.decide(reason, attemptsUsed = 0) is OutputReconnectPolicy.Decision.GiveUp
            )
        }
    }

    @Test
    fun productionRtmpFailureMarkersStayTerminalAcrossAppReconnectPolicy() {
        val terminal = mapOf(
            "TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED at SOCKET_CONNECTING" to FailureReason.TLS_VALIDATION_FAILED,
            "RTMP reconnect rejected (TLS_DOWNGRADE_BLOCKED)" to FailureReason.TLS_DOWNGRADE_BLOCKED,
            "RTMP endpoint rejected (ENDPOINT_INVALID)" to FailureReason.INVALID_ENDPOINT,
            "RTMP server rejected a command" to FailureReason.SERVER_REJECTED,
            "RTMP server rejected (NetConnection.Connect.Rejected)" to FailureReason.SERVER_REJECTED,
            "RTMP server rejected (NetStream.Publish.BadName)" to FailureReason.SERVER_REJECTED,
            "RTMP server rejected (NetStream.Publish.Denied)" to FailureReason.SERVER_REJECTED,
            "RTMP server rejected (NetStream.Publish.Rejected)" to FailureReason.SERVER_REJECTED
        )
        for ((message, expected) in terminal) {
            val classified = FailureReason.fromRtmpConnectionFailure(message)
            assertEquals(message, expected, classified)
            assertFalse("$classified must not be retried", classified.isRecoverable)
            assertTrue(
                "$classified must fail without an automatic reconnect",
                OutputReconnectPolicy.decide(classified, attemptsUsed = 0) is OutputReconnectPolicy.Decision.GiveUp
            )
        }

        assertEquals(
            FailureReason.TRANSPORT_TIMEOUT,
            FailureReason.fromRtmpConnectionFailure("TRANSPORT_TIMEOUT at SOCKET_CONNECTING")
        )
        assertEquals(
            FailureReason.DNS_LOOKUP_FAILED,
            FailureReason.fromRtmpConnectionFailure("DNS_LOOKUP_FAILED at SOCKET_CONNECTING")
        )
        assertEquals(
            FailureReason.TLS_NEGOTIATION_FAILED,
            FailureReason.fromRtmpConnectionFailure("TLS_NEGOTIATION_FAILED at TLS_HANDSHAKE")
        )
        assertEquals(
            FailureReason.TLS_VALIDATION_FAILED,
            FailureReason.fromRtmpConnectionFailure("TLS_VALIDATION_FAILED at TLS_HANDSHAKE")
        )
        assertEquals(
            FailureReason.TRANSPORT_FAILED,
            FailureReason.fromRtmpConnectionFailure("RTMP server rejected (NetStream.Publish.Failed)")
        )
        for (reason in terminal.values.distinct()) {
            assertFalse(reason.describe().contains("PRIVATE_KEY"))
            assertFalse(reason.recovery().contains("PRIVATE_KEY"))
            assertFalse(reason.recovery().contains("://"))
        }
    }

    @Test
    fun onlyTransportLayerFailuresAreRecoverable() {
        val recoverable = listOf(
            FailureReason.TRANSPORT_FAILED,
            FailureReason.DNS_LOOKUP_FAILED,
            FailureReason.TRANSPORT_TIMEOUT,
            FailureReason.TLS_NEGOTIATION_FAILED
        )
        recoverable.forEach { assertTrue("$it must be recoverable", it.isRecoverable) }
        assertEquals(recoverable, FailureReason.values().filter { it.isRecoverable })
        for (reason in recoverable) {
            assertTrue(
                "$reason must be retried within budget",
                OutputReconnectPolicy.decide(reason, attemptsUsed = 0) is OutputReconnectPolicy.Decision.Retry
            )
        }
        assertFalse(FailureReason.TLS_VALIDATION_FAILED.isRecoverable)
    }

    @Test
    fun aRefusedStreamKeyIsPermanentAndSaysToCheckTheKeyWithoutEchoingIt() {
        val text = FailureReason.AUTH_REFUSED.recovery()
        assertTrue(text.contains("stream key"))
        assertFalse(text.contains("key="))
        assertFalse(text.contains("://"))
    }

    // ---- per-output transitions -------------------------------------------

    @Test
    fun aLiveOutputLosingItsTransportEntersRecoveryNotFailure() {
        val lost = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.RECONNECTING, lost.byId(vertical)!!.state)
        assertFalse("a recovering output is not LIVE", lost.byId(vertical)!!.state == PipelineState.LIVE)
        assertTrue("a recovering output is still active", lost.byId(vertical)!!.state.isActive)
        assertFalse("a recovering output is not terminal", lost.byId(vertical)!!.state.isTerminal)
    }

    @Test
    fun theHealthySiblingIsUntouchedWhileAnotherRecovers() {
        val lost = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(bothLive().byId(horizontal), lost.byId(horizontal))
        assertTrue(lost.byId(horizontal)!!.state == PipelineState.LIVE)
    }

    @Test
    fun startupTransportFailureEntersBoundedRecovery() {
        val starting = PipelineSet(listOf(PipelineLifecycle(vertical))).startAll()
        val result = starting.beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.RECONNECTING, result.byId(vertical)!!.state)
        assertEquals(0, result.byId(vertical)!!.reconnectAttempts)
        assertTrue(result.sessionShouldContinue)
    }

    @Test
    fun aRecoveringOutputReturnsToLiveOnlyThroughConnectAndMedia() {
        var set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        set = set.reconnectAttemptStarted(vertical)
        assertEquals(PipelineState.RECONNECTING, set.byId(vertical)!!.state)

        // Connecting alone is not media.
        set = set.onConnected(vertical)
        assertEquals(PipelineState.CONNECTED, set.byId(vertical)!!.state)
        assertFalse(set.allLive)

        set = set.onMediaSent(vertical)
        assertEquals(PipelineState.LIVE, set.byId(vertical)!!.state)
        assertTrue(set.allLive)
    }

    @Test
    fun mediaCannotPromoteARecoveringOutputThatHasNotReconnected() {
        val set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .onMediaSent(vertical)
        assertEquals(
            "a stale media event must not promote a RECONNECTING output",
            PipelineState.RECONNECTING,
            set.byId(vertical)!!.state
        )
    }

    @Test
    fun aSuccessfulRecoveryResetsTheBudgetForTheNextOutage() {
        var set = bothLive()
        repeat(3) {
            set = set.beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
                .reconnectAttemptStarted(vertical)
        }
        assertEquals(3, set.byId(vertical)!!.reconnectAttempts)
        set = set.onConnected(vertical).onMediaSent(vertical)
        assertEquals("the budget renews once the output is LIVE again", 0, set.byId(vertical)!!.reconnectAttempts)
    }

    @Test
    fun theBudgetIsSharedAcrossAnOutageUntilTheOutputIsLiveAgain() {
        // Connected, then dropped before media: the same outage continues.
        var set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .reconnectAttemptStarted(vertical)
            .onConnected(vertical)
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(1, set.byId(vertical)!!.reconnectAttempts)
        set = set.reconnectAttemptStarted(vertical)
        assertEquals(2, set.byId(vertical)!!.reconnectAttempts)
    }

    @Test
    fun aPermanentFailureDuringRecoveryFailsTheOutputForGood() {
        val set = bothLive()
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .fail(vertical, FailureReason.AUTH_REFUSED)
        assertEquals(PipelineState.FAILED, set.byId(vertical)!!.state)
        assertEquals(FailureReason.AUTH_REFUSED, set.byId(vertical)!!.failure)
        assertTrue("the healthy sibling keeps running", set.byId(horizontal)!!.state == PipelineState.LIVE)
    }

    @Test
    fun aFailedOutputIsNotRestartedByLateConnectOrMediaEvents() {
        val failed = bothLive().fail(vertical, FailureReason.TRANSPORT_FAILED)
        val late = failed.onConnected(vertical).onMediaSent(vertical)
        assertEquals(PipelineState.FAILED, late.byId(vertical)!!.state)
        assertFalse(late.byId(vertical)!!.state == PipelineState.LIVE)
    }

    // ---- stop, and stale events, must never resurrect an output ------------

    @Test
    fun stopDuringRecoveryEndsTheOutputAndNothingResurrectsIt() {
        var set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .reconnectAttemptStarted(vertical)
        set = set.stop(vertical)
        assertEquals(PipelineState.STOPPED, set.byId(vertical)!!.state)

        // A retry that fires late, or a stale connect, must not restart it.
        val afterLateEvents = set
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .reconnectAttemptStarted(vertical)
            .onConnected(vertical)
            .onMediaSent(vertical)
            .fail(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.STOPPED, afterLateEvents.byId(vertical)!!.state)
        assertNull(afterLateEvents.byId(vertical)!!.failure)
    }

    @Test
    fun aLateFailureAfterStopDoesNotReportAFault() {
        val set = bothLive().stop(vertical).fail(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.STOPPED, set.byId(vertical)!!.state)
        assertNull(set.byId(vertical)!!.failure)
    }

    @Test
    fun stopAllEndsReconnectingOutputsAndTheSessionShouldNotContinue() {
        val set = bothLive()
            .beginReconnect(horizontal, FailureReason.TRANSPORT_FAILED)
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .stopAll()
        assertTrue(set.allEnded)
        assertFalse(set.sessionShouldContinue)
    }

    @Test
    fun aRecoveringOutputKeepsTheSessionAlive() {
        val set = PipelineSet(listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical)))
            .startAll()
            .onConnected(horizontal).onMediaSent(horizontal)
            .onConnected(vertical).onMediaSent(vertical)
            .fail(vertical, FailureReason.AUTH_REFUSED)
            .beginReconnect(horizontal, FailureReason.TRANSPORT_FAILED)
        assertTrue("a recovering output still counts as running", set.sessionShouldContinue)
        assertFalse(set.allEnded)
    }

    // ---- session-level state ----------------------------------------------

    @Test
    fun oneLiveOneRecoveringAfterStartupIsPartialNotLive() {
        val set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun bothRecoveringAfterStartupIsReconnectingNotConnecting() {
        val set = bothLive()
            .beginReconnect(horizontal, FailureReason.TRANSPORT_FAILED)
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.RECONNECTING, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun aRecoveringOutputWithAFailedSiblingIsReconnectingAndStillContinues() {
        val set = bothLive()
            .fail(horizontal, FailureReason.AUTH_REFUSED)
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.RECONNECTING, set.sessionOverall(startupComplete = true))
        assertTrue(set.sessionShouldContinue)
    }

    @Test
    fun reconnectingBeforeStartupCompletesStaysConnectingAndIsRolledBackElsewhere() {
        // Before every output has been live once, the session never reports RECONNECTING:
        // the startup rule rolls back, so it stays a startup state.
        val set = PipelineSet(listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical)))
            .startAll()
            .onConnected(horizontal).onMediaSent(horizontal)
            .onConnected(vertical)
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertFalse(set.sessionOverall(startupComplete = false) == SessionOverall.RECONNECTING)
        assertFalse(set.sessionOverall(startupComplete = false) == SessionOverall.LIVE)
    }

    @Test
    fun recoveredSessionReturnsToLiveOnlyWhenEveryOutputIsLiveAgain() {
        var set = bothLive().beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
        set = set.reconnectAttemptStarted(vertical).onConnected(vertical)
        assertEquals("connected is not live yet", SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
        set = set.onMediaSent(vertical)
        assertEquals(SessionOverall.LIVE, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun aReconnectingOutputIsDescribedWithItsAttemptAndNeverAsLive() {
        val set = bothLive()
            .beginReconnect(vertical, FailureReason.TRANSPORT_FAILED)
            .reconnectAttemptStarted(vertical)
        val text = set.describe()
        assertTrue(text, text.contains("vertical: reconnecting (attempt 1 of ${OutputReconnectPolicy.MAX_ATTEMPTS})"))
        assertTrue(text, text.contains("horizontal: live"))
        assertFalse(text, text.contains("vertical: live"))
    }

    @Test
    fun aSessionWithNoRecoveryIsUnchangedByTheNewState() {
        assertEquals(SessionOverall.LIVE, bothLive().sessionOverall(startupComplete = true))
        assertEquals(
            SessionOverall.ENDED,
            PipelineSet(listOf(PipelineLifecycle(horizontal))).stopAll().sessionOverall(startupComplete = true)
        )
    }
}
