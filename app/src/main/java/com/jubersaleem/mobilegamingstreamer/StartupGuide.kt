package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/** Setup navigation is separate from asynchronous service checkpoints. No credentials or endpoints. */
object StartupGuide {
    /** Full optional setup used by CUSTOM and the quality/performance modes. */
    val steps = listOf("DESTINATIONS", "METADATA", "ORIENTATION", "SCENES", "RESOLUTION", "FRAMERATE", "BITRATE", "PICTURE", "OUTPUT")
    val labels = listOf("Platforms", "Broadcast info", "Orientation", "Scene layouts", "Resolution", "Frame rate", "Video bitrate", "Picture & audio", "Verify plan")

    /** Smart Auto keeps the required destination/orientation choices visible,
     * while optional technical tuning stays out of the normal start path. */
    fun stepsFor(mode: com.jubersaleem.mobilegamingstreamer.capture.StreamingMode): List<String> =
        if (mode == com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.AUTO)
            listOf("DESTINATIONS", "METADATA", "ORIENTATION", "SCENES", "OUTPUT")
        else steps

    fun isSetup(stage: String) = stage in steps
    fun next(stage: String): String? = next(stage, com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.CUSTOM)
    fun previous(stage: String): String? = previous(stage, com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.CUSTOM)

    /** When a user switches modes mid-guide, skip newly hidden steps without
     * trapping navigation on the now-optional technical page. */
    fun next(stage: String, mode: com.jubersaleem.mobilegamingstreamer.capture.StreamingMode): String? {
        val index = steps.indexOf(stage)
        if (index < 0) return null
        return stepsFor(mode).firstOrNull { steps.indexOf(it) > index }
    }

    fun previous(stage: String, mode: com.jubersaleem.mobilegamingstreamer.capture.StreamingMode): String? {
        val index = steps.indexOf(stage)
        if (index < 0) return null
        return stepsFor(mode).lastOrNull { steps.indexOf(it) < index }
    }

    fun label(stage: String): String = label(stage, com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.CUSTOM)
    fun label(stage: String, mode: com.jubersaleem.mobilegamingstreamer.capture.StreamingMode): String {
        val index = steps.indexOf(stage)
        if (index < 0) return stage
        val visible = stepsFor(mode)
        val visibleIndex = visible.indexOf(stage)
        return if (visibleIndex >= 0) "Step ${visibleIndex + 1} / ${visible.size} · ${labels[index]}"
        else "Optional tuning · ${labels[index]}"
    }
    fun profileLine(p: DestinationProfile): String {
        val (w,h) = p.dimensions()
        return "${p.orientation.name} · ${p.quality} ($w × $h) · ${p.fps} FPS · ${p.effectiveVideoBitrateKbps()} kbps" +
            if (p.videoBitrateKbps == 0) " (automatic target)" else " (manual target)"
    }
}

data class StartupGuideOutput(
    val id: String,
    val label: String,
    val saved: DestinationProfile,
    val requested: DestinationProfile,
    val selection: StreamingSelection,
    val route: String,
    val geometryLocked: Boolean = false,
    val sceneName: String = "Not assigned",
    val sceneFingerprint: String = ""
)

data class StartupGuideReview(
    val outputs: List<StartupGuideOutput> = emptyList(),
    val blockReason: String? = null,
    val concurrencyNote: String? = null,
    val sceneBlockReason: String? = null,
    val resourceNote: String? = null,
    val networkNote: String? = null
) {
    val independent: Boolean get() = outputs.any { it.route == "independent encoder" }
    fun pictureBlock(mode: com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode,
        custom: com.jubersaleem.mobilegamingstreamer.capture.VisualQualitySettings): String? =
        if(independent && com.jubersaleem.mobilegamingstreamer.capture.VisualQualityPolicy.usesFilter(mode,custom))
            "Independent encoders currently support Standard picture processing only. Choose Standard in Picture & audio, or match output profiles."
        else null

    /** Stable consent detail changes whenever any reviewed output/metadata/picture setting changes. */
    fun consentDetail(metadata: BroadcastMetadata, picture: String): String = buildString {
        append("\n\nPER-PLATFORM VIDEO PLAN\n")
        outputs.forEach { row ->
            append(row.label).append(": ")
            append(row.selection.selected?.let(StartupGuide::profileLine) ?: "BLOCKED")
            append(" · ").append(row.route).append('\n')
            append("Scene: ").append(row.sceneName).append(" · revision ").append(row.sceneFingerprint).append('\n')
            append("Saved request: ").append(StartupGuide.profileLine(row.saved)).append('\n')
            append("Effective request: ").append(StartupGuide.profileLine(row.requested)).append('\n')
            row.selection.selected?.let { selected ->
                append("Audio: AAC · ").append(selected.audioBitrateKbps).append(" kbps · ")
                    .append(selected.audioSampleRate).append(" Hz · ")
                    .append(if (selected.audioStereo) "stereo" else "mono").append('\n')
                append("Video codec: ").append(selected.videoCodec)
                    .append(" · encoder: ").append(selected.encoderName.ifBlank { "automatic" }).append('\n')
            }
            append("Framing: ").append(row.requested.scaling.name)
                .append(" · pan ").append(row.requested.cropPanPercent)
                .append(" · tilt ").append(row.requested.cropTiltPercent).append('\n')
        }
        append("\nTitle: ").append(metadata.title)
        append("\nDescription: ").append(metadata.description.ifBlank { "(empty)" })
        append("\nTags (local only, not published): ").append(metadata.tags.ifBlank { "(none)" })
        append("\nPicture processing (all video outputs): ").append(picture)
        resourceNote?.let { append("\nSession resource estimate: ").append(it) }
        networkNote?.let { append("\nNetwork: ").append(it) }
        append("\nTargets above are configuration, not receiver verification. Encoder preparation can report a fallback; live bitrate may adapt.")
    }
}
