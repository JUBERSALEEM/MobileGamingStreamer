package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jubersaleem.mobilegamingstreamer.destination.DestinationCardsUi
import com.jubersaleem.mobilegamingstreamer.CustomDestinationSheet
import com.jubersaleem.mobilegamingstreamer.VerticalDestinationSheet
import com.jubersaleem.mobilegamingstreamer.YouTubeDestinationSheet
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
 * Technical settings live in each destination's sheet / Output Engineering.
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
    /** Phase 2: ONE card per destination (toggle ON/OFF, live dot). */
    destinationCards: List<DestinationCard>,
    /** Toggle a destination's ON/OFF (its id from [DestinationCard.id]). */
    onToggleDestination: (String, Boolean) -> Unit = { _, _ -> },
    /** Direct fix action for a GO LIVE block: opens the destination manager. */
    onResolveGoLiveBlock: () -> Unit = {},
    /** Open a destination's setup sheet (phase 3). */
    onOpenDestination: (String) -> Unit = {},
    /** Phase 3 sheet wiring: the full broadcast metadata the sheet edits. */
    broadcastMetadata: BroadcastMetadata = BroadcastMetadata(),
    onMetadataChange: (BroadcastMetadata) -> Unit = {},
    metadataPresets: List<MetadataPreset> = emptyList(),
    onSaveMetadataPreset: (String) -> Unit = {},
    onApplyMetadataPreset: (String) -> Unit = {},
    onDeleteMetadataPreset: (String) -> Unit = {},
    /** Per-destination quality profiles the sheets edit. */
    qualityDestinations: List<OutputLayoutDestination> = emptyList(),
    onSaveQualityProfile: (String, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile) -> Unit = { _, _ -> },
    /** Vertical-feed state for the YouTube/vertical sheets. */
    verticalEnabled: Boolean = false,
    verticalReady: Boolean = false,
    /** Custom broadcast thumbnail (picked image, sent to YouTube). */
    thumbnailSet: Boolean = false,
    onPickThumbnail: () -> Unit = {},
    onClearThumbnail: () -> Unit = {},
    youTubeLinked: Boolean = false,
    onVerticalToggle: (Boolean) -> Unit = {},
    onOpenAccounts: () -> Unit = {},
    /** Custom RTMP vault operations (the sheet's save/delete). */
    customServers: List<CustomServerRef> = emptyList(),
    onSaveCustomServer: (id: String?, name: String, server: String, key: String) -> Unit = { _, _, _, _ -> },
    onDeleteCustomServer: (String) -> Unit = {},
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
    onOpenSceneDesigner: () -> Unit,
    onOpenOutputEngineering: () -> Unit,
    /**
     * The simple Landscape / Portrait / Dual layout choice (device ask),
     * derived and driven by the shell. Null renders nothing, so a caller
     * that passes nothing renders exactly as before.
     */
    layoutCard: (@Composable () -> Unit)? = null
) {
    val p = LocalMgsPalette.current
    // Phase 3: which destination sheet is open (null = none). The ids are
    // the DestinationCard ids: YOUTUBE, YOUTUBE_VERTICAL, or a custom id.
    var openSheetId by remember { mutableStateOf<String?>(null) }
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
                    // Device ask: the exact blocking reason is visible
                    // beside/below the button (never tooltip-only) AND a
                    // direct fix action sits right under it.
                    Text(
                        text = goLiveBlockReason,
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    ClayButton(
                        label = "REVIEW DESTINATIONS",
                        onClick = onResolveGoLiveBlock,
                        style = ClayButtonStyle.Inset,
                        modifier = Modifier.fillMaxWidth()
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

        // Destinations: ONE card per destination (phase 2). The toggle is
        // the whole model — the caption under the cards says the count in
        // plain words. Tap a card's body to open its setup sheet (phase 3).
        ClaySurface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ClaySectionLabel("Destinations")
                if (destinationCards.isEmpty()) {
                    Text(
                        text = "No destinations yet. Add a Custom RTMP server on the Account page.",
                        color = p.muted,
                        fontSize = 11.sp
                    )
                } else {
                    destinationCards.forEach { card ->
                        DestinationCardRow(
                            card = card,
                            // Device ask: ENLISTING a destination must ask,
                            // not silently enable — turning a card ON opens
                            // its setup sheet (type/keys/quality) right
                            // away; switching OFF stays a single tap.
                            onToggle = { on ->
                                if (on) openSheetId = card.id
                                onToggleDestination(card.id, on)
                            },
                            onOpen = { openSheetId = card.id }
                        )
                    }
                    val onCount = destinationCards.count { it.enabled }
                    Text(
                        text = DestinationCardsUi.caption(onCount),
                        color = p.muted,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // The simple Landscape / Portrait / Dual choice (device ask) —
        // derived and driven by the shell; null renders nothing.
        layoutCard?.invoke()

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
                        onClick = { openSheetId = "YOUTUBE" },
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

        // Advanced link (kept off the main surface). Quality now lives in
        // each destination's sheet; Output Engineering keeps the encoder.
        ClayButton(
            label = "OUTPUT ENGINEERING",
            onClick = onOpenOutputEngineering,
            style = ClayButtonStyle.Inset,
            icon = Icons.Rounded.Speed,
            modifier = Modifier.fillMaxWidth()
        )

        // Phase 3 sheets: one per destination kind; only the open one renders.
        if (openSheetId == "YOUTUBE") {
            YouTubeDestinationSheet(
                metadata = broadcastMetadata,
                presets = metadataPresets,
                verticalEnabled = verticalEnabled,
                verticalReady = verticalReady,
                thumbnailSet = thumbnailSet,
                onPickThumbnail = onPickThumbnail,
                onClearThumbnail = onClearThumbnail,
                linked = youTubeLinked,
                quality = qualityDestinations.firstOrNull {
                    it.id == com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.YOUTUBE_ID
                },
                onMetadataChange = onMetadataChange,
                onSavePreset = onSaveMetadataPreset,
                onApplyPreset = onApplyMetadataPreset,
                onDeletePreset = onDeleteMetadataPreset,
                onVerticalToggle = onVerticalToggle,
                onOpenAccounts = { onOpenAccounts(); openSheetId = null },
                onSaveQualityProfile = { profile ->
                    qualityDestinations.firstOrNull {
                        it.id == com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.YOUTUBE_ID
                    }?.let { onSaveQualityProfile(it.id, profile) }
                },
                onDismiss = { openSheetId = null }
            )
        }
        if (openSheetId == "YOUTUBE_VERTICAL") {
            VerticalDestinationSheet(
                ready = verticalReady,
                enabled = verticalEnabled,
                onOpenAccounts = { onOpenAccounts(); openSheetId = null },
                onDismiss = { openSheetId = null }
            )
        }
        openSheetId?.takeIf { it.startsWith("CUSTOM:") }?.let { ref ->
            val server = customServers.firstOrNull { it.id == ref.removePrefix("CUSTOM:") }
            CustomDestinationSheet(
                existingId = server?.id,
                existingName = server?.name ?: "",
                existingServer = server?.server ?: "",
                quality = qualityDestinations.firstOrNull { it.id == server?.id },
                onSave = { id, name, url, key ->
                    onSaveCustomServer(id, name, url, key)
                    openSheetId = null
                },
                onDelete = if (server != null) {
                    { onDeleteCustomServer(server.id); openSheetId = null }
                } else null,
                onSaveQualityProfile = { profile ->
                    server?.let { onSaveQualityProfile(it.id, profile) }
                },
                onDismiss = { openSheetId = null }
            )
        }
    }
}

/** A custom server reference the sheet edits (no key material — vault only). */
data class CustomServerRef(
    val id: String,
    val name: String,
    val server: String
)

/**
 * One destination on the Live page (phase 2): a toggle card with a live
 * dot. [enabled] is the toggle; [live] is parsed from the broadcast
 * service's outputs line, so the dot is the service's own truth.
 */
data class DestinationCard(
    val id: String,
    val name: String,
    val detail: String,
    val enabled: Boolean,
    val live: Boolean = false
)

/** One toggle card: tap the body to configure, the switch to include. */
@Composable
private fun DestinationCardRow(
    card: DestinationCard,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit
) {
    val p = LocalMgsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = card.name,
                    color = p.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (card.live) {
                    Text(
                        text = "● LIVE",
                        color = p.primaryInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Text(text = card.detail, color = p.muted, fontSize = 11.sp)
        }
        Switch(
            checked = card.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = p.primary,
                uncheckedThumbColor = p.highlight,
                uncheckedTrackColor = p.surfaceDeep
            )
        )
    }
}

/** One pre-flight readiness row. */
data class PreflightRow(
    val label: String,
    val state: String,
    val tone: ClayTone
)
