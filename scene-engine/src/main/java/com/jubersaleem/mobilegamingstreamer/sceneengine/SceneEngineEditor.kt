package com.jubersaleem.mobilegamingstreamer.sceneengine

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.arcstream.studio.capture.ScreenCapture
import com.arcstream.studio.ui.components.MediaRequest
import com.arcstream.studio.ui.components.SceneBackgroundSheet
import com.arcstream.studio.ui.components.SceneEditorScreen
import com.arcstream.studio.ui.components.SceneSourcePickerSheet
import com.arcstream.studio.ui.components.SceneZonePickerSheet
import com.arcstream.studio.ui.components.SourceCropSheet
import com.arcstream.studio.ui.components.rememberMediaForFraming
import com.arcstream.studio.ui.components.rememberMediaPicker
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneStudioState
import com.arcstream.studio.ui.model.SceneZone
import com.arcstream.studio.ui.model.effectiveAspect

/**
 * MGS entry boundary for the unmodified upstream editor. The caller owns library
 * persistence, programme/take state, theme and capture arbitration. No second
 * scene authority, capture service or publisher is started by this host.
 *
 * Not connected to the app route until capture + programme adapters are ready.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneEngineEditor(
    library: SceneStudioState,
    sceneId: String,
    screenShare: ScreenCapture.Session,
    onRequestScreenShare: (layerId: String?) -> Unit,
    onStopScreenShare: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    shareNotificationBlocked: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onSave: () -> Boolean,
    onClose: () -> Unit,
    onPersistenceError: () -> Unit,
    onMediaError: (String) -> Unit,
    initialAddSource: Boolean = false,
    nativePreview: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val scene = library.scenes.firstOrNull { it.id == sceneId }
    if (scene == null) {
        Text("This scene is no longer available.")
        return
    }
    var selection by remember(sceneId) { mutableStateOf<String?>(null) }
    var sheet by remember(sceneId) { mutableStateOf<String?>(if (initialAddSource) "source" else null) }
    var pendingKind by remember(sceneId) { mutableStateOf<SceneSourceKind?>(null) }
    var pendingMediaId by remember(sceneId) { mutableStateOf<String?>(null) }
    var backgroundMedia by remember(sceneId) { mutableStateOf(false) }
    var savedPulse by remember(sceneId) { mutableIntStateOf(0) }
    var confirmRemove by remember(sceneId) { mutableStateOf<SceneLayer?>(null) }
    var confirmClear by remember(sceneId) { mutableStateOf(false) }
    val pickMedia = rememberMediaPicker(
        onPicked = { uri, aspect, _ ->
            // Keep the system-selected URI readable across process death, without copying a
            // potentially multi-gigabyte clip on the UI thread or requesting broad storage access.
            val retained = runCatching {
                context.contentResolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!retained) {
                onMediaError("Could not retain access to this media. Select it through a provider that supports persistent read access.")
            } else if (backgroundMedia) library.editBackground(sceneId) { it.copy(imageUri = uri) }
            else if (retained) pendingMediaId?.let { library.setMedia(sceneId, it, uri, aspect) }
            pendingMediaId = null
            backgroundMedia = false
        },
        onCancelled = { pendingMediaId = null; backgroundMedia = false }
    )
    fun add(kind: SceneSourceKind, zone: SceneZone?) {
        // These upstream kinds are labelled cards, not connected chat/alert integrations.
        val label = when (kind) {
            SceneSourceKind.CHAT -> "Chat label · not connected"
            SceneSourceKind.ALERT -> "Alert label · not connected"
            else -> kind.label
        }
        val layer = library.addLayer(sceneId, kind, label = label, zone = zone) ?: return
        selection = layer.id
        sheet = null
        pendingKind = null
        when (kind) {
            SceneSourceKind.IMAGE, SceneSourceKind.VIDEO -> {
                pendingMediaId = layer.id
                backgroundMedia = false
                pickMedia(if (kind == SceneSourceKind.VIDEO) MediaRequest.VIDEO else MediaRequest.IMAGE)
            }
            SceneSourceKind.SCREEN -> onRequestScreenShare(layer.id)
            SceneSourceKind.CAMERA -> onRequestCameraPermission()
            else -> Unit
        }
    }
    fun save(): Boolean {
        val saved = onSave()
        if (saved) savedPulse++ else onPersistenceError()
        return saved
    }

    SceneEditorScreen(
        sceneName = scene.name,
        aspect = scene.aspect,
        sources = scene.sources,
        selectedId = selection,
        onSelect = { selection = it },
        onMove = { id, x, y -> library.moveLayer(sceneId, id, x, y) },
        onResize = { id, x, y, w, h -> library.resizeLayer(sceneId, id, x, y, w, h) },
        onRotate = { id, degrees -> library.rotateLayer(sceneId, id, degrees) },
        onOpenAddChain = { sheet = "source" },
        onToggleLoop = { library.toggleLoop(sceneId, it) },
        onFillFrame = { library.fillFrame(sceneId, it) },
        onFillWidth = { library.fillWidth(sceneId, it) },
        onFitNative = { library.fitNative(sceneId, it, scene.aspect) },
        onCentre = { library.centre(sceneId, it) },
        onRemoveLayer = { id -> confirmRemove = scene.sources.firstOrNull { it.id == id } },
        onToggleLock = { id -> scene.layer(id)?.let { library.setLocked(sceneId, id, !it.locked) } },
        onToggleVisible = { id -> scene.layer(id)?.let { library.setVisible(sceneId, id, !it.visible) } },
        onRaiseLayer = { library.raiseLayer(sceneId, it) },
        onLowerLayer = { library.lowerLayer(sceneId, it) },
        onDuplicateLayer = { selection = library.duplicateLayer(sceneId, it)?.id ?: selection },
        onBringToFront = { library.bringToFront(sceneId, it) },
        onSendToBack = { library.sendToBack(sceneId, it) },
        onPickMedia = { kind ->
            pendingMediaId = scene.sources.firstOrNull { it.id == selection && it.kind == kind }?.id
            if (pendingMediaId != null) {
                backgroundMedia = false
                pickMedia(if (kind == SceneSourceKind.VIDEO) MediaRequest.VIDEO else MediaRequest.IMAGE)
            }
        },
        nativePreview = nativePreview,
        screenShare = screenShare,
        onRequestScreenShare = { onRequestScreenShare(selection) },
        onStopScreenShare = onStopScreenShare,
        shareNotificationBlocked = shareNotificationBlocked,
        onOpenNotificationSettings = onOpenNotificationSettings,
        onSetFit = { id, fit -> library.setFit(sceneId, id, fit) },
        onSetCameraFacing = { _, facing -> scene.sources.filter { it.kind == SceneSourceKind.CAMERA }
            .forEach { library.setCameraFacing(sceneId, it.id, facing) } },
        onSetCameraZoom = { _, zoom -> scene.sources.filter { it.kind == SceneSourceKind.CAMERA }
            .forEach { library.setCameraZoom(sceneId, it.id, zoom) } },
        onRequestCameraPermission = onRequestCameraPermission,
        onRenameLayer = { id, name -> library.renameLayer(sceneId, id, name) },
        onOpenFraming = { selection = it; sheet = "crop" },
        onSetPosition = { id, x, y -> library.setLayerPosition(sceneId, id, x, y) },
        onSetSize = { id, w, h -> library.setLayerSize(sceneId, id, w, h) },
        onResetFraming = { library.resetFraming(sceneId, it) },
        onMatchFraming = { library.matchFramingToCanvas(sceneId, it) },
        onFitToThird = { id, zone -> library.fitToThird(sceneId, id, zone) },
        onClearCanvas = { confirmClear = true },
        onAspectChange = { library.setAspect(sceneId, it) },
        transition = scene.transition,
        onSetTransition = { library.setTransition(sceneId, it) },
        background = scene.background,
        onOpenBackground = { sheet = "background" },
        onClose = { if (save()) onClose() },
        onSave = { save() },
        savedPulse = savedPulse
    )
    if (sheet != null) ModalBottomSheet(onDismissRequest = { sheet = null; pendingKind = null }) {
        when (sheet) {
            "source" -> SceneSourcePickerSheet(onPick = { kind ->
                if (scene.aspect.portrait) { pendingKind = kind; sheet = "zone" } else add(kind, null)
            }, onClose = { sheet = null })
            "zone" -> pendingKind?.let { kind -> SceneZonePickerSheet(
                label = kind.label, current = library.freeBand(scene),
                onPick = { add(kind, it) }, onKeep = { sheet = "source"; pendingKind = null }) }
            "background" -> SceneBackgroundSheet(
                background = scene.background,
                onChange = { library.editBackground(sceneId, it) },
                onPickImage = { backgroundMedia = true; pendingMediaId = null; pickMedia(MediaRequest.IMAGE) },
                onOpenScreenShare = { onRequestScreenShare(null) },
                hasScreenShare = screenShare.state == ScreenCapture.State.LIVE
            )
            "crop" -> scene.layer(selection.orEmpty())?.let { layer ->
                SourceCropSheet(
                    layerTitle = layer.label,
                    bitmap = rememberMediaForFraming(layer),
                    sourceAspect = layer.effectiveAspect,
                    boxAspect = (layer.w * scene.aspect.ratio / layer.h.coerceAtLeast(0.001f)),
                    initial = layer.framing,
                    onConfirm = { library.setFraming(sceneId, layer.id, it); sheet = null },
                    onCancel = { sheet = null }
                )
            }
        }
    }
    if (confirmRemove != null || confirmClear) AlertDialog(
        onDismissRequest = { confirmRemove = null; confirmClear = false },
        title = { Text(if (confirmClear) "Clear this scene?" else "Remove this source?") },
        text = { Text("This cannot be undone.") },
        confirmButton = { TextButton(onClick = {
            if (confirmClear) { library.clear(sceneId); selection = null }
            else confirmRemove?.let { library.removeLayer(sceneId, it.id); if (selection == it.id) selection = null }
            confirmRemove = null; confirmClear = false
        }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirmRemove = null; confirmClear = false }) { Text("Cancel") } }
    )
}
