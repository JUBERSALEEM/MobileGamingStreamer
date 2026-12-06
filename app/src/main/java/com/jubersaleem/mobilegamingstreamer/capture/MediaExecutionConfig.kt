package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/** Validation shared by preflight and the service, before media allocation.
 * Both engines fan out one AAC stream: differing audio requests cannot be
 * represented by adding another video encoder. */
internal object MediaExecutionConfig {
    data class Output(val label: String, val profile: DestinationProfile)

    fun problem(outputs: List<Output>, independent: Boolean, requireSelectedBitrate: Boolean = false): String? {
        if (outputs.isEmpty()) return "No output configuration was supplied."
        outputs.forEach { output ->
            DestinationProfileRules.validate(output.profile)?.let { return "${output.label}: $it" }
            if (output.profile.fps !in listOf(30, 60)) return "${output.label}: frame rate must be 30 or 60."
            if (requireSelectedBitrate) {
                val kbps = output.profile.videoBitrateKbps
                val range = BitratePolicy.rangeFor(output.profile.quality, output.profile.fps)
                if (kbps !in (range.minBps / 1000)..(range.maxBps / 1000))
                    return "${output.label}: the selected video bitrate is missing or outside the profile range."
            }
        }
        val first = outputs.first().profile
        outputs.drop(1).firstOrNull {
            val p = it.profile
            p.audioCodec != first.audioCodec || p.audioBitrateKbps != first.audioBitrateKbps ||
                p.audioSampleRate != first.audioSampleRate || p.audioStereo != first.audioStereo
        }?.let { return "${it.label}: audio settings differ from ${outputs.first().label}; this session uses one shared audio encoder. Match audio settings before starting." }
        if (!independent) {
            if (first.encoderName.isNotBlank()) return "${outputs.first().label}: choosing a named video encoder is not supported by the shared engine. Select automatic encoder or use independent outputs."
            outputs.drop(1).firstOrNull { !DualOutputPlan.sameRendering(first, it.profile) }?.let {
                return "${it.label}: the shared encoder cannot honor different video or scene settings."
            }
        }
        return null
    }
}
