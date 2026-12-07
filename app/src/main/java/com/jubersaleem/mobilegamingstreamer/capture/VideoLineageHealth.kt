package com.jubersaleem.mobilegamingstreamer.capture

/** Correlation is local evidence only; lack of it is unknown, not a transport failure. */
internal object VideoLineageHealth {
    fun present(base: OutputAggregate.OutputStatus, match: VideoFrameLineage.Match?): OutputAggregate.OutputStatus {
        if (base.state != OutputAggregate.OutputState.LIVE || match != null) return base
        return base.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.UNKNOWN,
            detail = "Rendered-video-to-socket correlation unavailable; RTMP may still be publishing and receiver playback is unverified.")
    }
}
