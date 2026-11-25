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
 * - Audio is never handled here. The shared audio stream is never dropped.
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

    /** True while video is being withheld from the transport. */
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
         * High-water mark for an output at [fps]: about one second of media
         * (video frames plus audio packets) waiting in the queue.
         */
        fun highWaterFor(fps: Int): Int = fps.coerceAtLeast(1) + AUDIO_PACKETS_PER_SECOND

        /** Low-water mark: a quarter of the high-water mark. */
        fun lowWaterFor(fps: Int): Int = highWaterFor(fps) / 4

        /**
         * Capacity to give the transport queue: two seconds of media, so the
         * queue never tail-drops while this policy is still under its
         * high-water mark.
         */
        fun queueCapacityFor(fps: Int): Int = 2 * highWaterFor(fps)

        fun forOutput(fps: Int): VideoBacklogPolicy =
            VideoBacklogPolicy(highWaterFor(fps), lowWaterFor(fps))
    }
}
