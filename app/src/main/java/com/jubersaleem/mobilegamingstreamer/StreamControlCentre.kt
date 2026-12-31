package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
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
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import com.jubersaleem.mobilegamingstreamer.product.MgsPillToggle

/**
 * The Stream tab: one screen to go live.
 *
 * Layout, top to bottom:
 * 1. Real session status and GO LIVE / STOP, with actionable failures.
 * 2. Where to stream: one row per destination, each with a toggle.
 *    YouTube is connected from Accounts. RTMP destinations are added,
 *    edited and removed here, in one dialog.
 * 3. Broadcast metadata, selected scene and configuration preview.
 * 4. Links to startup and encoder settings.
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
    onOpenAsi: () -> Unit = {},
    onMatchSelectedOutputs: () -> Unit = {},
    onOpenStartupGuide: () -> Unit = {},
    startupStage: String = "DESTINATIONS",
    qualityContent: (@Composable () -> Unit)? = null,
    streamingMode: StreamingMode = StreamingMode.AUTO,
    qualityUi: StreamQualityUiState = StreamQualityUiState(),
    streamAudioMuted: Boolean = false
) {
    val p = LocalMgsPalette.current
    val kind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    val tone = when {
        kind == BroadcastStatusKind.DEGRADED || kind == BroadcastStatusKind.PARTIAL || kind == BroadcastStatusKind.RECONNECTING -> ClayTone.Warning
        broadcastActive -> ClayTone.Live
        broadcastStarting || captureActive -> ClayTone.Active
        kind == BroadcastStatusKind.ERROR || startupStage == "ERROR" -> ClayTone.Alert
        else -> ClayTone.Idle
    }
    val stateLabel = when {
        kind == BroadcastStatusKind.DEGRADED -> "DEGRADED"
        kind == BroadcastStatusKind.PARTIAL -> "PARTLY LIVE"
        kind == BroadcastStatusKind.RECONNECTING -> "RECONNECTING"
        broadcastActive -> "ON AIR"
        broadcastStarting -> "CONNECTING"
        captureActive -> "CAPTURING"
        kind == BroadcastStatusKind.ERROR || startupStage == "ERROR" -> "ERROR"
        else -> "READY"
    }

    // Editor state for the one RTMP dialog. `editingId` null = add.
    var showEditor by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    val editing = editingId?.let { id -> customDestinations.firstOrNull { it.id == id } }

    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        // The live action and real session status are the first panel, as in the
        // supplied control-centre reference. All destinations remain editable below.
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(0)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace),
                verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.compactSpace),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (broadcastStarting && !broadcastActive)
                        CircularProgressIndicator(Modifier.size(20.dp), color = p.primary, strokeWidth = 2.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.compactSpace)) {
                        ClaySectionLabel("Broadcast session", tone = ClayTone.Live)
                        Text(text = status, color = if (kind == BroadcastStatusKind.ERROR) p.dangerDeep else p.text,
                            fontSize = 14.compactSp, fontWeight = FontWeight.SemiBold, lineHeight = 19.compactLineSp)
                        if (!broadcastActive && !broadcastStarting && goLiveBlockReason != null && goLiveBlockReason != status)
                            Text(goLiveBlockReason, color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                        directPhaseLine(directPhase, directPhaseDetail)?.let { Text(it, color = p.muted, fontSize = 11.compactSp) }
                    }
                    ClayStatusPill(stateLabel, tone)
                }
                // A recessed instrument bay is driven by actual app state. "Not
                // confirmed" is intentionally distinct from healthy or failed.
                val sessionPresent = broadcastActive || broadcastStarting
                val readouts = StreamConsoleModel.readouts(capturePhase, captureActive,
                    sessionPresent && qualityUi.encoderOk,
                    if (sessionPresent) qualityUi.health else "UNKNOWN", streamAudioMuted)
                ClayInstrumentBay(pigment = ClayPigment.forCard(1)) {
                    val bayPalette = p.forPigment(ClayPigment.forCard(1))
                    ClaySectionLabel("Local signal path", tone = ClayTone.Info)
                    readouts.chunked(2).forEachIndexed { rowIndex, pair ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                            pair.forEachIndexed { columnIndex, reading ->
                                ClayStat(reading.label, reading.value, reading.active, Modifier.weight(1f),
                                    pigment = ClayPigment.forCard(rowIndex * 2 + columnIndex + 2))
                            }
                        }
                    }
                    Text("Local indicators only · receiver playback not verified", color = bayPalette.muted,
                        fontSize = 10.compactSp, lineHeight = 14.compactLineSp)
                }
                if (broadcastActive && isCaptureInterruptedPhase(capturePhase))
                    CaptureInterruptionBanner(capturePhase, onReconnectCapture)
                if (broadcastActive) ClayButton("STOP", onStopLive, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
                else ClayButton(if (broadcastStarting) "PREPARING STREAM…" else "GO LIVE", onGoLive,
                    enabled = canGoLive && !broadcastStarting, modifier = Modifier.fillMaxWidth())
                if (broadcastStarting && !broadcastActive)
                    ClayButton(label = "CANCEL STARTUP", onClick = onStopLive, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
                Text("GO LIVE asks Android for screen-sharing consent. Choose Share One App or Share Entire Screen before publishing to the selected destinations.",
                    color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
            }
        }
        if (broadcastActive || broadcastStarting) {
            val previewBudget by com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.collectAsState()
            val outputChanges by com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.outputState.collectAsState()
            val activeAuto by com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.autoBitrate.collectAsState()
            val summary = liveGuidance(capturePhase, qualityUi.health, qualityUi.encoderOk,
                activeAuto ?: qualityUi.abrEnabled, previewBudget.constrained, qualityUi.abrProof, streamAudioMuted)
            ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(1)) {
                Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                    ClaySectionLabel(if (streamingMode == StreamingMode.AUTO) "Smart Auto · live guidance" else "Live guidance · ${streamingMode.label}")
                    Text(summary.headline, color = p.text, fontSize = 16.compactSp, fontWeight = FontWeight.Bold)
                    Text(summary.detail, color = p.muted, fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
                    if (activeAuto == null) Text("Automatic bitrate session setting not yet confirmed.", color = p.muted, fontSize = 10.compactSp)
                    if (previewBudget.constrained) Text(previewBudget.message, color = p.warning, fontSize = 11.compactSp)
                    if (outputChanges.isNotEmpty()) Text(outputChanges.values.distinct().joinToString("\n"), color = p.muted, fontSize = 11.compactSp)
                    Text("Local observations only. Check picture and sound at each receiving platform.", color = p.muted, fontSize = 10.compactSp)
                }
            }
        }
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(2)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                ClaySectionLabel("Adaptive streaming intelligence")
                Text("ASI Control Center", color = p.text, fontSize = 18.compactSp, fontWeight = FontWeight.ExtraBold)
                Text("See live protection signals, current decisions and what remains unverified.", color = p.muted,
                    fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
                ClayButton("OPEN ASI CONTROL CENTER", onOpenAsi, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
            }
        }
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(3)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ClaySectionLabel("Broadcast routing", tone = ClayTone.Accent)
                        Text("Streaming destinations", color = p.text, fontSize = 18.compactSp, fontWeight = FontWeight.ExtraBold)
                    }
                    ClayStatusPill("${destinations.count { it.enabled }} SELECTED", ClayTone.Accent)
                }
                destinations.forEachIndexed { destIndex, dest ->
                    val rowPigment = ClayPigment.forCard(destIndex + 1)
                    val rowPalette = p.forPigment(rowPigment)
                    CompositionLocalProvider(LocalMgsPalette provides rowPalette) {
                        Row(Modifier.fillMaxWidth().clayMaterial(p, RoundedCornerShape(50),
                            rowPigment.stops(p)[1], rank = ClayRank.Control, pigment = rowPigment)
                            .padding(start = 10.compactSpace, end = 14.compactSpace,
                                top = 10.compactSpace, bottom = 10.compactSpace),
                            horizontalArrangement = Arrangement.spacedBy(12.compactSpace),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(52.dp).clayMaterial(p, CircleShape,
                                rowPigment.badgeFill(p), rank = ClayRank.Chip, drop = false),
                                contentAlignment = Alignment.Center) {
                                ProviderMark(dest.providerIdentity, size = 42.dp)
                            }
                            DestinationRow(dest,
                                onToggle = { on -> onToggleDestination(dest.id, on) },
                                onOpen = {
                                    if (dest.id == CustomDestinationPolicy.YOUTUBE_ID) {
                                        if (!dest.selectable) onConnectYouTube()
                                    } else { editingId = dest.id; showEditor = true }
                                })
                        }
                    }
                }
                outputPlanLine?.takeIf { it.isNotBlank() }?.let {
                    val previewPigment = ClayPigment.forCard(destinations.size + 1)
                    val previewPalette = p.forPigment(previewPigment)
                    ClayInstrumentBay(pigment = previewPigment) {
                        ClaySectionLabel("Configured output preview", tone = ClayTone.Active)
                        Text(it, color = previewPalette.text, fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
                        Text("Configuration only; encoder preparation follows consent. Check delivery on the receiving platform.",
                            color = previewPalette.muted, fontSize = 10.compactSp, lineHeight = 15.compactLineSp)
                    }
                }
                ClayButton("ADD RTMP DESTINATION", { editingId = null; showEditor = true },
                    style = ClayButtonStyle.Raised, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth())
                if (destinations.none { it.enabled }) Text(
                    "Connect YouTube in Accounts, or add an RTMP destination and turn its switch on.",
                    color = p.muted, fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
            }
        }
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(4)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        ClaySectionLabel("Broadcast metadata", tone = ClayTone.Warning)
                        Text("Stream details", color = p.text, fontSize = 18.compactSp, fontWeight = FontWeight.ExtraBold)
                    }
                    ClayButton("Edit", onOpenBroadcastManager, style = ClayButtonStyle.Raised, icon = Icons.Rounded.Edit)
                }
                val metaPigment = ClayPigment.forCard(1)
                val metaPalette = p.forPigment(metaPigment)
                Column(Modifier.fillMaxWidth().clayMaterial(p, RoundedCornerShape(24.dp),
                    metaPigment.stops(p)[1], rank = ClayRank.Control, pigment = metaPigment)
                    .padding(12.compactSpace),
                    verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
                    Text(broadcastTitle.ifBlank { "Untitled broadcast" }, color = metaPalette.text, fontSize = 16.compactSp, fontWeight = FontWeight.Bold)
                    Text("${gameName.ifBlank { "No game selected" }} · ${activeSceneName ?: "No scene selected"}",
                        color = metaPalette.muted, fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
                }
            }
        }
        qualityContent?.invoke()
        if (destinations.count { it.enabled } > 1) {
            ClayButton("SAME OUTPUT FOR SELECTED PLATFORMS", onMatchSelectedOutputs,
                enabled = !broadcastActive && !broadcastStarting, style = ClayButtonStyle.Raised,
                modifier = Modifier.fillMaxWidth())
            Text("Matching profiles share an encoder. Different profiles require independent encoders.",
                color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.compactSpace)) {
            ClayButton("STARTUP GUIDE", onOpenStartupGuide, style = ClayButtonStyle.Raised, modifier = Modifier.weight(1f))
            ClayButton("VIDEO QUALITY", onOpenAdvanced, style = ClayButtonStyle.Raised,
                icon = Icons.Rounded.Speed, modifier = Modifier.weight(1f))
        }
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
        horizontalArrangement = Arrangement.spacedBy(10.compactSpace)
    ) {
        Column(modifier = Modifier.weight(1f).clickable(onClick = onOpen)) {
            Text(
                text = dest.name,
                color = p.text,
                fontSize = 14.compactSp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = dest.detail,
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 15.compactLineSp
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
        Column(verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
            RtmpPlatformPicker { preset ->
                name = preset.label
                server = preset.serverUrl
                key = ""
                replaceKey = true
                guidance = preset.guidance
            }
            Text(text = guidance, color = p.muted, fontSize = 11.compactSp)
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
                    fontSize = 11.compactSp,
                    lineHeight = 15.compactLineSp
                )
            }
            Text(
                text = "Stream keys are stored encrypted on this device and never shown after saving.",
                color = p.muted,
                fontSize = 11.compactSp,
                lineHeight = 16.compactLineSp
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
    /** Host-derived platform logo; editable destination names never choose the identity. */
    val providerIdentity: RtmpProviderIdentity,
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
        "Searches the full profile ladder against encoder evidence, explicit bitrate budgets and Android safety limits. Saved resolution/FPS are preferences, not ceilings. GO LIVE may use a short upload sample on the validated default network for an aggregate bitrate budget, including metered mobile data that may count toward your carrier allowance or incur charges; the slower of two samples and 25% headroom are used. This is not destination-specific or sustained, and receiver playback is not verified. Unknown upload uses the stated 720p30 policy target, not a measurement; live safety controls can adjust workload."
    StreamingMode.HIGH_QUALITY ->
        "Keeps the highest resolution this device advertises, up to your saved values, with the top bitrate " +
            "for that setting. 2K60 is used only when this device advertises it."
    StreamingMode.PERFORMANCE ->
        "Selects 30 fps and up to 1080p with a guidance bitrate. Sustained performance and frame pacing are not measured here."
    StreamingMode.CUSTOM ->
        "Uses exactly the values you saved for each destination. Anything this device cannot run is rejected " +
            "before start, with the closest compatible setting. Your saved values are never rewritten."
}
