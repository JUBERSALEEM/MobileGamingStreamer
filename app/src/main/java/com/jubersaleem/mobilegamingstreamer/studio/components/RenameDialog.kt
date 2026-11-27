package com.jubersaleem.mobilegamingstreamer.studio.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun RenameDialog(title: String, currentName: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    ArcstreamDialog(title, onDismiss) {
        ArcstreamField("Name", name, { name = it })
        ArcstreamActionGroup {
            ArcstreamAction("Cancel", onClick = onDismiss)
            ArcstreamAction("Rename", enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) })
        }
    }
}
