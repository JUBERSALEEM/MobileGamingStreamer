package com.jubersaleem.mobilegamingstreamer.studio.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamLayerControls(locked: Boolean, visible: Boolean, onToggleLock: () -> Unit, onToggleVisibility: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArcstreamAction(if (locked) "Unlock" else "Lock", onClick = onToggleLock)
            ArcstreamAction(if (visible) "Hide" else "Show", onClick = onToggleVisibility)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArcstreamAction("Duplicate", onClick = onDuplicate)
            ArcstreamAction("Delete", onClick = onDelete)
        }
    }
}
