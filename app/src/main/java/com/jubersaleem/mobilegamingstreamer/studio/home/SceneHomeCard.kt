package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

data class ArcstreamSceneCardUi(val id: String, val name: String, val layerCount: Int, val active: Boolean, val scene: com.jubersaleem.mobilegamingstreamer.scene.StreamScene? = null)

@Composable
fun ArcstreamSceneHomeCard(scene: ArcstreamSceneCardUi, onOpen: () -> Unit, onActivate: () -> Unit, onDuplicate: () -> Unit, onRename: () -> Unit = {}, onDelete: () -> Unit = {}) {
    ArcstreamCard {
        scene.scene?.let { com.jubersaleem.mobilegamingstreamer.studio.canvas.ArcstreamSceneOverlayPreview(it, 0L) {} }
        Text(scene.name, color = ArcstreamDesign.text)
        Text("${scene.layerCount} layers · ${scene.scene?.layers?.count { it.enabled } ?: 0} visible" + if (scene.active) " • Active" else "", color = ArcstreamDesign.muted)
        ArcstreamAction("Open editor", onClick = onOpen)
        ArcstreamActionGroup {
            ArcstreamAction("Set active", enabled = !scene.active, onClick = onActivate)
            ArcstreamAction("Duplicate", onClick = onDuplicate)
            ArcstreamAction("Rename", onClick = onRename)
            ArcstreamAction("Delete", onClick = onDelete)
        }
    }
}
