package com.jubersaleem.mobilegamingstreamer.capture

/** Estimated app CPU consumption, not device-wide CPU pressure. This protects only optional
 * preview work, and cannot certify that capture/encoding has recovered. A percent of 100
 * means one logical CPU; capacity is estimated from Android's availableProcessors(). */
internal class PreviewCpuPressure {
    private var lastAt: Long? = null
    private var highSince: Long? = null
    private var lowSince: Long? = null
    private var limited = false

    fun observe(at: Long, processPercent: Float?, processors: Int?) {
        require(at >= 0)
        val previous = lastAt
        if (previous != null && at <= previous) return
        if (previous == null || at - previous > 15_000) { highSince = null; lowSince = null }
        lastAt = at
        val fraction = if (processors != null && processors > 0 && processPercent != null &&
            processPercent.isFinite() && processPercent >= 0f) processPercent / (processors.toFloat() * 100f) else null
        when {
            fraction == null -> { highSince = null; lowSince = null }
            fraction >= .75f -> {
                lowSince = null
                if (highSince == null) highSince = at
                if (at - highSince!! >= 20_000) limited = true
            }
            fraction <= .5f -> {
                highSince = null
                if (limited) {
                    if (lowSince == null) lowSince = at
                    if (at - lowSince!! >= 60_000) { limited = false; lowSince = null }
                }
            }
            else -> { highSince = null; lowSince = null }
        }
    }

    fun previewCap(): Int = if (limited) 30 else RefreshRatePolicy.MAX_DISPLAY_FPS

    fun copyHistory() = PreviewCpuPressure().also {
        it.lastAt = lastAt; it.highSince = highSince; it.lowSince = lowSince; it.limited = limited
    }
}
