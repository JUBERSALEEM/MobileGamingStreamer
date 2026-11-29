package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Keeps one destination's transport backlog bounded, free of Android types so
 * it is unit tested on the JVM.
 *
 * Why this exists: RootEncoder's RTMP sender writes frames as fast as the
 * socket accepts, and its queue holds up to 400 items. A stalled connection
 * fills that queue with several seconds of media, and the backlog is then
 * flushed in a burst once the socket recovers. That burst is faster than real
 * time, and the destination rejects it. A stalled destination must not also
 * make the other destination's sends bursty, so the policy is per output.
 *
 * Behaviour:
 * - Below the high-water mark every frame is sent.
 * - At or above the high-water mark video stops being sent. Frames are dropped
 *   and the encoder is asked for a keyframe once. Dropping a delta frame breaks
 *   the reference chain, so sending resumes only at a keyframe.
 * - Resumption needs a keyframe AND a queue at or below the low-water mark.
 *   The gap between the two marks prevents flapping.
 * - Audio is not decided here: while [dropping] is true the pipeline
 *   withholds THIS output's audio copies too (the shared encode is never
 *   dropped), so a stalled output cannot bank an audio backlog that would
 *   burst out faster than real time when the socket recovers.
 */
class VideoBacklogPolicy(
    private val highWater: Int,
    private val lowWater: Int
) {
    init {
        require(highWater > 0) { "highWater must be positive" }
        require(lowWater in 0 until highWater) { "lowWater must be below highWater" }
    }

    enum class Action {
        /** Send this frame. */
        SEND,
        /** Drop this frame. */
        DROP,
        /** Drop this frame and ask the encoder for a keyframe. */
        DROP_AND_REQUEST_KEYFRAME
    }

    /**
     * True while video is being withheld from the transport. Written on the
     * drain thread, read by `sendAudio` on the audio callback thread — hence
     * volatile.
     */
    @Volatile
    var dropping: Boolean = false
        private set

    /** Video frames withheld from the transport since creation. Read by diagnostics. */
    @Volatile
    var droppedFrames: Long = 0L
        private set

    /**
     * Decide the fate of one encoded video frame.
     *
     * @param queuedItems items currently waiting in the transport queue
     * @param isKeyframe whether the encoded frame is a sync frame
     */
    fun onVideoFrame(queuedItems: Int, isKeyframe: Boolean): Action {
        if (!dropping) {
            if (queuedItems < highWater) return Action.SEND
            dropping = true
            droppedFrames++
            return Action.DROP_AND_REQUEST_KEYFRAME
        }
        if (isKeyframe && queuedItems <= lowWater) {
            dropping = false
            return Action.SEND
        }
        droppedFrames++
        return Action.DROP
    }

    companion object {
        /** Audio packets per second at 48 kHz AAC (1024 samples per packet). */
        const val AUDIO_PACKETS_PER_SECOND = 47

        /**
         * High-water mark for an output at [fps]: about half a second of
         * media (video frames plus audio packets arrive at [fps] + 47 items
         * per second, so half of that per half second, rounded up). Kept to
         * half a second so a stall can never bank more than a sub-second
         * burst for the socket to flush faster than real time on recovery —
         * that burst is what YouTube rejects with "your encoder is sending
         * data faster than realtime".
         */
        fun highWaterFor(fps: Int): Int =
            (fps.coerceAtLeast(1) + AUDIO_PACKETS_PER_SECOND + 1) / 2

        /** Low-water mark: a quarter of the high-water mark. */
        fun lowWaterFor(fps: Int): Int = highWaterFor(fps) / 4

        /**
         * Capacity to give the transport queue: two high-water marks (about a
         * second of media), so the queue never tail-drops while this policy
         * is still under its high-water mark.
         */
        fun queueCapacityFor(fps: Int): Int = 2 * highWaterFor(fps)

        fun forOutput(fps: Int): VideoBacklogPolicy =
            VideoBacklogPolicy(highWaterFor(fps), lowWaterFor(fps))
    }
}
