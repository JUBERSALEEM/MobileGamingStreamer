package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Bounded, session-owned correlation. An exact codec PTS match is required;
 * absence, collisions, timestamp rewriting or duplicate encoder output is unknown,
 * never evidence that the receiver decoded or displayed a frame. No media is kept.
 * Callbacks may arrive in any order (codec output can race the EGL swap return). */
internal class VideoFrameLineage(private val sessionId: Long, capacity: Int = 4096) {
    init { require(sessionId > 0 && capacity in 16..8192) }
    data class Match(val sessionId: Long, val encoderGroupId: String, val destinationId: String,
        val captureGeneration: Long, val captureSequence: Long?,
        val producerTimestampNs: Long?, val codecPtsUs: Long, val transportGeneration: Long,
        val senderGeneration: Long, val socketWriteAtMs: Long)
    private val keys = LongArray(capacity) { -1L }
    private val generation = LongArray(capacity)
    private val sequence = LongArray(capacity)
    private val producer = LongArray(capacity)
    private val stage = IntArray(capacity)
    private fun slot(ptsUs: Long): Int {
        var x = ptsUs xor (ptsUs ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 33)
        return ((x and Long.MAX_VALUE) % keys.size).toInt()
    }
    @Synchronized fun offer(ptsNs: Long, captureGeneration: Long, captureSequence: Long, producerTimestampNs: Long): Boolean {
        if (ptsNs < 0 || captureGeneration <= 0 || captureSequence < 0 ||
            (captureSequence > 0 && producerTimestampNs < 0)) return false
        val pts = ptsNs / 1_000
        val i = slot(pts)
        // Two offered frames with the same microsecond cannot be distinguished.
        if (keys[i] == pts) { stage[i] = AMBIGUOUS; return false }
        keys[i] = pts; generation[i] = captureGeneration; sequence[i] = captureSequence
        producer[i] = producerTimestampNs; stage[i] = OFFERED
        return true
    }
    /** Must be called by the draw owner before publication to the EGL worker. */
    @Synchronized fun rendered(ptsNs: Long, sampledScreen: Boolean) {
        if (ptsNs < 0) return
        val pts = ptsNs / 1_000; val i = slot(pts)
        if (keys[i] != pts || stage[i] and AMBIGUOUS != 0) return
        if (sampledScreen && sequence[i] == 0L) { stage[i] = AMBIGUOUS; return }
        if (!sampledScreen) { sequence[i] = 0; producer[i] = -1 }
        stage[i] = stage[i] or RENDERED
    }
    @Synchronized fun cancel(ptsNs: Long) {
        if (ptsNs < 0) return
        val pts = ptsNs / 1_000; val i = slot(pts)
        if (keys[i] == pts) { keys[i] = -1; stage[i] = 0 }
    }
    @Synchronized fun presented(ptsNs: Long) {
        if (ptsNs < 0) return
        val pts = ptsNs / 1_000; val i = slot(pts)
        if (keys[i] == pts && stage[i] and AMBIGUOUS == 0) stage[i] = stage[i] or PRESENTED
    }
    @Synchronized fun encoded(ptsUs: Long) {
        if (ptsUs < 0) return
        val i = slot(ptsUs)
        if (keys[i] != ptsUs || stage[i] and AMBIGUOUS != 0) return
        stage[i] = if (stage[i] and ENCODED != 0) AMBIGUOUS else stage[i] or ENCODED
    }
    @Synchronized fun match(captureGeneration: Long, stats: DeliveryStats.Snapshot?, nowMs: Long,
        ownerGeneration: Long, encoderGroupId: String, destinationId: String): Match? {
        if (ownerGeneration <= 0 || encoderGroupId.isBlank() || destinationId.isBlank() || stats == null ||
            stats.failure != null || stats.event != DeliveryStats.Event.PUBLISH_ACCEPTED) return null
        val pts = stats.lastVideoMediaPtsUs ?: return null
        val at = stats.lastVideoMediaMs ?: return null
        if (pts < 0 || nowMs < at || nowMs - at >= 10_000) return null
        val i = slot(pts)
        if (keys[i] != pts || generation[i] != captureGeneration || stage[i] != COMPLETE) return null
        return Match(sessionId, encoderGroupId, destinationId, captureGeneration, sequence[i].takeIf { it > 0 },
            producer[i].takeIf { it >= 0 }, pts, ownerGeneration, stats.generation, at)
    }
    private companion object {
        const val OFFERED = 1
        const val PRESENTED = 2
        const val ENCODED = 4
        const val AMBIGUOUS = 8
        const val RENDERED = 16
        const val COMPLETE = OFFERED or RENDERED or PRESENTED or ENCODED
    }
}
