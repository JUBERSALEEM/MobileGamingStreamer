package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Current transport-generation local socket evidence, never receiver playback. */
internal object SharedOutputReadiness {
    fun ready(snapshot: DeliveryStats.Snapshot?, nowMs: Long): Boolean {
        if (snapshot == null || nowMs < 0) return false
        val videoAt = snapshot.lastVideoMs ?: return false
        return snapshot.event == DeliveryStats.Event.PUBLISH_ACCEPTED && snapshot.failure == null &&
            snapshot.avcConfig && snapshot.keyframe && snapshot.videoPackets >= 2 &&
            videoAt >= 0 && nowMs >= videoAt && nowMs - videoAt <= 15_000
    }
}
