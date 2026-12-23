package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Recording survives page navigation; bounded worker ends automatically after one hour. */
@Composable
fun PipelineDiagnosticsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view by PipelineRecording.state.collectAsState()
    val outputThermal by com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.outputState.collectAsState()
    val thermalBudget by com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.collectAsState()
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            feedback = try {
                withContext(Dispatchers.IO) {
                    val report = PipelineRecording.json()
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("No output stream")
                    output.bufferedWriter().use { it.write(report) }
                }
                "JSON report saved."
            } catch (_: Exception) { "Could not save report. Choose another location and retry." }
            busy = false
        }
    }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            feedback = try {
                withContext(Dispatchers.IO) {
                    val report = PipelineRecording.textReport()
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("No output stream")
                    output.bufferedWriter().use { it.write(report) }
                }
                "Text report saved."
            } catch (_: Exception) { "Could not save report. Choose another location and retry." }
            busy = false
        }
    }
    ClaySurface {
        Column(Modifier.fillMaxWidth().padding(16.compactSpace), verticalArrangement = Arrangement.spacedBy(12.compactSpace)) {
            ClaySectionLabel("Pipeline recording · phone only")
            Text(view.text, color = LocalMgsPalette.current.text)
            Text(thermalBudget.message, color = LocalMgsPalette.current.muted)
            outputThermal.forEach { (id, decision) -> Text("$id: $decision", color = LocalMgsPalette.current.muted) }
            ClayButton(label = if (view.recording) "STOP DIAGNOSTIC RECORDING" else "START DIAGNOSTIC RECORDING",
                modifier = Modifier.fillMaxWidth(), onClick = {
                    feedback = ""
                    try {
                        if (view.recording) PipelineRecording.stop() else PipelineRecording.start(context)
                    } catch (_: Exception) { feedback = "Could not start recording. No report was created." }
                })
            if (view.exportAvailable && !view.recording && !busy) {
                ClayButton(label = "SAVE JSON REPORT", modifier = Modifier.fillMaxWidth(),
                    onClick = { save.launch("mgs-pipeline-report.json") })
                ClayButton(label = "SAVE TEXT REPORT", modifier = Modifier.fillMaxWidth(),
                    onClick = { saveText.launch("mgs-diagnostics-report.txt") })
                ClayButton(label = "SHARE JSON REPORT", modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch {
                        busy = true
                        feedback = try {
                            val uri = withContext(Dispatchers.IO) {
                                val directory = File(context.cacheDir, "pipeline-reports").apply { mkdirs() }
                                // One bounded cache file, not a growing export archive.
                                val file = File(directory, "mgs-pipeline-report.json")
                                val reportUri = FileProvider.getUriForFile(context, context.packageName + ".pipeline-reports", file)
                                context.revokeUriPermission(reportUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                file.writeText(PipelineRecording.json())
                                reportUri
                            }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                clipData = ClipData.newRawUri("Pipeline report", uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Share pipeline report"))
                            "Report ready to share."
                        } catch (_: Exception) { "Could not share report. Use Save JSON report instead." }
                        busy = false
                    }
                })
            }
            if (feedback.isNotBlank()) Text(feedback, color = LocalMgsPalette.current.muted)
            Text("Disabled by default. Records numeric stage windows every 30 seconds for up to one hour, including while this page is closed. Short events may be missed. No keys, endpoints, source names or pixels. Starting replaces the previous in-memory recording. Export before closing the app. Encoder output is not receiver playback FPS.",
                color = LocalMgsPalette.current.muted)
        }
    }
}
