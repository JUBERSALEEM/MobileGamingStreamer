package com.arcstream.studio.engine

/** Media timestamps, not decode duration or a delay added after every frame, own playback time. */
internal object VideoDecodePacing {
    const val MIN_FRAME_NS = 1_000_000_000L / 60
    const val LATE_FRAME_NS = 80_000_000L
    fun targetNs(epochNs: Long, loopOffsetUs: Long, ptsUs: Long, firstPtsUs: Long): Long =
        epochNs + (loopOffsetUs + (ptsUs - firstPtsUs).coerceAtLeast(0L)) * 1_000L
    fun nextLoopOffsetUs(offsetUs: Long, durationUs: Long, lastPtsUs: Long, frameDurationUs: Long): Long =
        offsetUs + maxOf(durationUs, lastPtsUs + frameDurationUs.coerceAtLeast(1L))
    fun publish(nowNs: Long, targetNs: Long, lastTargetNs: Long): Boolean =
        nowNs >= targetNs && (lastTargetNs == 0L || targetNs - lastTargetNs >= MIN_FRAME_NS - 1_000L)
}
