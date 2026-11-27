package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*

@Composable
fun ArcstreamScenesHomeScreen(scenes: List<ArcstreamSceneCardUi>, actions: SceneHomeActions, onBack: () -> Unit) {
    ArcstreamPage("Scenes", onBack) {
        ArcstreamAction("Create scene", onClick = actions.onCreateScene)
        if (scenes.isEmpty()) Text("No scenes yet. Create your first scene.", color = ArcstreamDesign.muted)
        scenes.forEach { scene ->
            ArcstreamSceneHomeCard(scene, { actions.onOpenEditor(scene.id) }, { actions.onActiveScene(scene.id) }, { actions.onDuplicateScene(scene.id) })
        }
        ArcstreamAction("Import studio", onClick = actions.onImportStudio)
        ArcstreamAction("Export studio", onClick = actions.onExportStudio)
    }
}
