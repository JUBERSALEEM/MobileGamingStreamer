package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Video-specific stall detection for one transport generation.
 *
 * Evidence is strictly the per-media socket-write timestamps from
 * `DeliveryStats.lastVideoMs` / `DeliveryStats.lastAudioMs` paired with
 * `DeliveryStats.generation()`. Aggregate bytes, bitrate callbacks, queue
 * depth and sent-frame counters are never consulted: audio-only traffic
 * cannot keep a video-only stall looking healthy.
 *
 * `nowMs` must come from the same monotonic clock as the DeliveryStats stamps
 * in production (`android.os.SystemClock.elapsedRealtime()`), while video/audio stamps
 * are only compared against earlier stamps from that same source.
 *
 * Pure Kotlin, Android-free: the exact production rule is exercised by JVM tests.
 */
class VideoStallDetector(
    private val stallMs: Long = DEFAULT_STALL_MS,
    private val startupGraceMs: Long = DEFAULT_STARTUP_GRACE_MS
) {
    enum class Kind { UNKNOWN, FLOWING, VIDEO_ONLY_STALL, AUDIO_ONLY_STALL, FULL_STALL }
    data class Verdict(
        val videoStalled: Boolean,
        val audioStalled: Boolean,
        val kind: Kind,
        val videoFresh: Boolean = false,
        val audioFresh: Boolean = false
    ) {
        fun anyStalled(): Boolean = videoStalled || audioStalled
    }

    private var generation = Long.MIN_VALUE
    private var startedAtMs = 0L
    private var lastVideoStamp: Long? = null
    private var lastAudioStamp: Long? = null
    private var lastVideoProgressMs = 0L
    private var lastAudioProgressMs = 0L
    private var verdict = Verdict(false, false, Kind.UNKNOWN)

    /** A generation change re-baselines; stale/out-of-order snapshots are rejected. */
    fun observe(currentGeneration: Long, videoStampMs: Long?, audioStampMs: Long?, nowMs: Long): Verdict {
        if (currentGeneration == generation) {
            // Reject a stale snapshot from an earlier tick or clock regression.
            if (nowMs < startedAtMs) return verdict
        } else {
            generation = currentGeneration
            startedAtMs = nowMs
            lastVideoStamp = videoStampMs?.takeIf { it >= 0L }
            lastAudioStamp = audioStampMs?.takeIf { it >= 0L }
            lastVideoProgressMs = if (lastVideoStamp != null) nowMs else 0L
            lastAudioProgressMs = if (lastAudioStamp != null) nowMs else 0L
            verdict = Verdict(false, false, Kind.UNKNOWN)
            return verdict
        }
        val previousVideoStamp = lastVideoStamp
        val freshVideo = videoStampMs != null && videoStampMs >= 0L &&
            (previousVideoStamp == null || videoStampMs > previousVideoStamp)
        if (freshVideo) {
            lastVideoStamp = videoStampMs
            lastVideoProgressMs = nowMs
        }
        val previousAudioStamp = lastAudioStamp
        val freshAudio = audioStampMs != null && audioStampMs >= 0L &&
            (previousAudioStamp == null || audioStampMs > previousAudioStamp)
        if (freshAudio) {
            lastAudioStamp = audioStampMs
            lastAudioProgressMs = nowMs
        }
        val grace = maxOf(stallMs, startupGraceMs)
        val videoStalled = lastVideoProgressMs > 0L && nowMs - lastVideoProgressMs >= stallMs ||
            lastVideoProgressMs == 0L && nowMs - startedAtMs >= grace
        val audioStalled = lastAudioProgressMs > 0L && nowMs - lastAudioProgressMs >= stallMs ||
            lastAudioProgressMs == 0L && nowMs - startedAtMs >= grace
        val kind = when {
            videoStalled && audioStalled -> Kind.FULL_STALL
            videoStalled -> Kind.VIDEO_ONLY_STALL
            audioStalled -> Kind.AUDIO_ONLY_STALL
            lastVideoProgressMs > 0L || lastAudioProgressMs > 0L -> Kind.FLOWING
            else -> Kind.UNKNOWN
        }
        verdict = Verdict(videoStalled, audioStalled, kind, freshVideo, freshAudio)
        return verdict
    }

    fun currentGeneration(): Long = generation

    fun reset() {
        generation = Long.MIN_VALUE
        startedAtMs = 0L
        lastVideoStamp = null
        lastAudioStamp = null
        lastVideoProgressMs = 0L
        lastAudioProgressMs = 0L
        verdict = Verdict(false, false, Kind.UNKNOWN)
    }

    companion object {
        const val DEFAULT_STALL_MS = 20_000L
        const val DEFAULT_STARTUP_GRACE_MS = 15_000L
    }
}
