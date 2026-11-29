package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy

/** In-app guided pop-up: never overlays or simulates Android's actual consent UI. */
@Composable
internal fun StartupPipelineDialog(state: StudioUiState, actions: StudioActions) {
    val p = LocalMgsPalette.current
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
            "DESTINATIONS" -> "NEXT · OUTPUT"
            "OUTPUT" -> "NEXT · REVIEW PUBLICATION"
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
                                    actions.onDismissStartupGuide()
                                    actions.onPageChange(if (dest.id == CustomDestinationPolicy.YOUTUBE_ID) "ACCOUNTS" else "STREAM")
                                } else if (dest.id == CustomDestinationPolicy.YOUTUBE_ID) {
                                    actions.onToggleYouTubeSelection(!dest.enabled)
                                } else actions.onToggleCustomDestination(dest.id, !dest.enabled)
                            }
                        )
                    }
                    ClayButton("ADD / EDIT PLATFORM URL AND KEY", onClick = {
                        actions.onDismissStartupGuide(); actions.onPageChange("STREAM")
                    }, style = ClayButtonStyle.Raised)
                } else {
                    Text("Same output copies the first selected platform's complete profile. Separate profiles remain available in Video Quality; at most two independent outputs can run.",
                        color = p.muted, fontSize = 12.sp)
                    ClayButton("USE SAME OUTPUT FOR SELECTED PLATFORMS", actions.onMatchSelectedOutputs,
                        enabled = state.outputDestinations.count { it.enabled } > 1, style = ClayButtonStyle.Raised)
                    Text(state.status, color = p.text, fontSize = 12.sp)
                    ClayButton("EDIT VIDEO QUALITY / ORIENTATION", onClick = {
                        actions.onDismissStartupGuide(); actions.onPageChange(SettingsRoutes.OUTPUT_ENGINEERING)
                    }, style = ClayButtonStyle.Raised)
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
