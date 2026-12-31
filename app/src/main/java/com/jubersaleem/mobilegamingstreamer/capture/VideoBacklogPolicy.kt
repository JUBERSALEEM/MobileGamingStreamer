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
 * - Below the soft high-water mark every frame is sent normally.
 * - At or above the soft mark, one in four delta frames is shed to drain a
 *   developing backlog without a visible freeze and without breaking the
 *   reference chain (IDRs are never shed and no IDR is forced). Audio is never dropped.
 * - At the hard mark, video is fully withheld and the encoder is asked for a
 *   keyframe once. Sending resumes only at a keyframe AND a queue at or below
 *   the low-water mark; the gap between the marks prevents flapping.
 * - Audio is never handled here. The shared audio stream is never dropped.
 */
class VideoBacklogPolicy(
    private val highWater: Int,
    private val lowWater: Int,
    private val softWater: Int = (highWater * 3) / 4
) {
    init {
        require(highWater > 0) { "highWater must be positive" }
        require(lowWater in 0 until highWater) { "lowWater must be below highWater" }
        require(softWater in 1..highWater) { "softWater must be between lowWater and highWater" }
    }

    /** Shed every fourth frame while queues are building, before a hard freeze. */
    private var cadence: Int = 0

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
            if (queuedItems >= highWater) {
                dropping = true
                droppedFrames++
                return Action.DROP_AND_REQUEST_KEYFRAME
            }
            if (queuedItems >= softWater) {
                // Gentle shedding keeps motion alive on a briefly congested
                // socket instead of a 1-2 s hard video freeze. Shedding a
                // delta frame does not break the reference chain, so no IDR
                // is requested and audio stays untouched.
                cadence++
                // Never shed a sync frame: dropping an IDR here leaves the
                // receiver with a broken reference chain until the next GOP
                // (up to 4 s), showing as a frozen frame / yellow macroblock
                // garbage followed by a sudden clear picture.
                if (!isKeyframe && cadence % 4 == 0) {
                    droppedFrames++
                    return Action.DROP
                }
            }
            return Action.SEND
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
