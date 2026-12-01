package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 5 regression: partial failure, recovery and honest reporting.
 *
 * The directive's acceptance criteria are specific — "each destination
 * fails/reconnects/stops without terminating the other" and "do not show a
 * false success state". Phase 2 covered the state machine's transitions;
 * this pins the *reporting* contract that the dashboard and status line
 * depend on, because a state machine that is right but described wrongly
 * still shows the user a lie.
 */
class PartialFailureReportingTest {

    private fun dual(vararg specs: Pair<String, PipelineState>): PipelineSet {
        var set = PipelineSet(listOf(PipelineLifecycle("yt"), PipelineLifecycle("rtmp")))
        for ((id, state) in specs) {
            set = when (state) {
                // LIVE and FAILED are only reachable through STARTING,
                // which is the real sequence.
                PipelineState.LIVE -> set.start(id).onConnected(id).onMediaSent(id)
                PipelineState.CONNECTED -> set.start(id).onConnected(id)
                PipelineState.STARTING -> set.start(id)
                PipelineState.STOPPED -> set.stop(id)
                PipelineState.FAILED -> set.start(id).fail(id, FailureReason.TRANSPORT_FAILED)
                PipelineState.RECONNECTING ->
                    set.start(id).onConnected(id).onMediaSent(id).beginReconnect(id, FailureReason.TRANSPORT_FAILED)
                PipelineState.IDLE -> set
            }
        }
        return set
    }

    /** Read one pipeline's state without repeating the null dance. */
    private fun PipelineSet.stateOf(id: String): PipelineLifecycle = byId(id)!!

    // ---- one failing must not drag the other down -----------------

    @Test
    fun aFailedOutputLeavesTheSiblingLiveAndTheSessionRunning() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        assertTrue("the sibling is still live", set.anyLive)
        assertTrue("the session must continue", set.sessionShouldContinue)
        assertFalse("the session is not over", set.allEnded)
        assertEquals(PipelineState.LIVE, set.stateOf("yt").state)
        assertEquals(PipelineState.FAILED, set.stateOf("rtmp").state)
    }

    @Test
    fun theReverseFailureBehavesTheSameWay() {
        val set = dual("yt" to PipelineState.FAILED, "rtmp" to PipelineState.LIVE)
        assertTrue(set.anyLive)
        assertTrue(set.sessionShouldContinue)
        assertEquals(PipelineState.LIVE, set.stateOf("rtmp").state)
    }

    @Test
    fun theSessionOnlyEndsWhenNoOutputIsLeft() {
        val bothFailed = dual("yt" to PipelineState.FAILED, "rtmp" to PipelineState.FAILED)
        assertFalse(bothFailed.anyLive)
        assertFalse("nothing left to deliver", bothFailed.sessionShouldContinue)
        assertTrue(bothFailed.allEnded)
    }

    // ---- reconnecting is not the same as failing or stopping ------

    @Test
    fun reconnectingAnOutputDoesNotTouchItsSibling() {
        var set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        set = set.start("rtmp") // the recovery attempt
        assertEquals(PipelineState.STARTING, set.stateOf("rtmp").state)
        assertEquals(
            "the healthy output must be untouched by the other's retry",
            PipelineState.LIVE,
            set.stateOf("yt").state
        )
        assertTrue("still streaming on the healthy one", set.anyLive)
    }

    @Test
    fun aSuccessfulReconnectRestoresBothOutputsAndClearsTheFailure() {
        var set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        set = set.start("rtmp")
        set = set.onConnected("rtmp").onMediaSent("rtmp")
        assertTrue(set.anyLive)
        assertEquals(PipelineState.LIVE, set.stateOf("rtmp").state)
        assertEquals("a recovered output carries no stale failure", null, set.stateOf("rtmp").failure)
        assertTrue("both healthy", set.pipelines.all { it.state == PipelineState.LIVE })
    }

    @Test
    fun repeatedRetriesAreCountedSoTheUserIsNotToldItIsHealthyAfterManyFailures() {
        var set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        repeat(3) {
            set = set.start("rtmp")
            set = set.fail("rtmp", FailureReason.TRANSPORT_FAILED)
        }
        assertEquals(
            "the retry count must reflect every attempt",
            4, // 1 initial start + 3 retries
            set.stateOf("rtmp").startAttempts
        )
        assertEquals("still failing", PipelineState.FAILED, set.stateOf("rtmp").state)
        assertTrue("the healthy sibling is unaffected", set.stateOf("yt").state == PipelineState.LIVE)
    }

    // ---- stopping is deliberate, failing is not -------------------

    @Test
    fun anExplicitlyStoppedOutputIsNotReportedAsAFailure() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.STOPPED)
        assertEquals(PipelineState.STOPPED, set.stateOf("rtmp").state)
        assertEquals(
            "a deliberate stop must not look like an error",
            null,
            set.stateOf("rtmp").failure
        )
    }

    @Test
    fun aLateFailureFromAStoppedOutputIsIgnored() {
        // A transport callback can arrive after the user stopped that
        // output; it must not repaint it as failed.
        var set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.STOPPED)
        set = set.fail("rtmp", FailureReason.TRANSPORT_FAILED)
        assertEquals(PipelineState.STOPPED, set.stateOf("rtmp").state)
        assertEquals(null, set.stateOf("rtmp").failure)
    }

    // ---- what the user is actually shown -------------------------

    @Test
    fun aHalfFailedSessionNeverDescribesItselfAsSimplyLive() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        val text = set.describe()
        assertTrue("the healthy output is named", text.contains("yt"))
        assertTrue("the failed output is named", text.contains("rtmp"))
        assertTrue("and it says so plainly", text.contains("failed"))
        assertFalse(
            "a partial failure must not read as an unqualified success",
            text == "yt: live • rtmp: live"
        )
    }

    @Test
    fun theFailureDescriptionExplainsTheCauseNotJustTheState() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        val text = set.describe()
        assertTrue(
            "the user should learn why, not only that it stopped",
            text.contains(FailureReason.TRANSPORT_FAILED.describe())
        )
    }

    @Test
    fun aFullyHealthySessionDescribesBothOutputsAsLive() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.LIVE)
        val text = set.describe()
        assertTrue(text.contains("yt: live"))
        assertTrue(text.contains("rtmp: live"))
        assertFalse(text.contains("failed"))
    }

    @Test
    fun describingNeverLeaksATransportDetailOrStreamKey() {
        val set = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.FAILED)
        val text = set.describe()
        assertFalse(text.contains("rtmp://"))
        assertFalse(text.contains("key="))
        assertNotNull(text)
    }

    @Test
    fun commandsAgainstAnUnknownOutputChangeNothing() {
        val before = dual("yt" to PipelineState.LIVE, "rtmp" to PipelineState.STARTING)
        val after = before.fail("nonexistent", FailureReason.INTERNAL)
        assertEquals(before, after)
    }
}
