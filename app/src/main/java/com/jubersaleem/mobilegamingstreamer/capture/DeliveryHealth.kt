package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Publishing and media health are independent; a static/low-bitrate scene is not a server disconnect. */
internal object DeliveryHealth {
    fun present(base: OutputAggregate.OutputStatus, stats: DeliveryStats.Snapshot?, nowMs: Long): OutputAggregate.OutputStatus {
        if (base.state != OutputAggregate.OutputState.LIVE) return base
        if (stats == null) return base.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = StreamHealth.UNKNOWN, detail = "Current transport evidence unavailable; video delivery unverified.")
        // A delayed publish callback in the same transport generation must not
        // erase an already observed terminal failure. DeliveryStats retains the
        // first/most recent failure until its generation is reset; reconnecting
        // states are intentionally left to the independent retry controller.
        stats.failure?.let { return base.copy(state = OutputAggregate.OutputState.FAILED, detail = it.name) }
        return when (stats.event) {
            DeliveryStats.Event.SERVER_REJECTED, DeliveryStats.Event.SERVER_UNPUBLISHED,
            DeliveryStats.Event.SERVER_CLOSED, DeliveryStats.Event.READ_FAILED,
            DeliveryStats.Event.WRITE_FAILED, DeliveryStats.Event.DISCONNECTED ->
                base.copy(state = OutputAggregate.OutputState.FAILED, detail = stats.event.name)
            DeliveryStats.Event.PUBLISH_ACCEPTED -> {
                val videoAt = stats.lastVideoMs
                if (nowMs < 0 || stats.eventMs < 0 || stats.eventMs > nowMs ||
                    videoAt != null && (videoAt < 0 || videoAt > nowMs))
                    return base.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.UNKNOWN,
                        detail = "Transport timing is inconsistent; video delivery unverified.")
                if (videoAt == null || !stats.avcConfig || !stats.keyframe || stats.videoPackets < 2) {
                    if (nowMs - stats.eventMs >= 10_000L)
                        return base.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.DEGRADED,
                            detail = "Current transport video configuration or keyframe not observed; RTMP may still be publishing.")
                    return base.copy(state = OutputAggregate.OutputState.CONNECTING, health = StreamHealth.UNKNOWN,
                        detail = "Waiting for current transport video configuration and keyframe; receiver unverified.")
                }
                if (nowMs - videoAt >= 10_000L) base.copy(state = OutputAggregate.OutputState.DEGRADED,
                    health = StreamHealth.DEGRADED,
                    detail = if (stats.lastAudioMs?.let { it >= 0 && it <= nowMs && nowMs - it < 10_000L } == true)
                        "Video starved; audio continues. RTMP still publishing."
                    else "Video starved; RTMP still publishing. Check capture/encoder and network.")
                else if (base.health == StreamHealth.DEGRADED || base.health == StreamHealth.STALLED ||
                    (nowMs - stats.eventMs >= 30_000 && stats.video30.packets > 0 && stats.video30.bitrateBps < 200_000))
                    base.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.DEGRADED,
                        detail = "Low bitrate or delivery pressure observed; RTMP remains publishing. Not a server disconnect.")
                else base
            }
            else -> base.copy(state = OutputAggregate.OutputState.CONNECTING)
        }
    }
}
