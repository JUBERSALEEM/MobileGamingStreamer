package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.destinations.*

/** Independent output profile: edits never change another destination's settings. */
@Composable
fun ArcstreamProfileEditor(destination: OutputLayoutDestination, onSave: (String, DestinationProfile) -> Unit, support: Map<String, Boolean> = emptyMap()) {
    var draft by remember(destination.id, destination.profile) { mutableStateOf(destination.profile) }
    var bitrate by remember(destination.id, destination.profile) { mutableStateOf(destination.profile.videoBitrateKbps.toString()) }
    val kbps = bitrate.toIntOrNull()
    val candidate = kbps?.let { draft.copy(videoBitrateKbps = it) }
    val error = if (candidate == null) "Enter a valid video bitrate." else DestinationProfileRules.validate(candidate)
    val enabledQualities = com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate.enabledResolutions(draft.fps, support)
    val enabledRates = com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate.enabledFps(draft.quality, support)
    ArcstreamCard {
        Text(destination.name + " output", color = ArcstreamDesign.text)
        Text(destination.detail, color = ArcstreamDesign.muted)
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
        if (error != null) Text(error, color = ArcstreamDesign.muted)
        ArcstreamAction("Save output profile", enabled = candidate != null && error == null, onClick = {
            if (candidate != null && DestinationProfileRules.validate(candidate) == null) onSave(destination.id, candidate)
        })
    }
}
