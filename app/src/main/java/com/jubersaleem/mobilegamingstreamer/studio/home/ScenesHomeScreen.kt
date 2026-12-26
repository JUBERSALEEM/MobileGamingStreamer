package com.jubersaleem.mobilegamingstreamer.studio.home

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayAccent
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonRow
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayPageHeader
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.SceneCollectionCodec
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.studio.chat.ChatStatusPanel
import com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog
import com.jubersaleem.mobilegamingstreamer.studio.components.SceneErrorBanner
import com.jubersaleem.mobilegamingstreamer.studio.components.StudioEmptyState

/**
 * R2 Scenes Home: the first destination of Scene Studio. Header,
 * error banner, collections, create, and one card per scene —
 * nothing else. Cards show BAKED scenes (effective source content
 * in titles and thumbnails); every callback still targets the real
 * scene id, so edits hit the raw model exactly as before.
 */
@Composable
fun ScenesHomeScreen(
    scenes: List<StreamScene>,
    activeSceneId: String?,
    sceneSources: List<StreamSceneSource>,
    sceneCollections: List<StreamSceneCollection>,
    activeCollectionId: String,
    sceneError: String?,
    onDismissSceneError: () -> Unit,
    actions: SceneHomeActions
) {
    val p = LocalMgsPalette.current
    val baked = remember(scenes, sceneSources) {
        scenes.associate { it.id to SceneSourceRegistry.resolveScene(it, sceneSources) }
    }
    val viewingCustomCollection = activeCollectionId != ALL_SCENES_COLLECTION_ID
    val visibleScenes = SceneCollectionCodec.scenesInCollection(
        activeCollectionId, scenes, sceneCollections
    )
    var renameTargetId by remember { mutableStateOf<String?>(null) }
    // K7 single create path: both entries open the template
    // picker (blank lives inside it as the first row).
    var pickerOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.testTag("scenes_home"),
        verticalArrangement = Arrangement.spacedBy(14.compactSpace)
    ) {
        ClayPageHeader(
            eyebrow = "Scene Studio",
            title = "Scenes",
            subtitle = "Pick a scene to edit. The active scene goes live when you tap GO LIVE.",
            accent = ClayAccent.Secondary
        )
        SceneErrorBanner(sceneError = sceneError, onDismiss = onDismissSceneError)
        CollectionSelector(
            scenes = scenes,
            sceneCollections = sceneCollections,
            activeCollectionId = activeCollectionId,
            onSelectCollection = actions.onSelectCollection,
            onCreateCollection = actions.onCreateCollection,
            onDeleteCollection = actions.onDeleteCollection,
            onRenameCollection = actions.onRenameCollection
        )
        ClayButton(
            label = "CREATE NEW SCENE",
            onClick = { pickerOpen = true },
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.Add
        )
        ClayButtonRow {
            ClayButton(
                label = "EXPORT",
                onClick = actions.onExportStudio,
                style = ClayButtonStyle.Raised,
                modifier = Modifier.weight(1f)
            )
            ClayButton(
                label = "IMPORT",
                onClick = actions.onImportStudio,
                style = ClayButtonStyle.Raised,
                modifier = Modifier.weight(1f)
            )
        }
        if (viewingCustomCollection && visibleScenes.isEmpty()) {
            Text(
                text = "This collection is empty. Add scenes below — they stay in All Scenes too.",
                color = p.muted,
                fontSize = 12.compactSp,
                lineHeight = 18.compactLineSp
            )
        }
        if (visibleScenes.isEmpty() && !viewingCustomCollection) {
            StudioEmptyState(
                title = "No scenes yet",
                subtitle = "Create your first scene to start composing overlays.",
                actionLabel = "CREATE SCENE",
                onAction = { pickerOpen = true }
            )
        } else {
            visibleScenes.forEach { scene ->
                SceneHomeCard(
                    scene = baked[scene.id] ?: scene,
                    isActive = scene.id == activeSceneId,
                    onOpen = { actions.onOpenEditor(scene.id) },
                    onSetActive = { actions.onActiveScene(scene.id) },
                    onRename = { renameTargetId = scene.id },
                    onDuplicate = { actions.onDuplicateScene(scene.id) },
                    onDelete = { actions.onDeleteScene(scene.id) },
                    onRemoveFromCollection = if (viewingCustomCollection) {
                        { actions.onRemoveSceneFromActiveCollection(scene.id) }
                    } else null
                )
            }
        }
        if (viewingCustomCollection) {
            CollectionMemberPicker(
                scenes = scenes,
                sceneCollections = sceneCollections,
                activeCollectionId = activeCollectionId,
                onAddScene = actions.onAddSceneToActiveCollection
            )
        }
        val renameTarget = renameTargetId?.let { id -> scenes.firstOrNull { it.id == id } }
        if (renameTarget != null) {
            RenameDialog(
                title = "Rename scene",
                currentName = renameTarget.name,
                onDismiss = { renameTargetId = null },
                onConfirm = {
                    actions.onRenameScene(renameTarget.id, it)
                    renameTargetId = null
                }
            )
        }
        if (pickerOpen) {
            TemplatePickerSheet(
                onPickBlank = {
                    pickerOpen = false
                    actions.onCreateScene()
                },
                onPickTemplate = {
                    pickerOpen = false
                    actions.onCreateSceneFromTemplate(it)
                },
                onDismiss = { pickerOpen = false }
            )
        }
        ChatStatusPanel()
    }
}
