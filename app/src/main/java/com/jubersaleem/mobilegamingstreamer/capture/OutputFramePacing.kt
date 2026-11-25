package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Per-output presentation rate, free of Android types so it is unit tested
 * on the JVM.
 *
 * Why this exists: one shared render loop feeds every output, and it used to
 * present a frame to every output whenever the capture surface produced one.
 * A 120 Hz panel can produce 120 frames a second, so a 60 FPS output was
 * encoded at twice its frame rate and roughly twice its bitrate. That data
 * outran real time and is one cause of the "encoder is sending data faster
 * than realtime" warning. Each output is therefore limited to its own
 * configured frame rate here.
 */
object OutputFramePacing {

    /**
     * Fraction of the output period a new frame must wait before it is
     * presented: 4/5. Wake-up jitter means a 60 FPS frame can arrive a
     * millisecond early. Without slack that frame would be skipped and the
     * output would fall to 30 FPS.
     */
    private const val MIN_GAP_NUMERATOR = 4L
    private const val MIN_GAP_DENOMINATOR = 5L

    /** Frame period in nanoseconds for [fps], clamped to at least 1 FPS. */
    fun periodNsFor(fps: Int): Long = 1_000_000_000L / fps.coerceAtLeast(1)

    /** Smallest gap between two presentations of one output. */
    fun minGapNs(periodNs: Long): Long = periodNs * MIN_GAP_NUMERATOR / MIN_GAP_DENOMINATOR

    /**
     * Whether one output should be presented now.
     *
     * - A new capture frame is presented once the output's minimum gap has
     *   elapsed since its last presentation. Frames that arrive sooner are
     *   skipped for this output only. The latest capture texture is still
     *   latched, so the next due presentation shows current content.
     * - With no new capture frame, a static screen keeps the encoder fed at
     *   the repeat floor ([FramePacing.REPEAT_INTERVAL_NS]), as before.
     * - The first presentation (last = 0) is always due.
     */
    fun isPresentDue(
        nowNs: Long,
        lastPresentNs: Long,
        periodNs: Long,
        hasNewFrame: Boolean
    ): Boolean {
        if (lastPresentNs <= 0L) return true
        return if (hasNewFrame) {
            nowNs - lastPresentNs >= minGapNs(periodNs)
        } else {
            FramePacing.isRepeatDue(nowNs, lastPresentNs)
        }
    }
}
