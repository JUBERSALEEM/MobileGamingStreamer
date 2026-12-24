package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Bounded, session-owned correlation. An exact codec PTS match is required;
 * absence, collisions, timestamp rewriting or duplicate encoder output is unknown,
 * never evidence that the receiver decoded or displayed a frame. No media is kept.
 * Callbacks may arrive in any order (codec output can race the EGL swap return). */
internal class VideoFrameLineage(private val sessionId: Long, capacity: Int = 4096,
    private val socketClockMs: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    init { require(sessionId > 0 && capacity in 16..8192) }
    data class Match(val sessionId: Long, val encoderGroupId: String, val destinationId: String,
        val captureGeneration: Long, val captureSequence: Long?,
        val producerTimestampNs: Long?, val codecPtsUs: Long, val transportGeneration: Long,
        val senderGeneration: Long, val socketWriteAtMs: Long,
        val captureAcquiredAtMs: Long?, val encodedAtMs: Long,
        val encoderGeneration: Long = 1L) {
        val sampledScreen: Boolean
            get() = captureSequence != null && producerTimestampNs != null && captureAcquiredAtMs != null
    }
    private val keys = LongArray(capacity) { -1L }
    private val generation = LongArray(capacity)
    private val encoderGen = LongArray(capacity) { 1L }
    private val sequence = LongArray(capacity)
    private val producer = LongArray(capacity)
    private val acquiredAt = LongArray(capacity) { -1L }
    private val encodedAt = LongArray(capacity) { -1L }
    private val stage = IntArray(capacity)
    private var currentEncoderGeneration = 1L
    // A bounded hash slot alone cannot remember an evicted or cancelled PTS.
    // Retain owner-lifetime high-water marks to prevent late callbacks from
    // being attributed to a later offer with the same presentation time.
    private var lastOfferedPts = -1L
    private var lastEncodedPts = -1L
    private var lastEncodedAt = -1L
    private var codecAmbiguous = false
    @Synchronized fun advanceEncoderGeneration(nextGeneration: Long): Boolean {
        if (nextGeneration <= currentEncoderGeneration) return false
        currentEncoderGeneration = nextGeneration
        codecAmbiguous = false
        return true
    }
    @Synchronized fun currentEncoderGeneration(): Long = currentEncoderGeneration
    private fun slot(ptsUs: Long): Int {
        var x = ptsUs xor (ptsUs ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 33)
        return ((x and Long.MAX_VALUE) % keys.size).toInt()
    }
    @Synchronized fun offer(ptsNs: Long, captureGeneration: Long, captureSequence: Long,
        producerTimestampNs: Long, captureAcquiredAtMs: Long): Boolean {
        if (ptsNs < 0 || captureGeneration <= 0 || captureSequence < 0 ||
            (captureSequence > 0 && (producerTimestampNs < 0 || captureAcquiredAtMs < 0))) return false
        val pts = ptsNs / 1_000
        val i = slot(pts)
        // Two offers with the same (microsecond-truncated) PTS are never
        // distinguishable, even after cancellation or hash-slot eviction.
        if (lastOfferedPts >= 0L && pts <= lastOfferedPts) {
            if (keys[i] == pts) stage[i] = AMBIGUOUS
            return false
        }
        lastOfferedPts = pts
        keys[i] = pts; generation[i] = captureGeneration; encoderGen[i] = currentEncoderGeneration
        sequence[i] = captureSequence; producer[i] = producerTimestampNs; acquiredAt[i] = captureAcquiredAtMs
        encodedAt[i] = -1L; stage[i] = OFFERED
        return true
    }
    /** Must be called by the draw owner before publication to the EGL worker. */
    @Synchronized fun rendered(ptsNs: Long, sampledScreen: Boolean) {
        if (ptsNs < 0) return
        val pts = ptsNs / 1_000; val i = slot(pts)
        if (keys[i] != pts || encoderGen[i] != currentEncoderGeneration || stage[i] and AMBIGUOUS != 0) return
        if (sampledScreen && sequence[i] == 0L) { stage[i] = AMBIGUOUS; return }
        if (!sampledScreen) { sequence[i] = 0; producer[i] = -1; acquiredAt[i] = -1 }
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
        if (keys[i] == pts && encoderGen[i] == currentEncoderGeneration && stage[i] and AMBIGUOUS == 0) stage[i] = stage[i] or PRESENTED
    }
    @Synchronized fun encoded(ptsUs: Long, encoderGeneration: Long = currentEncoderGeneration) {
        if (codecAmbiguous || encoderGeneration != currentEncoderGeneration) return
        val at = socketClockMs()
        // The callback itself is ordered evidence even when its offered slot
        // was evicted. A duplicate, regression or backwards clock poisons this
        // codec owner's attribution rather than matching a different frame.
        if (ptsUs < 0 || at < 0 || (lastEncodedPts >= 0L && ptsUs <= lastEncodedPts) ||
            (lastEncodedAt >= 0L && at < lastEncodedAt)) {
            codecAmbiguous = true
            return
        }
        lastEncodedPts = ptsUs; lastEncodedAt = at
        val i = slot(ptsUs)
        if (keys[i] != ptsUs || encoderGen[i] != currentEncoderGeneration || stage[i] and AMBIGUOUS != 0) return
        encodedAt[i] = at
        stage[i] = stage[i] or ENCODED
    }
    @Synchronized fun match(captureGeneration: Long, stats: DeliveryStats.Snapshot?, nowMs: Long,
        ownerGeneration: Long, encoderGroupId: String, destinationId: String,
        expectedEncoderGeneration: Long = currentEncoderGeneration): Match? {
        if (codecAmbiguous || ownerGeneration <= 0 || encoderGroupId.isBlank() || destinationId.isBlank() || stats == null ||
            stats.generation <= 0 || stats.failure != null || stats.event != DeliveryStats.Event.PUBLISH_ACCEPTED ||
            stats.eventMs < 0 || nowMs < stats.eventMs) return null
        val pts = stats.lastVideoMediaPtsUs ?: return null
        val at = stats.lastVideoMediaMs ?: return null
        if (pts < 0 || at < 0 || nowMs < at || nowMs - at >= 10_000) return null
        val i = slot(pts)
        if (keys[i] != pts || generation[i] != captureGeneration || encoderGen[i] != currentEncoderGeneration || encoderGen[i] != expectedEncoderGeneration || stage[i] != COMPLETE) return null
        val encoded = encodedAt[i]
        // Strictly after publish: queued media from an old socket cannot qualify
        // the newly published transport, even if the captured frame matches.
        if (encoded <= stats.eventMs || encoded > at || nowMs - encoded >= 10_000) return null
        val captureAt = acquiredAt[i].takeIf { sequence[i] > 0 }
        if (captureAt != null && (captureAt < 0 || captureAt > encoded || nowMs - captureAt >= 10_000)) return null
        return Match(sessionId, encoderGroupId, destinationId, captureGeneration, sequence[i].takeIf { it > 0 },
            producer[i].takeIf { it >= 0 }, pts, ownerGeneration, stats.generation, at, captureAt, encoded,
            encoderGen[i])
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
