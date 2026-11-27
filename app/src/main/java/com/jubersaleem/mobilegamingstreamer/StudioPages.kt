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

@Composable
fun ArcstreamCaptureRecovery(interrupted: Boolean, onReconnect: () -> Unit) {
    if (interrupted) ArcstreamCard {
        Text(com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE, color = ArcstreamDesign.text)
        ArcstreamAction("Reconnect capture", onClick = onReconnect)
    }
}

@Composable
fun ArcstreamTelemetry(qualityUi: StreamQualityUiState) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(qualityUi.sessionWallStart) {
        while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() }
    }
    val snapshot = com.jubersaleem.mobilegamingstreamer.capture.StreamTelemetry(
        encoderOk = qualityUi.encoderOk, senderOk = qualityUi.senderOk, networkOk = qualityUi.networkOk,
        droppedVideo = qualityUi.droppedVideo, droppedAudio = qualityUi.droppedAudio, surfaceHint = qualityUi.surfaceHint)
    ArcstreamCard {
        snapshot.summaryLines().forEach { Text(it, color = ArcstreamDesign.muted) }
        Text(formatSessionElapsed(qualityUi.sessionWallStart, now), color = ArcstreamDesign.text)
        Text(sessionChatLine(qualityUi.sessionChatYt, qualityUi.sessionChatTw), color = ArcstreamDesign.muted)
        Text("Outputs: ${qualityUi.outputsLine.ifBlank { "Not reported" }}", color = ArcstreamDesign.text)
        Text("Primary: ${qualityUi.primaryState} · Secondary: ${qualityUi.secondaryState}", color = ArcstreamDesign.text)
        Text("Reconnects: ${qualityUi.reconnectsPrimary} primary / ${qualityUi.reconnectsSecondary} secondary", color = ArcstreamDesign.muted)
        Text("Governor: requested ${qualityUi.requestedBitrate / 1000} kbps · applied ${qualityUi.appliedBitrate / 1000} kbps · measured ${qualityUi.measuredBitrate / 1000} kbps", color = ArcstreamDesign.text)
        if(qualityUi.abrProof.isNotBlank()) Text(qualityUi.abrProof, color = ArcstreamDesign.muted)
        Text("Output FPS: ${qualityUi.outputFps.takeIf { it > 0 } ?: "Not measured"}", color = ArcstreamDesign.text)
        Text("Secondary: ${qualityUi.secondaryBitrate / 1000} kbps · ${qualityUi.secondaryHealth} · drops ${qualityUi.secondaryDroppedVideo} video / ${qualityUi.secondaryDroppedAudio} audio", color = ArcstreamDesign.muted)
        Text("YouTube viewers: ${qualityUi.statsConcurrent.takeIf { it >= 0 } ?: "Not available"} · Total views: ${qualityUi.statsTotal.takeIf { it >= 0 } ?: "Not available"}", color = ArcstreamDesign.text)
        Text(if(qualityUi.statsAt > 0) "YouTube stats updated ${((now - qualityUi.statsAt).coerceAtLeast(0) / 1000)}s ago" else "YouTube stats have not been measured.", color = ArcstreamDesign.muted)
        Text("YouTube ingest and viewer-side health are not visible to the app; sender status is not proof of viewer playback.", color = ArcstreamDesign.muted)
    }
}
