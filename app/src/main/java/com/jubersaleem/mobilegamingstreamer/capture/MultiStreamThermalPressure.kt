package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Session-wide multi-stream thermal pressure detector.
 *
 * Why this exists: per-group governors only saw [AsiCoordinator.WorkloadSample.backpressured]
 * or a severe OS status. When two or more independent encoder groups are each keeping up
 * with their own socket, no destination is backpressured and the OS thermal status can stay
 * at 0..2 while the aggregate GPU/encoder/socket work heats the device. Each group therefore
 * ran at full requested FPS and a two-frame speculative mailbox, multiplying heat.
 *
 * This component is a conservative engineering guard, NOT device calibration or a Celsius
 * claim: it requires [sustainedMs] of continuous fresh device evidence with aggregate
 * configured encode demand above [ceilingPixelsPerSecond], then reports one session-wide
 * boolean that the existing encoded admission and speculative mailbox policies consume.
 * A brief burst or a single heavy group with a healthy sibling never triggers it, and
 * missing/stale thermal evidence never creates pressure or authorizes recovery.
 */
internal class MultiStreamThermalPressure(
    private val ceilingPixelsPerSecond: Long = DEFAULT_CEILING_PIXELS_PER_SECOND,
    private val sustainedMs: Long = 10_000L,
    private val observationValidMs: Long = 15_000L
) {
    companion object {
        /** 1080x1920@30 = one conservative 30 FPS full-HD group; comparable to
         * [SessionAdmission.CONSTRAINED_THERMAL_PIXELS_PER_SECOND] (62,208,000 px/s).
         * Beyond this with fresh device heat evidence, multi-stream encoded work is
         * throttled proportionally across the active groups. Not calibrated on hardware. */
        const val DEFAULT_CEILING_PIXELS_PER_SECOND: Long = 62_208_000L
        const val MIN_GROUPS = 2
    }

    private var excessSinceMs: Long? = null

    @Synchronized
    fun update(now: Long, samples: List<AsiCoordinator.WorkloadSample>,
               deviceThermalPressure: Boolean, deviceHeatPressure: Boolean): Boolean {
        require(now >= 0)
        // Only independent encoder groups multiply device work: destinations sharing
        // one codec are already represented by their single group sample.
        val groups = samples.filter { !it.sharesNetworkEncoder }
        val aggregatePixelsPerSecond = groups.sumOf { it.pixelsPerSecond.coerceAtLeast(0L) }
        val freshEvidence = deviceThermalPressure || deviceHeatPressure
        val excess = groups.size >= MIN_GROUPS && aggregatePixelsPerSecond > ceilingPixelsPerSecond && freshEvidence
        if (excess) {
            val since = excessSinceMs
            // A long gap in continuous observation restarts the streak rather
            // than treating a stale window as sustained device pressure.
            excessSinceMs = if (since == null || now - since > observationValidMs * 2) now else since
        } else excessSinceMs = null
        return excess && excessSinceMs?.let { now - it >= sustainedMs } == true
    }

    @Synchronized
    fun reset() { excessSinceMs = null }
}
