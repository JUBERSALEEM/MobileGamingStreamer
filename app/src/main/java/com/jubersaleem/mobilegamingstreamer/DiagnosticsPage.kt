package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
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
    onBack: () -> Unit,
    onPreview: () -> Unit = onBack
) {
    val p = LocalMgsPalette.current
    val neu = p.material == MgsMaterial.NEUMORPHISM
    Column(verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
            Column(Modifier.weight(1f)) {
                ClayPageHeader(
                    eyebrow = "Measured telemetry",
                    title = "Stream diagnostics",
                    subtitle = "Real-time metrics. Unavailable values show NOT MEASURED.",
                    accent = ClayAccent.Info
                )
            }
            ClayButton("Preview live", onPreview, style = ClayButtonStyle.Raised)
        }
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(0)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(8.compactSpace)
            ) {
                ClaySectionLabel("Session", tone = ClayTone.Live)
                ClayKeyValueRow("Capture phase", capturePhase, pigment = ClayPigment.forCard(1))
                ClayKeyValueRow(
                    "Broadcast",
                    when {
                        broadcastActive -> "LIVE"
                        broadcastStarting -> "STARTING"
                        else -> "STOPPED"
                    },
                    pigment = ClayPigment.forCard(2)
                )
                ClayKeyValueRow("Status", status, pigment = ClayPigment.forCard(3))
                ClayKeyValueRow("Health", health.ifBlank { "NOT MEASURED" }, pigment = ClayPigment.forCard(4))
                ClayKeyValueRow("Outputs", outputsLine.ifBlank { "NOT MEASURED" }, pigment = ClayPigment.forCard(5))
            }
        }
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(1)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(8.compactSpace)
            ) {
                ClaySectionLabel("Video / network", tone = ClayTone.Info)
                ClayKeyValueRow(
                    "Video bitrate",
                    if (liveBitrate > 0) "${liveBitrate / 1000} kbps" else "NOT MEASURED",
                    pigment = ClayPigment.forCard(6)
                )
                ClayKeyValueRow(
                    "Output FPS",
                    if (outputFps > 0) outputFps.toString() else "NOT MEASURED",
                    pigment = ClayPigment.forCard(7)
                )
                ClayKeyValueRow("Dropped video frames", droppedVideo.toString(), pigment = ClayPigment.forCard(8))
                ClayKeyValueRow("Dropped audio frames", droppedAudio.toString(), pigment = ClayPigment.forCard(9))
                ClayKeyValueRow(
                    "Reconnects (primary / secondary)",
                    "$reconnectsPrimary / $reconnectsSecondary",
                    pigment = ClayPigment.forCard(10)
                )
                ClayKeyValueRow("Encoder", if (encoderOk) "OK" else "NOT MEASURED", pigment = ClayPigment.forCard(11))
                ClayKeyValueRow("Network", if (networkOk) "OK" else "NOT MEASURED", pigment = ClayPigment.forCard(12))
            }
        }
        ClaySurface(shape = RoundedCornerShape(28.compactCorner), pigment = ClayPigment.forCard(2)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(8.compactSpace)
            ) {
                ClaySectionLabel("Audio", tone = ClayTone.Active)
                ClayKeyValueRow("Microphone", if (micMuted) "MUTED" else "LIVE", accent = !micMuted, pigment = ClayPigment.forCard(13))
                ClayKeyValueRow("Game audio", if (streamAudioMuted) "MUTED" else "LIVE", accent = !streamAudioMuted, pigment = ClayPigment.forCard(14))
                ClayKeyValueRow(
                    "Audio capture",
                    if (audioCaptureActive) "ACTIVE" else "INACTIVE",
                    pigment = ClayPigment.forCard(15)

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
