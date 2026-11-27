package com.jubersaleem.mobilegamingstreamer.studio.layers

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamLayerUi(val id: String, val name: String, val visible: Boolean, val locked: Boolean)

@Composable
fun ArcstreamLayerManager(layers: List<ArcstreamLayerUi>, selectedId: String?, onSelect: (String) -> Unit, onMove: (String, Int) -> Unit, onDismiss: () -> Unit) {
    ArcstreamDialog("Layers", onDismiss) {
        if (layers.isEmpty()) Text("No layers in this scene.", color = ArcstreamDesign.muted)
        layers.forEachIndexed { index, layer ->
            ArcstreamAction((if (layer.id == selectedId) "✓ " else "") + layer.name, onClick = { onSelect(layer.id) })
            Text((if (layer.visible) "Visible" else "Hidden") + if (layer.locked) " • Locked" else "", color = ArcstreamDesign.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArcstreamAction("Up", enabled = index > 0, onClick = { onMove(layer.id, -1) })
                ArcstreamAction("Down", enabled = index < layers.lastIndex, onClick = { onMove(layer.id, 1) })
            }
        }
    }
}
