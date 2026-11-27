package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.capture.*

@Composable
fun ArcstreamAudioMixer(state: StudioUiState, actions: StudioActions) {
    ArcstreamPage("Audio mixer", { actions.onPageChange("STREAM") }) {
        ArcstreamCard {
            Text("Audio source", color = ArcstreamDesign.text)
            listOf("MIC" to "Microphone only", "GAME" to "Game audio only", "NORMAL" to "Game + microphone, equal level", "BALANCED" to "Balanced mix, microphone boosted").forEach { (mode, label) ->
                ArcstreamAction((if (state.audioMode == mode) "✓ " else "") + label, onClick = { actions.onAudioModeChange(mode) })
            }
            Text("Playback capture depends on Android, the game and device support.", color = ArcstreamDesign.muted)
        }
        ArcstreamCard {
            Text("Studio voice chain · ${if (state.voiceOptimizationActive) "active" else "standby"}", color = ArcstreamDesign.text)
            Text("Automatic voice processing gates background hum, levels quiet commentary and limits shouts when the running microphone path supports it. The status below reports the actual service; it is not a switch that guarantees device effects.", color = ArcstreamDesign.muted)
            Text("Microphone mute (game audio is unaffected)", color = ArcstreamDesign.text)
            ArcstreamSwitch(state.streamQuality.micMuted, state.audioMode != "GAME", "Mute microphone") { actions.onMicMuteChange(!state.streamQuality.micMuted) }
            Text("GAME mode contains no microphone. Echo cancellation and noise suppression attach automatically when Android provides them; these are live status values, not effect switches.", color = ArcstreamDesign.muted)
            Text("Capture: ${if (state.audioCaptureActive) "active" else "inactive"}\nStream audio: ${if (state.streamAudioMuted) "muted" else "not muted"}\nHeadset: ${if (state.headsetConnected) "connected" else "not connected"}\nMicrophone source: ${AudioRouteLabels.micSourceLabel(state.micSource)}\nEcho cancellation: ${state.aecActive}\nNoise suppression: ${state.nsActive}\nVoice optimization: ${state.voiceOptimizationActive}", color = ArcstreamDesign.text)
        }
        ArcstreamCard {
            Text("Microphone compatibility", color = ArcstreamDesign.text)
            Text("Accessibility microphone support: ${if (state.accessibilityMicEnabled) "enabled" else "disabled"}. Review the disclosure before enabling; it is optional.", color = ArcstreamDesign.muted)
            ArcstreamAction("Review accessibility microphone support", onClick = actions.onEnableAccessibility)
        }
    }
}

@Composable
fun ArcstreamVisualControls(state: StudioUiState, actions: StudioActions) {
    ArcstreamCard {
        Text("Visual quality · SDR", color = ArcstreamDesign.text)
        VisualQualityMode.entries.forEach { mode -> ArcstreamAction((if(state.visualMode == mode) "✓ " else "") + mode.name, onClick = { actions.onVisualModeChange(mode) }) }
        Text(VisualQualityPolicy.describe(state.visualMode), color = ArcstreamDesign.muted)
        if (state.visualMode == VisualQualityMode.CUSTOM) {
            val s = state.visualCustom
            ArcstreamRange("Brightness", s.brightness, -.15f.. .15f) { actions.onVisualCustomChange(s.copy(brightness = it)) }
            ArcstreamRange("Contrast", s.contrast, .8f..1.3f) { actions.onVisualCustomChange(s.copy(contrast = it)) }
            ArcstreamRange("Saturation", s.saturation, 0f..1.8f) { actions.onVisualCustomChange(s.copy(saturation = it)) }
            ArcstreamRange("Vibrance", s.vibrance, 0f..1f) { actions.onVisualCustomChange(s.copy(vibrance = it)) }
            ArcstreamRange("Gamma", s.gamma, .8f..1.25f) { actions.onVisualCustomChange(s.copy(gamma = it)) }
            ArcstreamRange("Sharpness", s.sharpness, 0f..1f) { actions.onVisualCustomChange(s.copy(sharpness = it)) }
            ArcstreamAction("Reset custom grade", onClick = actions.onVisualReset)
        }
    }
}

@Composable
fun ArcstreamRange(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text("$label: ${"%.2f".format(value)}", color = ArcstreamDesign.text)
    Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
}

@Composable
fun ArcstreamMetadataPresets(state: StudioUiState, actions: StudioActions) {
    var name by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    ArcstreamCard {
        ArcstreamField("Preset name", name, { name = it })
        ArcstreamAction("Save current metadata as preset", enabled = name.isNotBlank(), onClick = { actions.onSaveMetadataPreset(name.trim()); name = "" })
        state.metadataPresets.forEach { preset ->
            Text(preset.name, color = ArcstreamDesign.text)
            ArcstreamAction("Apply ${preset.name}", onClick = { actions.onApplyMetadataPreset(preset.id) })
            ArcstreamAction("Delete ${preset.name}", onClick = { deleting = preset.id })
        }
    }
    deleting?.let { id -> ArcstreamDialog("Delete metadata preset?", { deleting = null }) {
        ArcstreamAction("Confirm delete", onClick = { actions.onDeleteMetadataPreset(id); deleting = null })
        ArcstreamAction("Cancel", onClick = { deleting = null })
    } }
}
