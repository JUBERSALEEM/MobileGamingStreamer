package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Shared RootEncoder media-evidence policy.
 *
 * Full capture-to-socket provenance requires a generation-fenced match across
 * [com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource],
 * [com.pedro.library.view.GlStreamInterface],
 * [com.pedro.encoder.video.VideoEncoder], and each destination's
 * [com.pedro.rtmp.rtmp.DeliveryStats] via [SharedVideoFrameLineage].
 * When that end-to-end match is absent or only a non-screen scene frame was
 * rendered, the output is conservatively degraded to [StreamHealth.UNKNOWN].
 * Local socket correlation never proves remote receiver playback.
 */
internal object SharedMediaEvidence {
    /**
     * Workload pacing recovery requires every active shared destination to have
     * verified capture-to-socket video and audio lineage.
     */
    fun recoveryClear(allDestinationsVerified: Boolean = false): Boolean = allDestinationsVerified

    fun present(
        base: OutputAggregate.OutputStatus,
        localMatch: SharedCodecSocketLineage.Match? = null,
        lineageMatch: VideoFrameLineage.Match? = null
    ): OutputAggregate.OutputStatus {
        if (base.state != OutputAggregate.OutputState.LIVE &&
            base.state != OutputAggregate.OutputState.DEGRADED) return base
        if (lineageMatch != null) {
            if (lineageMatch.captureSequence != null) return base
            val previous = base.detail.takeIf { base.state == OutputAggregate.OutputState.DEGRADED && it.isNotBlank() }
            return base.copy(
                state = OutputAggregate.OutputState.DEGRADED,
                health = if (base.health == StreamHealth.DEGRADED || base.health == StreamHealth.STALLED)
                    base.health else StreamHealth.UNKNOWN,
                detail = listOfNotNull(
                    previous,
                    "A scene frame reached the socket, but current screen capture was not sampled; RTMP may still be publishing and receiver playback is unverified."
                ).joinToString(" ")
            )
        }
        val detail = (if (localMatch == null) "Codec-to-socket frame correlation unavailable. "
            else "Encoded frame matched a local destination write. ") +
            "Shared capture-to-socket video correlation unavailable; receiver playback unverified."
        return base.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = if (base.health == StreamHealth.DEGRADED || base.health == StreamHealth.STALLED)
                base.health else StreamHealth.UNKNOWN,
            detail = listOf(base.detail, detail).filter { it.isNotBlank() }.joinToString(" "))
    }

    /** For adaptation only: never turn independent transport pressure into
     * missing pressure. Do not manufacture unknown network slots or erase
     * measured rates. The shared group qualifies for an increase only when
     * transport is healthy AND every active destination has verified media lineage. */
    fun constrainIncrease(
        transport: SharedNetworkHealth.Assessment,
        allDestinationsVerified: Boolean = false
    ): SharedNetworkHealth.Assessment =
        if (allDestinationsVerified) transport else transport.copy(healthy = false)
}
