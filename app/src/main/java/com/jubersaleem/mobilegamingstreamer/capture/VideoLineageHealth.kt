package com.jubersaleem.mobilegamingstreamer.capture

/** Correlation is local evidence only; lack of it is unknown, not a transport failure. */
internal object VideoLineageHealth {
    fun present(base: OutputAggregate.OutputStatus, match: VideoFrameLineage.Match?): OutputAggregate.OutputStatus {
        if (base.state !in setOf(OutputAggregate.OutputState.LIVE, OutputAggregate.OutputState.DEGRADED) ||
            match?.captureSequence != null) return base
        val detail = if (match == null) "Rendered-video-to-socket correlation unavailable"
            else "A scene frame reached the socket, but current screen capture was not sampled"
        val previous = base.detail.takeIf { base.state == OutputAggregate.OutputState.DEGRADED && it.isNotBlank() }
        return base.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = if (base.health == StreamHealth.DEGRADED || base.health == StreamHealth.STALLED) base.health else StreamHealth.UNKNOWN,
            detail = listOfNotNull(previous, "$detail; RTMP may still be publishing and receiver playback is unverified.").joinToString(" "))
    }
}
