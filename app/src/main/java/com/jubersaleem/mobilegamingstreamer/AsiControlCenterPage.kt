package com.jubersaleem.mobilegamingstreamer

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.capture.AsiControlModel
import com.jubersaleem.mobilegamingstreamer.capture.AdaptiveWorkloadStore
import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
import com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import kotlinx.coroutines.delay

/** This screen observes the service-owned coordinator; it never creates a controller. */
@Composable
internal fun AsiControlCenterPage(sessionPresent: Boolean, mode: StreamingMode, abrEnabled: Boolean,
    configuredOutput: String?, capabilityStates: Map<String, CapabilityState>, audioCaptureActive: Boolean, audioMuted: Boolean,
    onBack: () -> Unit, onOpenVideoSettings: () -> Unit) {
    val p = LocalMgsPalette.current
    val snapshot by ThermalWorkloadMonitor.asiControl.collectAsState()
    val actualAuto by ThermalWorkloadMonitor.autoBitrate.collectAsState()
    val outputEvidence by ThermalWorkloadMonitor.outputEvidence.collectAsState()
    val learningStatus by AdaptiveWorkloadStore.status.collectAsState()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(sessionPresent) {
        now = SystemClock.elapsedRealtime()
        while (sessionPresent) { delay(2_000); now = SystemClock.elapsedRealtime() }
    }
    val view = AsiControlModel.render(snapshot, now, sessionPresent)
    Column(verticalArrangement = Arrangement.spacedBy(14.compactSpace)) {
        ClayPageHeader("Adaptive streaming intelligence", "ASI Control Center",
            "Real observations, protection and decision history for this session.",
            accent = ClayAccent.Info)
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(0)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                ClaySectionLabel("Coordinator status", tone = ClayTone.Info)
                Text(view.status.uppercase(), color = p.text, fontSize = 18.compactSp, fontWeight = FontWeight.ExtraBold)
                Text(view.detail, color = p.muted, fontSize = 12.compactSp, lineHeight = 17.compactLineSp)
                ClayInstrumentBay(pigment = ClayPigment.forCard(1)) {
                    ClayKeyValueRow("Configured streaming mode", mode.label,
                        pigment = ClayPigment.forCard(2))
                    ClayKeyValueRow("Automatic bitrate preference", if (abrEnabled) "Enabled" else "Disabled",
                        pigment = ClayPigment.forCard(3))
                    ClayKeyValueRow("Active session setting", if (!sessionPresent || actualAuto == null) "Not confirmed"
                        else if (actualAuto == true) "Enabled" else "Disabled",
                        pigment = ClayPigment.forCard(4))
                    Text("Thermal and capture safety remain active independently of the bitrate setting.",
                        color = p.muted, fontSize = 10.compactSp, lineHeight = 15.compactLineSp)
                }
                ClayButton("VIDEO & AUTO SETTINGS", onOpenVideoSettings, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
            }
        }
        AsiSection("Advertised device capability", capabilityStates.toSortedMap().map { (profile, state) ->
            AsiControlModel.Row(profile, when (state) {
                CapabilityState.SUPPORTED -> "Advertised"
                CapabilityState.UNSUPPORTED -> "Not advertised"
                CapabilityState.UNKNOWN -> "Unknown"
                CapabilityState.NOT_TESTED -> "Not tested"
            })
        }, "Latest editor probe only; orientation and output profiles may differ. Advertisement is not sustained-workload qualification.")
        AsiSection("Local startup experience", listOf(AsiControlModel.Row("This session",
            if (sessionPresent) learningStatus.display(now) else "No active learning session")),
            "Smart Auto may use matching local pressure and a prior ten-minute progress window for six hours. The window requires locally advancing audio capture and AAC output; unobservable audio keeps learning inconclusive. It does not certify audio quality, sync, device capacity or receiver playback. Scene, audio, preview or bitrate changes can invalidate learning.")
        AsiSection("Protection signals", view.signals, "Local observations only; transport writes do not verify receiver playback.")
        AsiSection("Current workload", view.workload + listOf(
            AsiControlModel.Row("Configured outputs", configuredOutput?.takeIf { it.isNotBlank() } ?: "Not configured"),
            AsiControlModel.Row("Audio capture", if (!sessionPresent) "Not assessed" else if (audioMuted) "Muted" else if (audioCaptureActive) "Active locally; receiver unverified" else "Not confirmed")
        ), "CPU, GPU, game frame rate, temperature and battery impact are not measured here.")
        val localOutput = outputEvidence?.takeIf { sessionPresent && now >= it.atMs && now - it.atMs <= 15_000 }
        AsiSection("Render and encoder observations", localOutput?.descriptions?.mapIndexed { index, text ->
            AsiControlModel.Row("Local output ${index + 1}", text)
        }.orEmpty(), "Fresh render-owner reports are local only; they do not establish receiver playback or game smoothness.")
        AsiSection("Changes and verification", view.commands, "Setter return and later codec output are not proof that the requested rate took effect.")
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(1)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                ClaySectionLabel("Recovery", tone = ClayTone.Warning)
                Text(view.recovery, color = p.text, fontSize = 12.compactSp, lineHeight = 18.compactLineSp)
                Text("Upward bitrate changes are cautious probes, not proof of unused network capacity.", color = p.muted,
                    fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
            }
        }
        ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(2)) {
            Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
                ClaySectionLabel("Recent decisions · this session", tone = ClayTone.Active)
                if (view.history.isEmpty()) Text("No decision history for this session yet.", color = p.muted, fontSize = 12.compactSp)
                view.history.forEachIndexed { index, event ->
                    ClayInstrumentBay(pigment = ClayPigment.forCard(index + 1)) {
                        Text(event.title, color = p.text, fontSize = 12.compactSp, fontWeight = FontWeight.Bold)
                        Text(event.detail, color = p.muted, fontSize = 11.compactSp, lineHeight = 16.compactLineSp)
                        val age = (now - event.atMs).coerceAtLeast(0) / 1000
                        Text("${age}s ago", color = p.muted, fontSize = 10.compactSp)
                    }
                }
                Text("History is limited to the current session and contains no stream keys or destination addresses.",
                    color = p.muted, fontSize = 10.compactSp, lineHeight = 15.compactLineSp)
            }
        }
        ClayButton("BACK TO STREAM", onBack, style = ClayButtonStyle.Raised, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AsiSection(title: String, rows: List<AsiControlModel.Row>, note: String) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(32.dp), depth = ClayDepth.Deep, pigment = ClayPigment.forCard(3)) {
        Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(10.compactSpace)) {
            ClaySectionLabel(title)
            if (rows.isEmpty()) Text("Not assessed", color = p.muted, fontSize = 12.compactSp)
            rows.forEachIndexed { index, row ->
                val rowPigment = ClayPigment.forCard(index + 3)
                val rowPalette = p.forPigment(rowPigment)
                ClayInstrumentBay(pigment = rowPigment) {
                    Text(row.label, color = rowPalette.muted, fontSize = 10.compactSp, fontWeight = FontWeight.Bold)
                    Text(row.value, color = rowPalette.text, fontSize = 12.compactSp, lineHeight = 18.compactLineSp)
                }
            }
            Text(note, color = p.muted, fontSize = 10.compactSp, lineHeight = 15.compactLineSp)
        }
    }
}
