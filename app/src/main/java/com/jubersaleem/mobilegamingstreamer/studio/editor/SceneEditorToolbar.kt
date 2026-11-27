package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamEditorToolbar(onLayers: () -> Unit, onSources: () -> Unit, onInspector: () -> Unit, selectionAvailable: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ArcstreamAction("Layers", onClick = onLayers)
        ArcstreamAction("Add source", onClick = onSources)
        ArcstreamAction("Inspect", enabled = selectionAvailable, onClick = onInspector)
    }
}
