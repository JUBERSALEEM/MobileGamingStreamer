package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The LIVE gate: a pipeline is LIVE only after its transport connected AND
 * media was sent. A connection alone must never read as LIVE.
 *
 * Pure JVM. The MediaCodec, socket and render parts are verified on a
 * device only, and the device evidence is recorded separately.
 */
class PipelineMediaGateTest {

    private fun pair(): PipelineSet =
        PipelineSet(listOf(PipelineLifecycle("landscape"), PipelineLifecycle("portrait")))

    @Test
    fun aConnectionAloneIsCONNECTEDNotLive() {
        val set = pair().startAll().onConnected("landscape")
        assertEquals(PipelineState.CONNECTED, set.byId("landscape")!!.state)
        assertFalse(set.byId("landscape")!!.state == PipelineState.LIVE)
        assertFalse(set.anyLive)
    }

    @Test
    fun mediaSentPromotesAConnectedPipelineToLive() {
        val set = pair().startAll().onConnected("landscape").onMediaSent("landscape")
        assertEquals(PipelineState.LIVE, set.byId("landscape")!!.state)
        // The sibling that has not connected is untouched.
        assertEquals(PipelineState.STARTING, set.byId("portrait")!!.state)
    }

    @Test
    fun mediaBeforeConnectionCannotPromoteToLive() {
        val set = pair().startAll().onMediaSent("landscape")
        assertEquals(PipelineState.STARTING, set.byId("landscape")!!.state)
    }

    @Test
    fun aSessionIsNotAllLiveWhileOneOutputIsOnlyConnected() {
        val set = pair().startAll()
            .onConnected("landscape").onMediaSent("landscape")
            .onConnected("portrait")
        assertFalse(set.allLive)
        assertTrue(set.anyLive)
        assertTrue(set.describe().contains("portrait: connected, waiting for media"))
    }

    @Test
    fun allLiveOnlyWhenEveryOutputHasSentMedia() {
        val set = pair().startAll()
            .onConnected("landscape").onMediaSent("landscape")
            .onConnected("portrait").onMediaSent("portrait")
        assertTrue(set.allLive)
    }

    @Test
    fun aConnectedOutputThatFailsIsFailedAndTheSiblingKeepsRunning() {
        val set = pair().startAll()
            .onConnected("landscape")
            .fail("landscape", FailureReason.TRANSPORT_FAILED)
            .onConnected("portrait").onMediaSent("portrait")
        assertEquals(PipelineState.FAILED, set.byId("landscape")!!.state)
        assertEquals(PipelineState.LIVE, set.byId("portrait")!!.state)
        assertTrue(set.sessionShouldContinue)
    }

    @Test
    fun aLateConnectAfterStopIsIgnored() {
        val set = pair().startAll().stop("landscape").onConnected("landscape")
        assertEquals(PipelineState.STOPPED, set.byId("landscape")!!.state)
    }

    @Test
    fun aLateMediaCallbackAfterStopIsIgnored() {
        val set = pair().startAll().onConnected("landscape").stop("landscape")
            .onMediaSent("landscape")
        assertEquals(PipelineState.STOPPED, set.byId("landscape")!!.state)
    }

    @Test
    fun aLateFailureAfterStopIsIgnoredSoAStopIsNotReportedAsAFault() {
        val set = pair().startAll().stop("landscape")
            .fail("landscape", FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.STOPPED, set.byId("landscape")!!.state)
    }

    @Test
    fun aLateMediaCallbackAfterFailureDoesNotResurrectTheOutput() {
        val set = pair().startAll().onConnected("landscape")
            .fail("landscape", FailureReason.TRANSPORT_FAILED)
            .onMediaSent("landscape")
        assertEquals(PipelineState.FAILED, set.byId("landscape")!!.state)
    }

    @Test
    fun startingTwiceIsIdempotentWhileConnectedOrLive() {
        val connected = pair().startAll().onConnected("landscape")
        assertEquals(connected, connected.start("landscape"))
        val live = connected.onMediaSent("landscape")
        assertEquals(live, live.start("landscape"))
    }

    @Test
    fun retryAfterFailureReturnsToStartingAndCountsTheAttempt() {
        val failed = pair().startAll().fail("landscape", FailureReason.TRANSPORT_FAILED)
        val retried = failed.start("landscape").byId("landscape")!!
        assertEquals(PipelineState.STARTING, retried.state)
        assertEquals(null, retried.failure)
        assertEquals(2, retried.startAttempts)
    }

    @Test
    fun unknownPipelineIdsChangeNothing() {
        val set = pair().startAll()
        assertEquals(set, set.onConnected("nope").onMediaSent("nope"))
    }

    @Test
    fun aConnectedPipelineIsActiveAndNotTerminal() {
        assertTrue(PipelineState.CONNECTED.isActive)
        assertFalse(PipelineState.CONNECTED.isTerminal)
    }

    @Test
    fun everyFailureReasonHasRecoveryGuidanceWithoutSecrets() {
        for (reason in FailureReason.values()) {
            val text = reason.recovery()
            assertTrue("recovery for $reason", text.isNotBlank())
            assertFalse("no URL in $reason", text.contains("://"))
            assertFalse("no key value in $reason", text.contains("key="))
        }
    }
}
