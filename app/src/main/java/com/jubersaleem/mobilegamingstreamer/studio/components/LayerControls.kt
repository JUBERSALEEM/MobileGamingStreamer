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

internal const val SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX = 640
internal const val SCENE_LAYER_MAX_MARGIN_UI_PX = com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy.MARGIN_MAX_PX
internal const val SCENE_LAYER_MIN_MAX_WIDTH_UI_PX = com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy.MAX_WIDTH_MIN_PX
internal const val SCENE_LAYER_MAX_MAX_WIDTH_UI_PX = com.jubersaleem.mobilegamingstreamer.scene.InspectorPolicy.MAX_WIDTH_MAX_PX
