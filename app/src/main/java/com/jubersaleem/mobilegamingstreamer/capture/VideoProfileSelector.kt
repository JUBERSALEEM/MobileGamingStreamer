package com.jubersaleem.mobilegamingstreamer.capture

/** Encoder profile selected for the live screen-capture pipeline. */
internal data class VideoProfile(
    val quality: String,
    val fps: Int,
    val width: Int,
    val height: Int,
    val bitrate: Int
) {
    val label: String get() = "$quality @ ${fps}fps"
}

/**
 * Builds deterministic hardware-encoder fallbacks.
 *
 * For gameplay, preserve the requested frame rate before reducing it: if 1440p60
 * is unsupported, try 1080p60 and 720p60 before falling back to 30 FPS.
 */
internal object VideoProfileSelector {
    fun build(quality: String, requestedFps: Int, portrait: Boolean): List<VideoProfile> {
        val qualityOrder = when (quality) {
            "1440p" -> listOf("1440p", "1080p", "720p")
            "720p" -> listOf("720p")
            else -> listOf("1080p", "720p")
        }
        val targetFps = if (requestedFps >= 60) 60 else 30
        val fpsOrder = if (targetFps == 60) listOf(60, 30) else listOf(30)
        return buildList {
            // Prefer the selected quality/FPS, then lower resolutions at the same FPS,
            // and only then reduce FPS at each supported resolution.
            fpsOrder.forEach { candidateFps ->
                qualityOrder.forEach { candidateQuality ->
                    // M2/M3: dimensions and default bitrates come from
                    // the shared gate/policy tables so the pre-flight
                    // probe, the UI guidance, and the fallback ladder
                    // can never disagree. Values unchanged.
                    val (width, height) = profileDimensions(candidateQuality, portrait)
                    val bitrate = BitratePolicy.defaultBitrate(candidateQuality, candidateFps)
                    add(VideoProfile(candidateQuality, candidateFps, width, height, bitrate))
                }
            }
        }
    }
}
