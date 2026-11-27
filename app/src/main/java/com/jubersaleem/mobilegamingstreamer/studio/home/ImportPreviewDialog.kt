package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamImportPreviewDialog(sceneNames: List<String>, warnings: List<String>, canImport: Boolean, onDismiss: () -> Unit, onImport: () -> Unit) {
    ArcstreamDialog("Import studio", onDismiss) {
        Text("${sceneNames.size} scenes", color = ArcstreamDesign.text)
        sceneNames.forEach { Text(it, color = ArcstreamDesign.text) }
        warnings.forEach { Text(it, color = ArcstreamDesign.muted) }
        ArcstreamAction("Import", enabled = canImport, onClick = onImport)
        ArcstreamAction("Cancel", onClick = onDismiss)
    }
}
