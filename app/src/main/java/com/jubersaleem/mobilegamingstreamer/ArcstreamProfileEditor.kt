package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.destinations.*

/** Independent output profile: edits never change another destination's settings. */
@Composable
fun ArcstreamProfileEditor(destination: OutputLayoutDestination, onSave: (String, DestinationProfile) -> Unit, support: Map<String, Boolean> = emptyMap()) {
    var draft by remember(destination.id, destination.profile) { mutableStateOf(destination.profile) }
    var bitrate by remember(destination.id, destination.profile) { mutableStateOf(destination.profile.videoBitrateKbps.toString()) }
    var audioBitrate by remember(destination.id, destination.profile) { mutableStateOf(destination.profile.audioBitrateKbps.toString()) }
    val audioKbps = audioBitrate.toIntOrNull()
    val kbps = bitrate.toIntOrNull()
    val candidate = if (kbps != null && audioKbps != null) draft.copy(videoBitrateKbps = kbps, audioBitrateKbps = audioKbps) else null
    val error = if (candidate == null) "Enter valid video and audio bitrates." else DestinationProfileRules.validate(candidate)
    val enabledQualities = com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate.enabledResolutions(draft.fps, support)
    val enabledRates = com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate.enabledFps(draft.quality, support)
    ArcstreamCard {
        Text(destination.name + " output", color = ArcstreamDesign.text)
        Text(destination.detail, color = ArcstreamDesign.muted)
        val dimensions = draft.dimensions()
        Text("${dimensions.first} × ${dimensions.second} · ${draft.effectiveVideoBitrateKbps()} kbps ${if (draft.videoBitrateKbps == 0) "(automatic)" else ""}", color = ArcstreamDesign.text)
        destination.selection?.let { Text(it.summaryLine() + " · " + it.reason, color = ArcstreamDesign.muted) }
        Text(if(candidate == destination.profile) "Saved on this device" else "Unsaved output profile changes", color = ArcstreamDesign.text)
        Text("Resolution", color = ArcstreamDesign.navy)
        DestinationProfileRules.QUALITIES.forEach { quality ->
            ArcstreamAction((if (draft.quality == quality) "✓ " else "") + quality, enabled = quality in enabledQualities, onClick = { draft = draft.copy(quality = quality) })
        }
        Text("Frame rate", color = ArcstreamDesign.navy)
        listOf(30, 60).forEach { fps -> ArcstreamAction((if (draft.fps == fps) "✓ " else "") + "$fps fps", enabled = fps.toString() in enabledRates, onClick = { draft = draft.copy(fps = fps) }) }
        OutputOrientation.entries.forEach { orientation -> ArcstreamAction((if (draft.orientation == orientation) "✓ " else "") + orientation.name, onClick = { draft = draft.copy(orientation = orientation) }) }
        ScalingMode.entries.forEach { scaling -> ArcstreamAction((if (draft.scaling == scaling) "✓ " else "") + scaling.name, onClick = { draft = draft.copy(scaling = scaling) }) }
        Text(com.jubersaleem.mobilegamingstreamer.capture.BitratePolicy.guidance(draft.quality, draft.fps), color = ArcstreamDesign.muted)
        ArcstreamField("Video bitrate kbps (0 = automatic)", bitrate, { bitrate = it })
        Text("Video codec: H.264/AVC · Audio codec: AAC", color = ArcstreamDesign.text)
        ArcstreamField("Encoder name (blank = automatic; must exist on this device)", draft.encoderName, { draft = draft.copy(encoderName = it) })
        ArcstreamField("Audio bitrate kbps (64–320)", audioBitrate, { audioBitrate = it })
        DestinationProfileRules.SAMPLE_RATES.forEach { rate -> ArcstreamAction((if(draft.audioSampleRate == rate) "✓ " else "") + "$rate Hz", onClick = { draft = draft.copy(audioSampleRate = rate) }) }
        Text("Stereo audio", color = ArcstreamDesign.text)
        ArcstreamSwitch(draft.audioStereo, true, "Stereo audio") { draft = draft.copy(audioStereo = !draft.audioStereo) }
        if(draft.scaling != ScalingMode.FIT) {
            ArcstreamRange("Crop horizontal pan (%)", draft.cropPanPercent.toFloat(), -100f..100f) { draft = draft.copy(cropPanPercent = it.toInt()) }
            ArcstreamRange("Crop vertical tilt (%)", draft.cropTiltPercent.toFloat(), -100f..100f) { draft = draft.copy(cropTiltPercent = it.toInt()) }
        }
        if (error != null) Text(error, color = ArcstreamDesign.muted)
        ArcstreamAction("Save output profile", enabled = candidate != null && error == null, onClick = {
            if (candidate != null && DestinationProfileRules.validate(candidate) == null) onSave(destination.id, candidate)
        })
    }
}
