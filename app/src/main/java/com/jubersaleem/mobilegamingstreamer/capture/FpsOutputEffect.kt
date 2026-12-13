package com.jubersaleem.mobilegamingstreamer.capture

/** Session/coordinator-owned evidence for a render pacing command. A returned
 * render-owner callback is not encoder configuration readback, proof of causality,
 * unique captured frames or receiver playback. Post-command codec output must
 * be continuously sampled; sparse content remains inconclusive. */
internal class FpsOutputEffect {
    enum class State { AWAITING_OUTPUT, INCONCLUSIVE, OUTPUT_WITHIN_BAND, OUTPUT_ABOVE_BAND, APPLICATION_FAILED }
    data class Evidence(val commandId: Long, val targetFps: Int, val appliedAtMs: Long,
        val state: State, val outputAtMs: Long? = null, val windowMs: Long = 0,
        val frames: Long = 0, val encoderGeneration: Long? = null) {
        val outputFps: Double? get() = if (windowMs > 0) frames * 1000.0 / windowMs else null
    }
    private data class Segment(val duration: Long, val frames: Long)
    private data class Accumulator(var evidence: Evidence, var end: Long? = null,
        var duration: Long = 0, var frames: Long = 0,
        val segments: java.util.ArrayDeque<Segment> = java.util.ArrayDeque())
    private val groups = mutableMapOf<String, Accumulator>()

    fun retain(ids: Set<String>) { groups.keys.retainAll(ids) }
    fun applied(id: String, commandId: Long, targetFps: Int, at: Long, encoderGeneration: Long? = null) {
        require(targetFps > 0 && at >= 0)
        groups[id] = Accumulator(Evidence(commandId, targetFps, at, State.AWAITING_OUTPUT, encoderGeneration = encoderGeneration))
    }
    fun failed(id: String, commandId: Long, targetFps: Int, at: Long) {
        groups[id] = Accumulator(Evidence(commandId, targetFps, at, State.APPLICATION_FAILED))
    }
    fun snapshot(): Map<String, Evidence> = groups.mapValues { it.value.evidence }

    fun observe(id: String, now: Long, observation: EncoderCadenceTracker.Observation?) {
        val a = groups[id] ?: return
        if (a.evidence.state == State.APPLICATION_FAILED || observation == null ||
            (a.evidence.encoderGeneration != null && observation.encoderGeneration != a.evidence.encoderGeneration)) return
        val end = observation.atMs
        val duration = observation.windowMs
        if (duration !in 500..5_000 || end > now || end < duration || now - end > 5_000 ||
            observation.encodedFrames < 0 || end - duration <= a.evidence.appliedAtMs ||
            a.end?.let { end <= it } == true) return
        val start = end - duration
        if (a.end?.let { start != it } == true) {
            a.duration = 0; a.frames = 0; a.segments.clear()
        }
        a.end = end
        // Keep a continuous recent window of at least six seconds. At most
        // twelve 500ms windows are retained; absurd counts are bounded.
        val segment = Segment(duration, observation.encodedFrames.coerceAtMost(1_000_000))
        a.segments.addLast(segment)
        a.duration += duration
        a.frames += segment.frames
        while (a.segments.size > 1 && a.duration - a.segments.first.duration >= 6_000) {
            val removed = a.segments.removeFirst()
            a.duration -= removed.duration; a.frames -= removed.frames
        }
        val fps = a.frames * 1000.0 / a.duration
        val state = when {
            a.duration < 6_000 -> State.INCONCLUSIVE
            fps > a.evidence.targetFps * 1.2 + 2 -> State.OUTPUT_ABOVE_BAND
            // A loose 70% floor would label 42 fps as consistent with a
            // 60 fps request. Sparse demand or slower output stays unknown;
            // local cadence alone cannot diagnose the reason for the shortfall.
            fps < a.evidence.targetFps * .90 -> State.INCONCLUSIVE
            else -> State.OUTPUT_WITHIN_BAND
        }
        a.evidence = a.evidence.copy(state = state, outputAtMs = end,
            windowMs = a.duration, frames = a.frames)
    }

    /** A pacing restoration must not race ahead of missing or conflicting local
     * output. Representative-demand and other safety gates remain separate. */
    fun clearForRecovery(id: String, now: Long): Boolean {
        val evidence = groups[id]?.evidence ?: return true // no prior ASI pacing change
        return evidence.state == State.OUTPUT_WITHIN_BAND &&
            evidence.outputAtMs?.let { now >= it && now - it <= 5_000 } == true
    }
}
