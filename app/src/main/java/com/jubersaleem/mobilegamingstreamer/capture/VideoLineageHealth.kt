package com.jubersaleem.mobilegamingstreamer.capture

/** Correlation is local evidence only; lack of it is unknown, not a transport failure. */
internal object VideoLineageHealth {
    fun present(base: OutputAggregate.OutputStatus, match: VideoFrameLineage.Match?): OutputAggregate.OutputStatus {
        if (base.state != OutputAggregate.OutputState.LIVE || match?.captureSequence != null) return base
        val detail = if (match == null) "Rendered-video-to-socket correlation unavailable"
            else "A scene frame reached the socket, but current screen capture was not sampled"
        return base.copy(state = OutputAggregate.OutputState.DEGRADED, health = StreamHealth.UNKNOWN,
            detail = "$detail; RTMP may still be publishing and receiver playback is unverified.")
    }
}
