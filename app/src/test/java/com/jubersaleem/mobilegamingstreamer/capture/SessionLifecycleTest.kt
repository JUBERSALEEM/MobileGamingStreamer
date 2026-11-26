package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dual-session lifecycle: overall LIVE, partial reporting, and session identity.
 *
 * These run against the production model ([PipelineSet], [sessionOverall],
 * [DualSessionGate], [SessionScopedCallbacks]) with deterministic fakes. No
 * source text is matched.
 */
class SessionLifecycleTest {

    private val horizontal = "horizontal"
    private val vertical = "vertical"

    /** Two outputs, both IDLE, the way a dual plan starts. */
    private fun fresh(): PipelineSet =
        PipelineSet(listOf(PipelineLifecycle(horizontal), PipelineLifecycle(vertical)))

    /** Both outputs started and connected, no media yet. */
    private fun bothConnected(): PipelineSet =
        fresh().startAll().onConnected(horizontal).onConnected(vertical)

    private fun bothLive(): PipelineSet =
        bothConnected().onMediaSent(horizontal).onMediaSent(vertical)

    // ---- Overall LIVE requires every output -------------------------------

    @Test
    fun horizontalLiveAloneIsPartialNeverOverallLive() {
        val set = bothConnected().onMediaSent(horizontal)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
        assertFalse(set.allLive)
    }

    @Test
    fun verticalLiveAloneIsAlsoPartial() {
        val set = bothConnected().onMediaSent(vertical)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun bothLiveIsOverallLive() {
        assertEquals(SessionOverall.LIVE, bothLive().sessionOverall(startupComplete = true))
    }

    @Test
    fun connectedWithoutMediaIsNeverLive() {
        val set = bothConnected()
        assertFalse(set.allLive)
        assertEquals(SessionOverall.CONNECTING, set.sessionOverall(startupComplete = false))
        assertEquals(SessionOverall.CONNECTING, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun startupIncompleteWithOneLiveIsConnectingNotPartial() {
        // Before every output has been live once, the startup rule applies:
        // the session is still connecting and is rolled back if it stays incomplete.
        val set = bothConnected().onMediaSent(horizontal)
        assertEquals(SessionOverall.CONNECTING, set.sessionOverall(startupComplete = false))
    }

    @Test
    fun emptyOrAllStoppedSetIsEnded() {
        assertEquals(SessionOverall.ENDED, PipelineSet(emptyList()).sessionOverall(startupComplete = true))
        assertEquals(SessionOverall.ENDED, bothLive().stopAll().sessionOverall(startupComplete = true))
    }

    @Test
    fun emptySetIsNeverAllLive() {
        assertFalse(PipelineSet(emptyList()).allLive)
    }

    // ---- Partial failure keeps the sibling, and the report names the loss --

    @Test
    fun oneOutputDroppingAfterBothLiveLeavesASurvivorAndIsPartial() {
        val set = bothLive().fail(vertical, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
        assertEquals(PipelineState.LIVE, set.byId(horizontal)!!.state)
        assertEquals(PipelineState.FAILED, set.byId(vertical)!!.state)
        assertEquals(FailureReason.TRANSPORT_FAILED, set.byId(vertical)!!.failure)
        assertTrue(set.sessionShouldContinue)
    }

    @Test
    fun theSessionEndsOnlyWhenNoOutputIsLeft() {
        val set = bothLive()
            .fail(vertical, FailureReason.TRANSPORT_FAILED)
            .fail(horizontal, FailureReason.TRANSPORT_FAILED)
        assertEquals(SessionOverall.ENDED, set.sessionOverall(startupComplete = true))
        assertFalse(set.sessionShouldContinue)
    }

    @Test
    fun aDroppedTransportIsNotLeftLive() {
        // The disconnect path marks the output FAILED. It must not keep LIVE.
        val set = bothLive().fail(horizontal, FailureReason.TRANSPORT_FAILED)
        assertFalse(set.byId(horizontal)!!.state == PipelineState.LIVE)
        assertFalse(set.allLive)
    }

    @Test
    fun aLateMediaReportAfterFailureCannotRevive() {
        val failed = bothConnected().fail(vertical, FailureReason.TRANSPORT_FAILED)
        val late = failed.onMediaSent(vertical)
        assertEquals(PipelineState.FAILED, late.byId(vertical)!!.state)
        assertEquals(SessionOverall.CONNECTING, late.sessionOverall(startupComplete = false))
    }

    @Test
    fun aLateConnectAfterStopIsIgnored() {
        val stopped = fresh().start(vertical).stop(vertical)
        assertEquals(PipelineState.STOPPED, stopped.onConnected(vertical).byId(vertical)!!.state)
    }

    @Test
    fun aDeliberateStopIsNotAFailure() {
        val set = bothLive().stop(vertical)
        assertEquals(PipelineState.STOPPED, set.byId(vertical)!!.state)
        assertEquals(null, set.byId(vertical)!!.failure)
        assertEquals(SessionOverall.PARTIAL, set.sessionOverall(startupComplete = true))
    }

    @Test
    fun aFailedOutputCanRestartIntoStartingWithTheAttemptCounted() {
        // The reconnect path: FAILED goes back to STARTING and the attempt
        // count grows, so the bounded retry budget reads from the model
        // itself. The sibling output is untouched by the restart.
        val before = bothLive().fail(horizontal, FailureReason.TRANSPORT_FAILED)
        val restarted = before.start(horizontal)
        assertEquals(PipelineState.STARTING, restarted.byId(horizontal)!!.state)
        assertEquals(null, restarted.byId(horizontal)!!.failure)
        assertEquals(2, restarted.byId(horizontal)!!.startAttempts)
        assertEquals(PipelineState.LIVE, restarted.byId(vertical)!!.state)
    }

    // ---- Session identity ---------------------------------------------------

    @Test
    fun aCurrentTokenIsAcceptedAndAnEndedOneIsNot() {
        val gate = DualSessionGate()
        val first = gate.begin()
        assertTrue(gate.accepts(first))
        gate.invalidate()
        assertFalse(gate.accepts(first))
    }

    @Test
    fun aNewSessionRejectsEveryEarlierToken() {
        val gate = DualSessionGate()
        val first = gate.begin()
        val second = gate.begin()
        assertFalse(gate.accepts(first))
        assertTrue(gate.accepts(second))
    }

    @Test
    fun zeroIsNeverAnAcceptedToken() {
        assertFalse(DualSessionGate().accepts(0L))
    }

    private class RecordingCallbacks : DualEngineEvents {
        val events = mutableListOf<String>()
        override fun onPipelineLive(id: String) { events += "live:$id" }
        override fun onPipelineFailed(id: String, reason: FailureReason) { events += "failed:$id" }
        override fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason) {
            events += "reconnecting:$id:$attempt"
        }
        override fun onRenderFps(fps: Double) { events += "fps" }
        override fun onAllPipelinesEnded() { events += "ended" }
    }

    @Test
    fun aStaleEngineCallbackIsDroppedAfterReleaseAndNeverReachesTheNextSession() {
        val gate = DualSessionGate()
        val sink = RecordingCallbacks()

        // Session 1 starts, then the engine is released.
        val firstToken = gate.begin()
        val firstEngine = SessionScopedCallbacks(gate, firstToken, sink)
        gate.invalidate()

        // A callback queued from the released engine fires late.
        firstEngine.onPipelineLive(horizontal)
        firstEngine.onPipelineFailed(vertical, FailureReason.TRANSPORT_FAILED)

        // Session 2 starts with its own engine.
        val secondToken = gate.begin()
        val secondEngine = SessionScopedCallbacks(gate, secondToken, sink)
        secondEngine.onPipelineLive(vertical)

        assertEquals(listOf("live:vertical"), sink.events)
    }

    @Test
    fun aRefusedEngineCannotDeliverCallbacks() {
        val gate = DualSessionGate()
        val sink = RecordingCallbacks()
        val token = gate.begin()
        val engine = SessionScopedCallbacks(gate, token, sink)
        gate.invalidate()
        engine.onAllPipelinesEnded()
        engine.onRenderFps(60.0)
        assertTrue(sink.events.isEmpty())
    }

    @Test
    fun aCurrentEngineForwardsEveryCallbackKind() {
        val gate = DualSessionGate()
        val sink = RecordingCallbacks()
        val engine = SessionScopedCallbacks(gate, gate.begin(), sink)
        engine.onPipelineLive(horizontal)
        engine.onPipelineFailed(vertical, FailureReason.INTERNAL)
        engine.onRenderFps(60.0)
        engine.onAllPipelinesEnded()
        assertEquals(listOf("live:horizontal", "failed:vertical", "fps", "ended"), sink.events)
    }

    // ---- Reporting never leaks identifiers ---------------------------------

    @Test
    fun theDescriptionNamesOutputsAndStateOnly() {
        val text = bothLive().fail(vertical, FailureReason.TRANSPORT_FAILED).describe()
        assertTrue(text.contains("horizontal: live"))
        assertTrue(text.contains("vertical: failed"))
        assertFalse(text.contains("rtmp"))
        assertFalse(text.contains("://"))
    }
}
