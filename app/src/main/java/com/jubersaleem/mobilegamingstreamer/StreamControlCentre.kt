package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.product.MgsPillToggle

/**
 * The Stream tab: one screen to go live.
 *
 * Layout, top to bottom:
 * 1. Status and GO LIVE / STOP.
 * 2. Where to stream: one row per destination, each with a toggle.
 *    YouTube is connected from Accounts. RTMP destinations are added,
 *    edited and removed here, in one dialog.
 * 3. Title and scene, with one edit link to the Broadcast Manager.
 * 4. One link to quality and encoder settings.
 *
 * Every value comes from the shell's real state. Nothing is invented.
 */
@Composable
fun StreamControlCentrePage(
    status: String,
    broadcastActive: Boolean,
    broadcastStarting: Boolean,
    captureActive: Boolean,
    capturePhase: String,
    // P0 GO-LIVE: the Direct startup stage + preserved failure reason
    // (failed GO LIVE must render its real cause, never a silent IDLE).
    directPhase: String = "IDLE",
    directPhaseDetail: String = "",
    onReconnectCapture: () -> Unit,
    canGoLive: Boolean,
    goLiveBlockReason: String?,
    outputPlanLine: String?,
    destinations: List<OutputLayoutDestination>,
    customDestinations: List<CustomRtmpDestination>,
    customDestinationKeys: Map<String, Boolean>,
    broadcastTitle: String,
    gameName: String,
    activeSceneName: String?,
    onGoLive: () -> Unit,
    onStopLive: () -> Unit,
    onToggleDestination: (String, Boolean) -> Unit,
    onConnectYouTube: () -> Unit,
    onAddCustomDestination: (String, String, String) -> Unit,
    onUpdateCustomDestination: (String, String, String, String?) -> Unit,
    onDeleteCustomDestination: (String) -> Unit,
    onOpenBroadcastManager: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onMatchSelectedOutputs: () -> Unit = {},
    onOpenStartupGuide: () -> Unit = {},
    startupStage: String = "DESTINATIONS"
) {
    val p = LocalMgsPalette.current
    val kind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    val tone = when {
        broadcastActive -> ClayTone.Live
        kind == BroadcastStatusKind.PARTIAL || kind == BroadcastStatusKind.RECONNECTING -> ClayTone.Warning
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR || startupStage == "ERROR" -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        broadcastActive -> "ON AIR"
        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
        broadcastStarting -> "CONNECTING"
        captureActive -> "CAPTURING"
        kind == BroadcastStatusKind.ERROR || startupStage == "ERROR" -> "ERROR"
        else -> "READY"
    }

    // Editor state for the one RTMP dialog. `editingId` null = add.
    var showEditor by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    val editing = editingId?.let { id -> customDestinations.firstOrNull { it.id == id } }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ClayPageHeader(
            eyebrow = "Stream",
            title = "Go live",
            subtitle = "Choose where to stream, then tap GO LIVE."
        )

        ClaySurface(shape = RoundedCornerShape(24.dp), subtone = ClaySubtone.PERIWINKLE) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ClaySectionLabel("Guided startup pipeline")
                Text("Platforms → Broadcast info → Orientation → Resolution → FPS → Bitrate → Picture & audio → Verify → Android sharing → Encoders / connection → Live",
                    color = p.text, fontSize = 12.sp, lineHeight = 18.sp)
                Text("Current checkpoint: $startupStage. No step is marked live until the service confirms it.",
                    color = p.muted, fontSize = 11.sp)
                ClayButton(label = "OPEN STARTUP GUIDE / PROGRESS", onClick = onOpenStartupGuide,
                    style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
            }
        }
        // 1. Status and GO LIVE.
        ClaySurface(shape = RoundedCornerShape(30.dp), depth = ClayDepth.Deep, subtone = ClaySubtone.LAVENDER) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        ClaySectionLabel("Status")
                        Text(
                            text = stateLabel,
                            color = p.text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                    ClayStatusPill(label = stateLabel, tone = tone)
                }
                if (outputPlanLine != null && !broadcastActive) {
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
                if (!broadcastActive && !broadcastStarting) {
                    Text(
                        text = "Going live asks Android for screen capture. In the system picker, " +
                            "choose Share One App or Share Entire Screen.",
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                // Always expose the actual blocker/result, including denial and
                // activity recreation. Previously idle status was hidden entirely.
                if (!broadcastActive && !broadcastStarting) {
                    Text(text = status, color = p.text, fontSize = 12.sp, lineHeight = 17.sp)
                }
                if (broadcastStarting && !broadcastActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = p.primary,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = status,
                            modifier = Modifier.weight(1f),
                            color = p.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
                // P0 GO-LIVE: the actual Direct stage (and a preserved
                // failure reason) instead of a misleading silent IDLE.
                directPhaseLine(directPhase, directPhaseDetail)?.let { line ->
                    Text(
                        text = line,
                        color = if (directPhase == "FAILED") p.dangerDeep else p.muted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                if (broadcastActive) {
                    ClayButton(
                        label = "STOP",
                        onClick = onStopLive,
                        style = ClayButtonStyle.Raised,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    ClayButton(
                        label = if (broadcastStarting) "PREPARING STREAM…" else "GO LIVE",
                        onClick = onGoLive,
                        enabled = canGoLive && !broadcastStarting,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (broadcastStarting && !broadcastActive) {
                    ClayButton(
                        label = "CANCEL STARTUP",
                        onClick = onStopLive,
                        style = ClayButtonStyle.Raised,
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

        // New users: three steps, shown only until a destination is on.
        if (!broadcastActive && !broadcastStarting && destinations.none { it.enabled }) {
            ClaySurface(shape = RoundedCornerShape(28.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ClaySectionLabel("Start in three steps")
                    Text(
                        text = "1. Connect YouTube in Accounts, or add an RTMP destination below.",
                        color = p.text,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "2. Turn its switch on.",
                        color = p.text,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = "3. Tap GO LIVE, then choose Share One App or Share Entire Screen.",
                        color = p.text,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }
        }

        // Capture ended mid-stream: the one place to reconnect it.
        if (broadcastActive && isCaptureInterruptedPhase(capturePhase)) {
            ClaySurface(shape = RoundedCornerShape(28.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CaptureInterruptionBanner(
                        capturePhase = capturePhase,
                        onReconnectCapture = onReconnectCapture
                    )
                }
            }
        }

        // 2. Where to stream.
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClaySectionLabel("Multistream · Where to stream")
                Text(
                    text = "Turn on every platform for this stream. Matching profiles share one encoded output; different profiles use up to two independent encoders.",
                    color = p.muted, fontSize = 12.sp, lineHeight = 17.sp
                )
                Text(
                    text = "${destinations.count { it.enabled }} destinations selected",
                    color = p.text, fontSize = 12.sp
                )
                ClayButton(
                    label = "SAME OUTPUT FOR SELECTED PLATFORMS",
                    onClick = onMatchSelectedOutputs,
                    enabled = !broadcastActive && !broadcastStarting && destinations.count { it.enabled } > 1,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Copies the first selected platform’s video/audio profile to the others. Use Video Quality for individual output settings.",
                    color = p.muted, fontSize = 11.sp
                )
                destinations.forEach { dest ->
                    val isYouTube = dest.id == CustomDestinationPolicy.YOUTUBE_ID
                    DestinationRow(
                        dest = dest,
                        onToggle = { on -> onToggleDestination(dest.id, on) },
                        onOpen = {
                            if (isYouTube) {
                                if (!dest.selectable) onConnectYouTube()
                            } else {
                                editingId = dest.id
                                showEditor = true
                            }
                        }
                    )
                }
                if (destinations.none { it.id != CustomDestinationPolicy.YOUTUBE_ID }) {
                    Text(
                        text = "No RTMP destinations yet. Add Twitch, Kick, or your own RTMP server.",
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                ClayButton(
                    label = "ADD RTMP DESTINATION",
                    onClick = {
                        editingId = null
                        showEditor = true
                    },
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. Title and scene.
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    ClaySectionLabel("Title")
                    Text(
                        text = broadcastTitle.ifBlank { "—" },
                        color = p.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Game: ${gameName.ifBlank { "—" }} · Scene: ${activeSceneName ?: "none"}",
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

        // 4. Quality and encoder (advanced, one place).
        ClayButton(
            label = "VIDEO QUALITY",
            onClick = onOpenAdvanced,
            style = ClayButtonStyle.Inset,
            icon = Icons.Rounded.Speed,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showEditor) {
        RtmpDestinationDialog(
            existing = editing,
            hasKey = editing?.let { customDestinationKeys[it.id] == true } == true,
            onDismiss = { showEditor = false },
            onAdd = { name, server, key -> onAddCustomDestination(name, server, key) },
            onUpdate = { id, name, server, key -> onUpdateCustomDestination(id, name, server, key) },
            onDelete = { id -> onDeleteCustomDestination(id) }
        )
    }
}

/** One destination row: name, real detail, and its on/off toggle. */
@Composable
private fun DestinationRow(
    dest: OutputLayoutDestination,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f).clickable(onClick = onOpen)) {
            Text(
                text = dest.name,
                color = p.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = dest.detail,
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        MgsPillToggle(
            checked = dest.enabled,
            onCheckedChange = onToggle,
            label = "Stream to ${dest.name}",
            // A destination that is not ready can still be switched off.
            enabled = dest.selectable || dest.enabled
        )
    }
}

/**
 * Add or edit one RTMP destination. The key goes only to the encrypted
 * vault and is never shown again. A blank key on edit keeps the saved one.
 */
@Composable
internal fun RtmpDestinationDialog(
    existing: CustomRtmpDestination?,
    hasKey: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, String, String) -> Unit,
    onUpdate: (String, String, String, String?) -> Unit,
    onDelete: (String) -> Unit
) {
    val p = LocalMgsPalette.current
    val defaultPreset = com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter.PRESETS.first()
    var name by remember { mutableStateOf(existing?.name ?: defaultPreset.label) }
    var server by remember { mutableStateOf(existing?.serverUrl ?: defaultPreset.serverUrl) }
    var guidance by remember { mutableStateOf(if (existing == null) defaultPreset.guidance else "Saved URL is preserved. Changing platform does not reuse the old key.") }
    var replaceKey by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    val serverOk = StreamUrlValidator.isValidRtmpServerUrl(server.trim())
    val keyOk = key.isNotBlank() || (existing != null && hasKey && !replaceKey)
    ClayDialog(
        title = if (existing != null) "Edit destination" else "Add RTMP destination",
        onDismiss = onDismiss,
        confirmLabel = if (existing != null) "SAVE" else "ADD",
        confirmEnabled = serverOk && keyOk && CustomDestinationPolicy.isValidName(name),
        onConfirm = {
            if (existing == null) {
                onAdd(name, server.trim(), key)
            } else {
                onUpdate(existing.id, name, server.trim(), key.ifBlank { null })
            }
            onDismiss()
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RtmpPlatformPicker { preset ->
                name = preset.label
                server = preset.serverUrl
                key = ""
                replaceKey = true
                guidance = preset.guidance
            }
            Text(text = guidance, color = p.muted, fontSize = 11.sp)
            ClayTextField(
                value = name,
                onValueChange = { name = it },
                label = "Name (for example Twitch or Kick)"
            )
            ClayTextField(
                value = server,
                onValueChange = { server = it },
                label = "Server URL (rtmp:// or rtmps://)",
                mono = true
            )
            ClayTextField(
                value = key,
                onValueChange = { key = it },
                label = if (existing != null && !replaceKey) "Stream key (blank keeps the saved key)" else "Stream key (required)",
                password = true,
                mono = true
            )
            if (server.isNotBlank() && !serverOk) {
                Text(
                    text = "The server URL must start with rtmp:// or rtmps:// and include a host.",
                    color = p.danger,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
            Text(
                text = "Stream keys are stored encrypted on this device and never shown after saving.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            if (existing != null) {
                ClayButton(
                    label = "DELETE DESTINATION",
                    onClick = {
                        onDelete(existing.id)
                        onDismiss()
                    },
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Delete,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** One destination row as the Stream tab sees it. */
data class OutputLayoutDestination(
    val id: String,
    val name: String,
    val initial: String,
    val detail: String,
    val chip: String,
    val chipTone: ClayTone,
    val enabled: Boolean,
    val selectable: Boolean,
    val profile: DestinationProfile,
    /** What the current mode would run for this destination. Null when not computed. */
    val selection: com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection? = null
)

/** Plain-language description of each streaming mode. Describes behaviour, never codec internals. */
fun modeDescription(mode: StreamingMode): String = when (mode) {
    StreamingMode.AUTO ->
        "Recommended. Uses the best setting this device advertises, up to each destination's saved values. " +
            "Keeps your frame rate first. Any step-down is shown on the destination card before you go live."
    StreamingMode.HIGH_QUALITY ->
        "Keeps the highest resolution this device advertises, up to your saved values, with the top bitrate " +
            "for that setting. 2K60 is used only when this device advertises it."
    StreamingMode.PERFORMANCE ->
        "Steady pacing: 30 fps and up to 1080p, with a sustainable bitrate. Frame pacing on your device is not measured here."
    StreamingMode.CUSTOM ->
        "Uses exactly the values you saved for each destination. Anything this device cannot run is rejected " +
            "before start, with the closest compatible setting. Your saved values are never rewritten."
}
