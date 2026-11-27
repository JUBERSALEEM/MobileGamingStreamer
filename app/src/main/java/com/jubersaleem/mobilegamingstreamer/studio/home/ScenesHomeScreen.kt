package com.jubersaleem.mobilegamingstreamer.studio.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.*
import com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog

@Composable
fun ArcstreamScenesHomeScreen(scenes: List<ArcstreamSceneCardUi>, actions: SceneHomeActions, onBack: () -> Unit, extraContent: @Composable () -> Unit = {}) {
    var rename by remember { mutableStateOf<ArcstreamSceneCardUi?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    ArcstreamPage("Scenes", onBack) {
        extraContent()
        ArcstreamAction("Create scene", onClick = { pickerOpen = true })
        if (scenes.isEmpty()) Text("No scenes yet. Create your first scene.", color = ArcstreamDesign.muted)
        scenes.forEach { scene ->
            ArcstreamSceneHomeCard(scene, { actions.onOpenEditor(scene.id) }, { actions.onActiveScene(scene.id) }, { actions.onDuplicateScene(scene.id) }, onRename = { rename = scene }, onDelete = { actions.onDeleteScene(scene.id) })
        }
        ArcstreamAction("Import studio", onClick = actions.onImportStudio)
        ArcstreamAction("Export studio", onClick = actions.onExportStudio)
    }
    rename?.let { item -> RenameDialog("Rename scene", item.name, { rename = null }, { actions.onRenameScene(item.id, it); rename = null }) }
    if (pickerOpen) ArcstreamDialog("Create scene", { pickerOpen = false }) {
        ArcstreamAction("Blank scene", onClick = { pickerOpen = false; actions.onCreateScene() })
        com.jubersaleem.mobilegamingstreamer.scene.SceneTemplates.ALL.forEach { template ->
            Text(template.description, color = ArcstreamDesign.muted)
            ArcstreamAction(template.name, onClick = { pickerOpen = false; actions.onCreateSceneFromTemplate(template.id) })
        }
    }

}
