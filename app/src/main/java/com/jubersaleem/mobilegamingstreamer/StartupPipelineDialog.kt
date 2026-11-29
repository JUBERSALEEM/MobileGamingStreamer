package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.studio.accounts.YouTubeDualVerticalSection
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy

/** In-app guided pop-up: never overlays or simulates Android's actual consent UI. */
@Composable
internal fun StartupPipelineDialog(state: StudioUiState, actions: StudioActions) {
    val p = LocalMgsPalette.current
    var editRtmp by remember { mutableStateOf<CustomRtmpDestination?>(null) }
    var addingRtmp by remember { mutableStateOf(false) }
    if (addingRtmp || editRtmp != null) {
        RtmpDestinationDialog(
            existing = editRtmp,
            hasKey = editRtmp?.id?.let { state.customDestinationKeys[it] } == true,
            onDismiss = { addingRtmp = false; editRtmp = null },
            onAdd = actions.onAddCustomDestination,
            onUpdate = actions.onUpdateCustomDestination,
            onDelete = actions.onDeleteCustomDestination
        )
    }
    val stage = state.startupStage
    val setup = stage == "DESTINATIONS" || stage == "OUTPUT"
    val terminal = stage in listOf("ERROR", "STOPPED", "LIVE", "PARTIAL")
    val title = when (stage) {
        "DESTINATIONS" -> "Step 1 · Select platforms"
        "OUTPUT" -> "Step 2 · Choose output"
        "REVIEW" -> "Step 3 · Review publication"
        "PREPARING" -> "Preparing broadcast"
        "AUDIO_PERMISSION" -> "Step 4 · Android audio permission"
        "CAPTURE_PERMISSION" -> "Step 4 · Android screen sharing"
        "DISPATCHED" -> "Step 5 · Waiting for Android service"
        "SERVICE_RECEIVED", "VALIDATING" -> "Step 5 · Service received startup"
        "CAPTURE" -> "Step 5 · Attaching approved capture"
        "ENCODER" -> "Step 5 · Preparing encoders"
        "CONNECTING" -> "Step 5 · Connecting destinations"
        "LIVE" -> "Service reports live · Verify receivers"
        "PARTIAL" -> "Partly live · Check each destination"
        "ERROR" -> "Startup needs attention"
        "STOPPED" -> "Startup / stream stopped"
        else -> "Startup progress"
    }
    ClayDialog(
        title = title,
        onDismiss = actions.onDismissStartupGuide,
        dismissLabel = "HIDE GUIDE",
        confirmLabel = when (stage) {
            "DESTINATIONS" -> "DONE · NEXT TO OUTPUT"
            "OUTPUT" -> "DONE · REVIEW PUBLICATION"
            "ERROR", "STOPPED" -> "START AGAIN · REVIEW PLATFORMS"
            else -> "CLOSE"
        },
        confirmEnabled = !setup || state.canGoLive,
        onConfirm = if (setup || stage == "ERROR" || stage == "STOPPED") actions.onContinueStartupGuide else actions.onDismissStartupGuide
    ) {
        Column(
            Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Platforms → Output → Review → Android permission → Service → Capture → Encoder → Connection",
                color = p.muted, fontSize = 11.sp, lineHeight = 17.sp)
            Text(state.startupDetail, color = if (stage == "ERROR") p.dangerDeep else p.text,
                fontSize = 13.sp, lineHeight = 19.sp)
            if (setup) {
                state.goLiveBlockReason?.let { Text(it, color = p.dangerDeep, fontSize = 12.sp) }
                state.outputPlanLine?.let { Text(it, color = p.muted, fontSize = 12.sp) }
                if (stage == "DESTINATIONS") {
                    state.outputDestinations.forEach { dest ->
                        ClayButton(
                            label = (if (dest.enabled) "ON · " else "OFF · ") + dest.name + " · " + dest.detail,
                            style = ClayButtonStyle.Raised,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (!dest.selectable) {
                                    if (dest.id == CustomDestinationPolicy.YOUTUBE_ID) actions.onYouTubeSignIn()
                                    else editRtmp = state.customDestinations.firstOrNull { it.id == dest.id }
                                } else if (dest.id == CustomDestinationPolicy.YOUTUBE_ID) {
                                    actions.onToggleYouTubeSelection(!dest.enabled)
                                } else actions.onToggleCustomDestination(dest.id, !dest.enabled)
                            }
                        )
                    }
                    Text("RTMP chain · Save a destination, select its toggle, then review the output plan. A saved key is not a connection test.", color = p.muted, fontSize = 12.sp)
                    state.customDestinations.forEach { record ->
                        ClayButton("EDIT · ${record.displayName()}", { editRtmp = record }, style = ClayButtonStyle.Raised)
                    }
                    ClayButton("ADD RTMP · URL AND KEY", { addingRtmp = true }, style = ClayButtonStyle.Raised)
                    Text("${if (state.liveSelection.customIds.isEmpty()) "Skipped · no manual RTMP selected" else "Applied · ${state.liveSelection.customIds.size} manual RTMP destination(s) selected"}", color = p.text, fontSize = 12.sp)
                    YouTubeDualVerticalSection(state.youTubeDualVertical,
                        actions.onToggleYouTubeDualVertical, actions.onSaveYouTubeDualVertical, actions.onClearYouTubeDualKey)
                    Text(when {
                        !state.youTubeDualVertical.enabled -> "Skipped · optional vertical feed is off"
                        !state.liveSelection.youtube -> "Needs attention · select YouTube Direct for vertical"
                        !state.youTubeDualVertical.keySaved -> "Needs attention · save the second vertical key"
                        else -> "Applied · vertical configuration saved (Studio association unverified)"
                    }, color = p.text, fontSize = 12.sp)
                    Text(state.status, color = p.text, fontSize = 12.sp)
                } else {
                    Text("Same output copies the first selected platform's complete profile. Separate profiles remain available in Video Quality; at most two independent outputs can run.",
                        color = p.muted, fontSize = 12.sp)
                    ClayButton("USE SAME OUTPUT FOR SELECTED PLATFORMS", actions.onMatchSelectedOutputs,
                        enabled = state.outputDestinations.count { it.enabled } > 1, style = ClayButtonStyle.Raised)
                    Text(state.status, color = p.text, fontSize = 12.sp)
                    ClayOptionGroup(
                        title = "Streaming mode · ${state.streamingMode.label}",
                        options = com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.entries.map { it.label },
                        selected = state.streamingMode.label,
                        onSelect = { label -> com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.entries
                            .firstOrNull { it.label == label }?.let(actions.onSelectStreamingMode) }
                    )
                    Text("Use Custom to request saved profiles exactly; adaptive modes may choose a safer supported output. Review the actual plan before publication.", color = p.muted, fontSize = 12.sp)
                    DestinationProfileEditorCard(state.destinationProfiles, state.customDestinations,
                        state.outputPlanLine, actions.onSaveDestinationProfile)
                    Text("Saved profiles are applied only if the output plan accepts them. Dual mode keeps horizontal landscape and vertical portrait/Fit. Opposite orientations use independent encoders; at most two independent outputs are supported.", color = p.muted, fontSize = 12.sp)
                    VisualQualityCard(state.visualMode, state.visualCustom, actions.onVisualModeChange,
                        actions.onVisualCustomChange, actions.onVisualReset)
                    Text("Audio · ${state.audioMode} (saved selection; Android permission is still required)", color = p.text, fontSize = 12.sp)
                    listOf("BALANCED", "MIC", "GAME", "BOTH").forEach { mode ->
                        ClayButton("AUDIO · $mode", { actions.onAudioModeChange(mode) }, style = ClayButtonStyle.Raised)
                    }
                }
            } else if (!terminal && stage != "REVIEW") {
                CircularProgressIndicator()
                Text("The next checkpoint appears automatically when the app/service reaches it. Android permission dialogs require your confirmation. Hide this guide to read the Stream page; this does not cancel startup.",
                    color = p.muted, fontSize = 12.sp)
            }
            if (stage == "LIVE" || stage == "PARTIAL") {
                Text(state.diagOutputsLine, color = p.text, fontSize = 12.sp)
                Text("Check video and audio on every receiving platform. A local status is not authenticated receiver-side verification.", color = p.muted, fontSize = 12.sp)
            }
            if (stage == "ERROR") {
                Text("No screen-sharing consent is reused on retry. If this repeats, report this checkpoint, app build and redacted diagnostics—not stream keys.", color = p.muted, fontSize = 12.sp)
            }
            if (state.broadcastStarting || state.broadcastActive || !setup && !terminal) {
                ClayButton("CANCEL STARTUP / STOP STREAM", actions.onStopLive,
                    style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
