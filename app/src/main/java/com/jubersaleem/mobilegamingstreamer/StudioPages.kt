package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamAudioInputUi(val id: String, val name: String, val enabled: Boolean, val available: Boolean)

@Composable
fun ArcstreamAudioPage(inputs: List<ArcstreamAudioInputUi>, onToggle: (String, Boolean) -> Unit, onBack: () -> Unit) {
    ArcstreamPage("Audio", onBack) {
        inputs.forEach { input ->
            ArcstreamCard {
                Text(input.name, color = ArcstreamDesign.text)
                ArcstreamSwitch(input.enabled, input.available, input.name) { onToggle(input.id, !input.enabled) }
                if (!input.available) Text("Unavailable on this device or permission required.", color = ArcstreamDesign.muted)
            }
        }
    }
}
