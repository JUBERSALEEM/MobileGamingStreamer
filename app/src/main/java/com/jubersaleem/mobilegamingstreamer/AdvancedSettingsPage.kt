package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.*

/** Numeric ranges come from the encoder's capabilities, not a second UI policy. */
data class ArcstreamEncoderDraft(val bitrateKbps: Int, val keyframeSeconds: Int)

@Composable
fun ArcstreamAdvancedPage(value: ArcstreamEncoderDraft, bitrateRange: IntRange, keyframeRange: IntRange,
    onBack: () -> Unit, onSave: (ArcstreamEncoderDraft) -> Unit) {
    var bitrate by remember(value) { mutableStateOf(value.bitrateKbps.toString()) }
    var interval by remember(value) { mutableStateOf(value.keyframeSeconds.toString()) }
    val rate = bitrate.toIntOrNull()
    val seconds = interval.toIntOrNull()
    val valid = rate != null && rate in bitrateRange && seconds != null && seconds in keyframeRange
    ArcstreamPage("Advanced Settings", onBack) {
        ArcstreamCard {
            ArcstreamField("Bitrate (kbps)", bitrate, { bitrate = it })
            ArcstreamField("Keyframe interval (seconds)", interval, { interval = it })
            if (!valid) Text("Choose values supported by the encoder.", color = ArcstreamDesign.muted)
            ArcstreamAction("Save encoder settings", enabled = valid, onClick = {
                if (rate != null && seconds != null && valid) onSave(ArcstreamEncoderDraft(rate, seconds))
            })
        }
    }
}
