package com.jubersaleem.mobilegamingstreamer.capture

/** Local encoded-byte consistency after a bitrate setter, not codec readback,
 * causation, receiver throughput, or proof a target was implemented. VBR and
 * changing scene content can make even a long observed window misleading. */
internal class BitrateOutputEffect {
    enum class State { AWAITING_OUTPUT, INCONCLUSIVE, OUTPUT_CONSISTENT, OUTPUT_ABOVE_TARGET }
    data class Evidence(val commandId: Long, val targetBps: Int, val submittedAtMs: Long,
        val state: State = State.AWAITING_OUTPUT, val endMs: Long? = null,
        val durationMs: Long = 0, val frames: Long = 0, val bytes: Long = 0,
        val encoderGeneration: Long? = null) {
        val observedBps: Double? get() = if (durationMs > 0) bytes.toDouble() * 8_000 / durationMs else null
    }
    private data class Segment(val duration: Long, val frames: Long, val bytes: Long)
    private data class Accumulator(var evidence: Evidence, var end: Long? = null,
        var duration: Long = 0, var frames: Long = 0, var bytes: Long = 0,
        val segments: java.util.ArrayDeque<Segment> = java.util.ArrayDeque())
    private val groups = mutableMapOf<String, Accumulator>()
    fun applied(group: String, id: Long, target: Int, now: Long, encoderGeneration: Long? = null) {
        require(target > 0 && now >= 0)
        groups[group] = Accumulator(Evidence(id, target, now, encoderGeneration = encoderGeneration))
    }
    fun failed(group: String) { groups.remove(group) }
    fun retain(ids: Set<String>) { groups.keys.retainAll(ids) }
    fun snapshot(): Map<String, Evidence> = groups.mapValues { it.value.evidence }
    fun observe(group: String, w: EncoderOutputEvidence.Window) {
        val a = groups[group] ?: return
        val duration = w.endMs - w.startMs
        if ((a.evidence.encoderGeneration != null && w.encoderGeneration != a.evidence.encoderGeneration) ||
            w.startMs <= a.evidence.submittedAtMs || duration !in 500..5_000 ||
            w.frames < 0 || w.bytes < 0 || a.end?.let { w.endMs <= it || w.startMs < it } == true) return
        if (a.end != null && w.startMs != a.end) {
            a.duration = 0; a.frames = 0; a.bytes = 0; a.segments.clear()
        }
        a.end = w.endMs
        val segment = Segment(duration, w.frames.coerceAtMost(1_000_000), w.bytes.coerceAtMost(1_000_000_000))
        a.segments.addLast(segment); a.duration += duration; a.frames += segment.frames; a.bytes += segment.bytes
        while (a.segments.size > 1 && a.duration - a.segments.first.duration >= 12_000) {
            val removed = a.segments.removeFirst()
            a.duration -= removed.duration; a.frames -= removed.frames; a.bytes -= removed.bytes
        }
        val observed = a.bytes.toDouble() * 8_000 / a.duration
        val state = when {
            // Sparse output is not representative. In particular, one keyframe
            // over twelve seconds cannot count as evidence of rate control.
            a.duration < 12_000 || a.frames * 1_000 < a.duration * 5 || a.bytes <= 0 -> State.INCONCLUSIVE
            observed > a.evidence.targetBps * 1.5 + 100_000 -> State.OUTPUT_ABOVE_TARGET
            else -> State.OUTPUT_CONSISTENT
        }
        a.evidence = a.evidence.copy(state = state, endMs = w.endMs,
            durationMs = a.duration, frames = a.frames, bytes = a.bytes)
    }
    /** Consistent output is a necessary safety input only, never proof of effect. */
    fun clearForRecovery(group: String, now: Long): Boolean {
        val evidence = groups[group]?.evidence ?: return true
        return evidence.state == State.OUTPUT_CONSISTENT &&
            evidence.endMs?.let { now >= it && now - it <= 5_000 } == true
    }
}
