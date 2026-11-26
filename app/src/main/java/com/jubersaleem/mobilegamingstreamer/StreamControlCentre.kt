package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Compact Stream control centre (main Stream page).
 *
 * Shows only essential information: destination summary, broadcast info,
 * current scene, pre-flight readiness and the GO LIVE control. All values
 * come from real state passed in by the shell — nothing is invented.
 * Technical settings live in Output Layout / Output Engineering.
 */
@Composable
fun StreamControlCentrePage(
    status: String,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    captureActive: Boolean,
    canGoLive: Boolean,
    goLiveBlockReason: String?,
    outputPlanLine: String?,
    destinationSummary: List<DestinationSummaryRow>,
    broadcastTitle: String,
    gameName: String,
    activeSceneName: String?,
    sceneStatus: String,
    preflight: List<PreflightRow>,
    /** QUICK AUDIO: the two stream-side mutes, backed by the broadcast service. */
    streamAudioMuted: Boolean = false,
    onStreamAudioMuted: (Boolean) -> Unit = {},
    micMuted: Boolean = false,
    onMicMuted: (Boolean) -> Unit = {},
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onOpenOutputLayout: () -> Unit,
    onOpenBroadcastManager: () -> Unit,
    onOpenSceneDesigner: () -> Unit,
    onOpenOutputEngineering: () -> Unit
) {
    val p = LocalMgsPalette.current
    val kind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    val tone = when {
        broadcastActive -> ClayTone.Live
        kind == BroadcastStatusKind.RECONNECTING || kind == BroadcastStatusKind.PARTIAL -> ClayTone.Warning
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        broadcastActive -> "ON AIR"
        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
        broadcastStarting -> "CONNECTING"
        captureActive -> "CAPTURING"
        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
        kind == BroadcastStatusKind.ERROR -> "ERROR"
        else -> "STANDBY"
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ClayPageHeader(
            eyebrow = "Stream",
            title = "Control centre",
            subtitle = "Destinations, readiness and GO LIVE — nothing else."
        )

        // GO LIVE card (most important, first).
        ClaySurface(shape = RoundedCornerShape(30.dp), depth = ClayDepth.Deep) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        ClaySectionLabel("Broadcast")
                        Text(
                            text = stateLabel,
                            color = p.text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(label = stateLabel, tone = tone)
                }
                if (outputPlanLine != null) {
                    Text(
                        text = outputPlanLine,
                        color = p.warningDeep,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                if (goLiveBlockReason != null && !broadcastActive && !broadcastStarting) {
                    Text(
                        text = goLiveBlockReason,
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                if (broadcastActive) {
                    ClayButton(
                        label = "STOP BROADCAST",
                        onClick = onStopLive,
                        style = ClayButtonStyle.Raised,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    ClayButton(
                        label = if (broadcastStarting) "STARTING…" else "GO LIVE",
                        onClick = onGoLive,
                        enabled = canGoLive && !broadcastStarting,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (kind == BroadcastStatusKind.ERROR) {
                    Text(
                        text = status,
                        color = p.dangerDeep,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        // Destination summary.
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        ClaySectionLabel("Destinations")
                        Text(
                            text = "Where this stream goes",
                            color = p.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayButton(
                        label = "MANAGE",
                        onClick = onOpenOutputLayout,
                        style = ClayButtonStyle.Raised
                    )
                }
                if (destinationSummary.isEmpty()) {
                    Text(
                        text = "No destinations enabled. Open Output Layout to enable one.",
                        color = p.muted,
                        fontSize = 11.sp
                    )
                } else {
                    destinationSummary.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = row.name,
                                    color = p.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = row.detail,
                                    color = p.muted,
                                    fontSize = 11.sp
                                )
                            }
                            ClayStatusPill(label = row.chip, tone = row.tone)
                        }
                    }
                }
            }
        }

        // Broadcast info + scene (two compact cards).
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        ClaySectionLabel("Broadcast info")
                        Text(
                            text = broadcastTitle.ifBlank { "—" },
                            color = p.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Game: ${gameName.ifBlank { "—" }}",
                            color = p.muted,
                            fontSize = 11.sp
                        )
                    }
                    ClayButton(
                        label = "EDIT",
                        onClick = onOpenBroadcastManager,
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Edit
                    )
                }
            }
        }

        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        ClaySectionLabel("Current scene")
                        Text(
                            text = activeSceneName ?: "No scene selected",
                            color = p.text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = sceneStatus,
                            color = p.muted,
                            fontSize = 11.sp
                        )
                    }
                    ClayButton(
                        label = "DESIGN",
                        onClick = onOpenSceneDesigner,
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Layers
                    )
                }
            }
        }

        // Pre-flight readiness.
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ClaySectionLabel("Pre-flight readiness")
                preflight.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = row.label,
                            color = p.text,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        ClayStatusPill(label = row.state, tone = row.tone)
                    }
                }
            }
        }

        // QUICK AUDIO: the mutes that matter mid-stream, without leaving
        // the LIVE page. Both call the broadcast service directly, exactly
        // like the floating panel's switches. The local speaker mute is NOT
        // here: it is device volume ownership owned by the floating panel,
        // and duplicating it in-app could double-apply.
        ClaySectionLabel("Quick audio")
        ClaySurface(shape = RoundedCornerShape(30.dp), depth = ClayDepth.Medium) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ClayToggleRow(
                    title = "Stream audio",
                    description = if (streamAudioMuted) {
                        "Muted for every destination. Mic and game audio both silent."
                    } else {
                        "Mic + game audio reach every destination."
                    },
                    checked = !streamAudioMuted,
                    onCheckedChange = { onStreamAudioMuted(!it) }
                )
                ClayToggleRow(
                    title = "Microphone",
                    description = "Mutes only the mic leg; game audio keeps streaming. Unavailable in GAME mode.",
                    checked = !micMuted,
                    onCheckedChange = { onMicMuted(!it) }
                )
            }
        }

        // Advanced links (kept off the main surface).
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClayButton(
                label = "OUTPUT ENGINEERING",
                onClick = onOpenOutputEngineering,
                style = ClayButtonStyle.Inset,
                icon = Icons.Rounded.Speed,
                modifier = Modifier.weight(1f)
            )
            ClayButton(
                label = "SETTINGS",
                onClick = onOpenOutputLayout,
                style = ClayButtonStyle.Inset,
                icon = Icons.Rounded.Settings,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** One destination row on the Stream control centre. */
data class DestinationSummaryRow(
    val name: String,
    val detail: String,
    val chip: String,
    val tone: ClayTone
)

/** One pre-flight readiness row. */
data class PreflightRow(
    val label: String,
    val state: String,
    val tone: ClayTone
)
