package com.jubersaleem.mobilegamingstreamer.studio.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamEditorTopBar(name: String, active: Boolean, onBack: () -> Unit, onRename: () -> Unit, onSetActive: () -> Unit) {
    ArcstreamCard {
        Text(name, color = ArcstreamDesign.text)
        Text(if (active) "Active scene" else "Editing scene", color = ArcstreamDesign.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArcstreamAction("Back", onClick = onBack)
            ArcstreamAction("Rename", onClick = onRename)
            ArcstreamAction("Use scene", enabled = !active, onClick = onSetActive)
        }
    }
}
