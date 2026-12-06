package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Current transport-generation local socket evidence, never receiver playback. */
internal object SharedOutputReadiness {
    fun ready(snapshot: DeliveryStats.Snapshot?, nowMs: Long): Boolean {
        if (snapshot == null || nowMs < 0) return false
        val videoAt = snapshot.lastVideoMs ?: return false
        return snapshot.event == DeliveryStats.Event.PUBLISH_ACCEPTED && snapshot.failure == null &&
            snapshot.eventMs >= 0 && snapshot.eventMs <= nowMs &&
            snapshot.avcConfig && snapshot.keyframe && snapshot.videoPackets >= 2 &&
            videoAt >= 0 && nowMs >= videoAt && nowMs - videoAt <= 15_000
    }

    /** Confirmation is latched by the lifecycle; require fresh video on the
     * very same socket as the monitor sample before using it for adaptation. */
    fun constrain(destination: SharedNetworkHealth.Destination, snapshot: DeliveryStats.Snapshot?,
        nowMs: Long): SharedNetworkHealth.Destination = destination.copy(
        ready = destination.ready && snapshot != null && snapshot.generation == destination.currentGeneration &&
            ready(snapshot, nowMs))

}
