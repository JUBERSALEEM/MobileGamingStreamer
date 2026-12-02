package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stream Diagnostics: genuine telemetry only.
 *
 * Every value comes from real service state passed in by the shell.
 * Unavailable metrics show "NOT MEASURED", never an invented number. No stream keys,
 * tokens, passwords or credentials are ever shown here.
 */
@Composable
fun DiagnosticsPage(
    capturePhase: String,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    status: String,
    liveBitrate: Long,
    outputsLine: String,
    droppedVideo: Long,
    droppedAudio: Long,
    outputFps: Int,
    reconnectsPrimary: Int,
    reconnectsSecondary: Int,
    micMuted: Boolean,
    streamAudioMuted: Boolean,
    audioCaptureActive: Boolean,
    encoderOk: Boolean,
    networkOk: Boolean,
    health: String,
    onBack: () -> Unit
) {
    val p = LocalMgsPalette.current
    val neu = p.material == MgsMaterial.NEUMORPHISM
    Column(verticalArrangement = Arrangement.spacedBy(if (neu) 20.compactSpace else 12.compactSpace)) {
        ClayButton(
            label = "BACK TO SETTINGS",
            onClick = onBack,
            style = ClayButtonStyle.Raised,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            modifier = Modifier.fillMaxWidth()
        )
        ClayPageHeader(
            eyebrow = "Settings · Diagnostics",
            title = "Stream diagnostics",
            subtitle = "Measured values from the live session. Unavailable metrics show NOT MEASURED."
        )
        ClaySurface(shape = RoundedCornerShape(28.compactCorner)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(if (neu) 8.compactSpace else 12.compactSpace)
            ) {
                ClaySectionLabel("Session")
                ClayKeyValueRow("Capture phase", capturePhase)
                ClayKeyValueRow(
                    "Broadcast",
                    when {
                        broadcastActive -> "LIVE"
                        broadcastStarting -> "STARTING"
                        else -> "STOPPED"
                    }
                )
                ClayKeyValueRow("Status", status)
                ClayKeyValueRow("Health", health.ifBlank { "NOT MEASURED" })
                ClayKeyValueRow("Outputs", outputsLine.ifBlank { "NOT MEASURED" })
            }
        }
        ClaySurface(shape = RoundedCornerShape(28.compactCorner)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(if (neu) 8.compactSpace else 12.compactSpace)
            ) {
                ClaySectionLabel("Video / network")
                ClayKeyValueRow(
                    "Video bitrate",
                    if (liveBitrate > 0) "${liveBitrate / 1000} kbps" else "NOT MEASURED"
                )
                ClayKeyValueRow(
                    "Output FPS",
                    if (outputFps > 0) outputFps.toString() else "NOT MEASURED"
                )
                ClayKeyValueRow("Dropped video frames", droppedVideo.toString())
                ClayKeyValueRow("Dropped audio frames", droppedAudio.toString())
                ClayKeyValueRow(
                    "Reconnects (primary / secondary)",
                    "$reconnectsPrimary / $reconnectsSecondary"
                )
                ClayKeyValueRow("Encoder", if (encoderOk) "OK" else "NOT MEASURED")
                ClayKeyValueRow("Network", if (networkOk) "OK" else "NOT MEASURED")
            }
        }
        ClaySurface(shape = RoundedCornerShape(28.compactCorner)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(if (neu) 8.compactSpace else 12.compactSpace)
            ) {
                ClaySectionLabel("Audio")
                ClayKeyValueRow("Microphone", if (micMuted) "MUTED" else "LIVE", accent = !micMuted)
                ClayKeyValueRow("Game audio", if (streamAudioMuted) "MUTED" else "LIVE", accent = !streamAudioMuted)
                ClayKeyValueRow(
                    "Audio capture",
                    if (audioCaptureActive) "ACTIVE" else "INACTIVE"
                )
            }
        }
        PipelineDiagnosticsCard()
        Text(
            text = "Stream keys, tokens and credentials are never shown here. " +
                "YouTube ingest and viewer-side health are not visible to the app NOT MEASURED " +
                "confirm them in YouTube Studio.",
            color = p.muted,
            fontSize = 10.compactSp,
            lineHeight = 14.compactLineSp,
            fontFamily = FontFamily.Default
        )
    }
}
