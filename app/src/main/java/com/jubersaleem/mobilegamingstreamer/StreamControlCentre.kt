package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamBroadcastUi(val status: String, val live: Boolean, val busy: Boolean, val ready: Boolean)

@Composable
fun ArcstreamStreamControlCentre(state: ArcstreamBroadcastUi, onStart: () -> Unit, onStop: () -> Unit) {
    ArcstreamCard {
        Text("Broadcast", color = ArcstreamDesign.text)
        Text(state.status, color = ArcstreamDesign.muted)
        ArcstreamAction(if (state.busy) "Please wait…" else if (state.live) "Stop broadcast" else "GO LIVE",
            enabled = !state.busy && (state.live || state.ready), onClick = { if (state.live) onStop() else onStart() })
    }
}

@Composable
fun ArcstreamCaptureGuidance() {
    Text("Android asks whether to Share One App or Share Entire Screen. Choose the screen you intend to broadcast.", color = ArcstreamDesign.muted)
}
