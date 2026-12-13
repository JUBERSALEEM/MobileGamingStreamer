package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session-level state for a multi-output (dual) broadcast.
 *
 * Each output is a [PipelineLifecycle] with its own state. The session is a
 * derived view over those states, and it has one rule that matters most:
 * **the session is LIVE only when every required output is LIVE.** One output
 * delivering media while its sibling has not connected, or has dropped, is
 * PARTIAL, never LIVE. Reporting LIVE on a single feed would tell the user the
 * broadcast reaches both audiences when it reaches one.
 *
 * - [CONNECTING]: startup has not yet reached every output. The startup rule
 *   applies: an incomplete set is rolled back, not kept live.
 * - [PARTIAL]: startup completed once, and now at least one output is LIVE but
 *   not every output is. The session keeps running and says which feeds are down.
 * - [LIVE]: every output is LIVE.
 * - [RECONNECTING]: startup completed, no output is LIVE right now, and at least
 *   one output is inside a bounded recovery. The session keeps running.
 * - [ENDED]: no output is still active (all stopped or failed), or the set is empty.
 */
enum class SessionOverall { CONNECTING, PARTIAL, RECONNECTING, LIVE, ENDED }

/**
 * Derive the session state from the per-output states.
 *
 * [startupComplete] is true once every output has been LIVE at least once in
 * this session. Before that point a partly live set is still CONNECTING.
 */
fun PipelineSet.sessionOverall(startupComplete: Boolean): SessionOverall = when {
    pipelines.isEmpty() -> SessionOverall.ENDED
    allLive -> SessionOverall.LIVE
    !sessionShouldContinue -> SessionOverall.ENDED
    startupComplete && anyLive -> SessionOverall.PARTIAL
    startupComplete && anyReconnecting -> SessionOverall.RECONNECTING
    else -> SessionOverall.CONNECTING
}

/**
 * Session identity for callbacks from a dual engine.
 *
 * Every dual engine is created under a token from [begin]. [invalidate] ends the
 * current session, so a callback still in flight from a released engine no
 * longer matches and is dropped. Without this, a late callback from an old
 * engine could be applied to the next session's state.
 *
 * Thread-safe: callbacks arrive on the render thread and the socket threads.
 */
class DualSessionGate {
    private var current = 0L

    /** Start a new session. Returns the token its callbacks must carry. */
    @Synchronized
    fun begin(): Long {
        current += 1L
        return current
    }

    /** End the current session. Every token issued so far stops being accepted. */
    @Synchronized
    fun invalidate() {
        current += 1L
    }

    /** True only for the token of the session that is running right now. */
    @Synchronized
    fun accepts(token: Long): Boolean = token > 0L && token == current
}

/**
 * Forwards engine callbacks only while [token] is the gate's current session.
 * Stale callbacks are dropped at the boundary, before any service state is read.
 */
internal class SessionScopedCallbacks(
    private val gate: DualSessionGate,
    private val token: Long,
    private val target: DualOutputEngine.Callbacks
) : DualOutputEngine.Callbacks {
    override fun onCaptureEvent(detail: String) {
        if (gate.accepts(token)) target.onCaptureEvent(detail)
    }
    override fun onCaptureInterrupted(projection: Any?, reason: String) {
        if (gate.accepts(token)) target.onCaptureInterrupted(projection, reason)
    }
    override fun onCaptureFrame(projection: Any) {
        if (gate.accepts(token)) target.onCaptureFrame(projection)
    }
    override fun onVideoFormat(id: String, encoderGeneration: Long, width: Int, height: Int, error: String?) {
        if (gate.accepts(token)) target.onVideoFormat(id, encoderGeneration, width, height, error)
    }

    override fun onPipelineLive(id: String) {
        if (gate.accepts(token)) target.onPipelineLive(id)
    }

    override fun onPipelineFailed(id: String, reason: FailureReason) {
        if (gate.accepts(token)) target.onPipelineFailed(id, reason)
    }

    override fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason) {
        if (gate.accepts(token)) target.onPipelineReconnecting(id, attempt, reason)
    }

    override fun onPipelineBitrate(id: String, bps: Long) {
        if (gate.accepts(token)) target.onPipelineBitrate(id, bps)
    }

    override fun onRenderFps(fps: Double) {
        if (gate.accepts(token)) target.onRenderFps(fps)
    }

    override fun onAllPipelinesEnded() {
        if (gate.accepts(token)) target.onAllPipelinesEnded()
    }
}
