package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/** Setup navigation is separate from asynchronous service checkpoints. No credentials or endpoints. */
object StartupGuide {
    val steps = listOf("DESTINATIONS", "METADATA", "ORIENTATION", "SCENES", "RESOLUTION", "FRAMERATE", "BITRATE", "PICTURE", "OUTPUT")
    val labels = listOf("Platforms", "Broadcast info", "Orientation", "Scene layouts", "Resolution", "Frame rate", "Video bitrate", "Picture & audio", "Verify plan")
    fun isSetup(stage: String) = stage in steps
    fun next(stage: String): String? = steps.indexOf(stage).takeIf { it >= 0 && it < steps.lastIndex }?.let { steps[it + 1] }
    fun previous(stage: String): String? = steps.indexOf(stage).takeIf { it > 0 }?.let { steps[it - 1] }
    fun label(stage: String): String = steps.indexOf(stage).takeIf { it >= 0 }?.let { "Step ${it + 1} / ${steps.size} · ${labels[it]}" } ?: stage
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
