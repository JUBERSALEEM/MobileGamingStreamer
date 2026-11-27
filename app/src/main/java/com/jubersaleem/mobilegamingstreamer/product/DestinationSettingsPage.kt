package com.jubersaleem.mobilegamingstreamer.product

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamDestinationEditor(initialName: String, initialServer: String, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit, validate: (String, String, String) -> String?) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var server by remember(initialServer) { mutableStateOf(initialServer) }
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    ArcstreamDialog("RTMP destination", onDismiss) {
        ArcstreamField("Destination label", name, { name = it })
        ArcstreamField("RTMP server URL", server, { server = it })
        ArcstreamField("Stream key", key, { key = it }, secret = true)
        error?.let { Text(it, color = ArcstreamDesign.muted) }
        ArcstreamAction("Validate endpoint format", onClick = {
            error = validate(name.trim(), server.trim(), key) ?: "Endpoint format is valid. Network connection and stream-key acceptance are not tested until GO LIVE."
        })
        Text("Leave the key blank when editing to keep the encrypted saved key. This screen does not retrieve or display saved keys.", color = ArcstreamDesign.muted)
        ArcstreamAction("Save destination", onClick = {
            error = validate(name.trim(), server.trim(), key)
            if (error == null) onSave(name.trim(), server.trim(), key)
        })
        ArcstreamAction("Cancel", onClick = onDismiss)
    }
}
