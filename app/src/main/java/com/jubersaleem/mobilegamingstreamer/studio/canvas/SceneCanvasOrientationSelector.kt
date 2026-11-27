package com.jubersaleem.mobilegamingstreamer.studio.canvas

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

enum class ArcstreamCanvasOrientation(val ratio: Float) { LANDSCAPE(16f / 9f), PORTRAIT(9f / 16f) }

@Composable
fun ArcstreamOrientationSelector(selected: ArcstreamCanvasOrientation, onSelect: (ArcstreamCanvasOrientation) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ArcstreamCanvasOrientation.entries.forEach { orientation ->
            ArcstreamAction((if (selected == orientation) "✓ " else "") + orientation.name.lowercase(), onClick = { onSelect(orientation) })
        }
    }
}
