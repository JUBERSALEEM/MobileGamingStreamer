package com.jubersaleem.mobilegamingstreamer.studio.sources

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamSourceOption(val id: String, val label: String, val available: Boolean, val unavailableReason: String?)

@Composable
fun ArcstreamSourcePicker(sources: List<ArcstreamSourceOption>, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    ArcstreamDialog("Add source", onDismiss) {
        sources.forEach { source ->
            ArcstreamAction(source.label, enabled = source.available, onClick = { onSelect(source.id) })
            source.unavailableReason?.let { Text(it, color = ArcstreamDesign.muted) }
        }
    }
}
