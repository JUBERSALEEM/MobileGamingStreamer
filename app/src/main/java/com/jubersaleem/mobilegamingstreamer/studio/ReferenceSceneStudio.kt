package com.jubersaleem.mobilegamingstreamer.studio

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import com.arcstream.studio.capture.CameraCaptureProvider
import com.arcstream.studio.capture.rememberScreenShare
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.ui.model.SceneState
import com.arcstream.studio.ui.theme.ArcStreamTheme
import com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership
import com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer
import com.jubersaleem.mobilegamingstreamer.sceneengine.SceneEngineEditor
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import androidx.lifecycle.repeatOnLifecycle

/** Replacement scene route. Never translates gestures into the retired legacy scene model. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReferenceSceneStudio(broadcastActive: Boolean, onClose: () -> Unit, onOrientation: (String) -> Unit,
    libraryOverride: com.arcstream.studio.ui.model.SceneStudioState? = null,
    saveOverride: (() -> Boolean)? = null, initialEditorId: String? = null,
    bottomNavigation: @Composable () -> Unit = {}, returnOnEditorClose: Boolean = false) {
    val context = LocalContext.current
    val loaded = remember(context, libraryOverride) { runCatching { libraryOverride ?: ReferenceScenes.library(context) } }
    val library = loaded.getOrNull()
    if (library == null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp)) {
            Text(loaded.exceptionOrNull()?.message ?: "Scene library unavailable")
            TextButton(onClick = onClose) { Text("Back") }
        }
        return
    }
    var editor by remember(library, initialEditorId) { mutableStateOf(initialEditorId?.takeIf { id -> library.scenes.any { it.id == id } }) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingScreenLayer by remember { mutableStateOf<String?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var templatesOpen by remember { mutableStateOf(false) }
    var deleteSceneId by remember { mutableStateOf<String?>(null) }
    val share = rememberScreenShare()
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) BroadcastSceneHolder.refreshSources() else error = "Camera permission was not granted."
    }
    fun save() = (saveOverride?.invoke() ?: ReferenceScenes.save(context)).also { if (!it) error = "Scene save failed; keep this page open and retry." }
    BackHandler { if (editor != null) { if (save()) { if (returnOnEditorClose) onClose() else editor = null } } else onClose() }
    val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    DisposableEffect(lifecycle) {
        BroadcastSceneHolder.install(context)
        ReferenceScenes.editorAttached = true
        fun syncCamera() {
            CameraCaptureProvider.setUiVisible(lifecycle?.currentState?.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) == true)
            BroadcastSceneHolder.refreshSources()
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ -> syncCamera() }
        lifecycle?.addObserver(observer)
        syncCamera()
        onDispose {
            lifecycle?.removeObserver(observer)
            saveOverride?.invoke() ?: ReferenceScenes.save(context)
            ReferenceScenes.editorAttached = false
            CameraCaptureProvider.setUiVisible(false)
            if (BroadcastSceneHolder.programme == null) {
                BroadcastSceneHolder.scene = SceneState("idle", "Idle")
                BroadcastSceneHolder.release()
            }
        }
    }
    LaunchedEffect(library.revision, library.activeSceneId) { delay(400); save() }
    val scene = library.scenes.firstOrNull { it.id == editor } ?: library.active
    SideEffect { BroadcastSceneHolder.scene = scene }
    LaunchedEffect(library.active.aspect, broadcastActive) {
        if (!broadcastActive) onOrientation(if (library.active.aspect.portrait) "PORTRAIT" else "LANDSCAPE")
    }
    LaunchedEffect(share.session().state, share.session().width, pendingScreenLayer) {
        val session = share.session()
        val target = pendingScreenLayer
        if (session.state == com.arcstream.studio.capture.ScreenCapture.State.LIVE && session.width > 0 && target != null) {
            library.adoptDisplayShape(scene.id, target, session.aspect)
            pendingScreenLayer = null
        }
    }
    fun requestShare(id: String?) {
        if (broadcastActive || CaptureOwnership.gate.holder() != null) error = "Stop the current capture before requesting a local screen share."
        else { pendingScreenLayer = id; share.request() }
    }
    val hostPalette = com.jubersaleem.mobilegamingstreamer.LocalMgsPalette.current
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(
        background = hostPalette.background, onBackground = hostPalette.text,
        surface = hostPalette.surface, onSurface = hostPalette.text,
        surfaceVariant = hostPalette.inset, onSurfaceVariant = hostPalette.muted,
        primary = hostPalette.primary, onPrimary = hostPalette.onPrimary,
        secondaryContainer = hostPalette.primarySoft, onSecondaryContainer = hostPalette.primaryInk,
        surfaceContainerLow = hostPalette.surface, surfaceContainer = hostPalette.surface,
        surfaceContainerHigh = hostPalette.elevated)) {
    ArcStreamTheme(color = hostPalette.surface, accent = hostPalette.primary,
        engineStyle = if (hostPalette.material == com.jubersaleem.mobilegamingstreamer.MgsMaterial.NEUMORPHISM)
            com.arcstream.studio.ui.theme.SurfaceEngineStyle.NEUMORPHISM
        else com.arcstream.studio.ui.theme.SurfaceEngineStyle.CLAYMORPHISM) {
        Surface(Modifier.fillMaxSize(), color = hostPalette.background) {
            if (editor != null) Box(Modifier.fillMaxSize().testTag("reference_scene_editor")) { SceneEngineEditor(
                library = library, sceneId = scene.id,
                screenShare = share.session(),
                onRequestScreenShare = ::requestShare,
                onStopScreenShare = { if (broadcastActive) error = "Broadcast owns this screen capture. Use the stream's stop or reconnect controls." else share.stop() },
                onRequestCameraPermission = { cameraPermission.launch(Manifest.permission.CAMERA) },
                shareNotificationBlocked = share.notificationsBlocked(),
                onOpenNotificationSettings = share.openNotificationSettings,
                onSave = ::save,
                onClose = { if (returnOnEditorClose) onClose() else editor = null },
                onPersistenceError = { error = "Could not save scene. Original saved library has been retained." },
                onMediaError = { error = it }
            ) } else Column(Modifier.fillMaxSize().testTag("reference_scenes_home")) {
                LazyVerticalGrid(columns = GridCells.Adaptive(180.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth().statusBarsPadding().testTag("reference_scene_list"),
                    contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item(key = "studio_controls", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Scene studio", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { if (save()) onClose() }) { Text("Close") }
                }
                Text(if (broadcastActive) "ON AIR · select a scene, then Take to programme. Edits remain draft."
                    else "LOCAL DESIGN · no stream is published from this page.")
                Text("Previous scene data is retained separately for recovery; this studio uses the reference scene format.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Screen input: ${share.session().state}", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Button(onClick = { editor = library.create().id }) { Text("New scene") }
                    TextButton(onClick = { templatesOpen = true }) { Text("Templates") }
                    TextButton(enabled = !broadcastActive, onClick = { if (CaptureOwnership.gate.holder() == null) share.request() else error = "Another capture is active." }) { Text("Share screen") }
                    TextButton(enabled = !broadcastActive, onClick = share.stop) { Text("Stop share") }
                }
                LocalProgrammeMonitor(scene, broadcastActive, renameId == null && deleteSceneId == null && !templatesOpen)
                }
                }
                    items(library.scenes, key = { it.id }) { entry ->
                        com.jubersaleem.mobilegamingstreamer.ClaySurface(Modifier.fillMaxWidth().testTag("reference_scene_card_${entry.id}")) {
                            Column(Modifier.padding(12.dp)) {
                                SceneTilePreview(entry)
                                Text(entry.name + if (entry.id == library.activeSceneId) " · selected" else "", style = MaterialTheme.typography.titleSmall)
                                Text(entry.aspect.label + " · " + entry.summary, style = MaterialTheme.typography.bodySmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { editor = entry.id }) { Text("Edit") }
                                    TextButton(onClick = {
                                        library.select(entry.id)
                                        if (!broadcastActive) onOrientation(entry.aspect.name.let { if (it == "VERTICAL") "PORTRAIT" else "LANDSCAPE" })
                                        save()
                                    }) { Text("Select") }
                                    if (broadcastActive) TextButton(onClick = { if (!ReferenceScenes.take(entry)) error = "This take changes the broadcast canvas orientation or enables a new camera capture. Stop and restart with this scene selected to apply it safely." }) { Text("Take") }
                                    TextButton(onClick = { renameId = entry.id }) { Text("Rename") }
                                    TextButton(onClick = { library.duplicate(entry.id) }) { Text("Copy") }
                                    TextButton(enabled = library.scenes.size > 1, onClick = { deleteSceneId = entry.id }) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
                bottomNavigation()
            }
        }
        if (templatesOpen) ModalBottomSheet(onDismissRequest = { templatesOpen = false }) {
            com.arcstream.studio.ui.components.TemplateGallerySheet(onApply = { template ->
                val created = library.createFromTemplate(template, library.active.aspect)
                created.sources.filter { it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CHAT || it.kind == com.arcstream.studio.ui.model.SceneSourceKind.ALERT }
                    .forEach { library.renameLayer(created.id, it.id, it.label + " · not connected") }
                templatesOpen = false
                editor = created.id
            }, onClose = { templatesOpen = false })
        }
        deleteSceneId?.let { id -> AlertDialog(onDismissRequest = { deleteSceneId = null },
            title = { Text("Delete this scene?") }, text = { Text("This cannot be undone. The current on-air snapshot is not changed.") },
            confirmButton = { TextButton(onClick = { library.delete(id); deleteSceneId = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteSceneId = null }) { Text("Cancel") } }) }
        renameId?.let { id ->
            library.scenes.firstOrNull { it.id == id }?.let { target ->
                com.jubersaleem.mobilegamingstreamer.studio.components.RenameDialog(
                    title = "Rename scene", currentName = target.name,
                    onDismiss = { renameId = null },
                    onConfirm = { name -> library.rename(id, name); renameId = null })
            }
        }
        error?.let { message -> AlertDialog(onDismissRequest = { error = null },
            title = { Text("Scene studio") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }) }
    }
    }
}

/** Actual reference compositor output; selection handles are never part of this monitor. */
@Composable
private fun LocalProgrammeMonitor(scene: SceneState, broadcastActive: Boolean, enabled: Boolean) {
    var monitorWidth by remember { mutableIntStateOf(720) }
    var frame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val lifecycle = (LocalContext.current as? androidx.lifecycle.LifecycleOwner)?.lifecycle
    LaunchedEffect(scene, lifecycle, broadcastActive, enabled, monitorWidth) {
        if (!enabled) return@LaunchedEffect
        frame = null
        val owner = lifecycle ?: return@LaunchedEffect
        // A headless compositor belongs off the UI thread. Lifecycle suspension avoids
        // background polling, and real worker time cannot race a UI test's virtual clock.
        owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            withContext(Dispatchers.Default) {
                val renderer = ProgrammeRenderer()
                try {
                    while (isActive) {
                        val renderScene = if (broadcastActive) ReferenceScenes.programme(scene.id) else scene
                        val aspect = renderScene.aspect
                        val width = monitorWidth.coerceIn(2, 1080)
                        val height = (width / aspect.ratio).toInt().coerceAtLeast(2)
                        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
                        val renderedAt = android.os.SystemClock.elapsedRealtimeNanos()
                        renderer.draw(android.graphics.Canvas(bitmap), width, height, renderScene,
                            if (broadcastActive) ReferenceScenes.transition(scene.id) else null)
                        withContext(Dispatchers.Main.immediate) { frame = bitmap }
                        val moving = renderScene.sources.any { it.visible && it.kind in listOf(
                            com.arcstream.studio.ui.model.SceneSourceKind.VIDEO,
                            com.arcstream.studio.ui.model.SceneSourceKind.SCREEN,
                            com.arcstream.studio.ui.model.SceneSourceKind.CAMERA) }
                        val periodNs = if (moving) 1_000_000_000L / 60 else 250_000_000L
                        val remaining = periodNs - (android.os.SystemClock.elapsedRealtimeNanos() - renderedAt)
                        if (remaining > 0L) delay((remaining / 1_000_000L).coerceAtLeast(1L))
                    }
                } finally { renderer.release() }
            }
        }
    }
    Text(if (broadcastActive) "PROGRAMME COMPOSITION · NOT RECEIVER PLAYBACK" else "LOCAL DRAFT OUTPUT · NOT BROADCASTING", style = MaterialTheme.typography.labelSmall)
    frame?.let { bitmap -> androidx.compose.foundation.Image(bitmap = bitmap.asImageBitmap(),
        contentDescription = "Local composed scene",
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().height(220.dp)
            .onSizeChanged {
                val fittedWidth = minOf(it.width, (it.height * scene.aspect.ratio).toInt())
                if (fittedWidth > 0) monitorWidth = fittedWidth.coerceAtMost(1080)
            }) }
}

/** A real composition thumbnail, not a fabricated template image. Only visible lazy-grid cells render. */
@Composable
private fun SceneTilePreview(scene: SceneState) {
    var bitmap by remember(scene.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(scene) {
        bitmap = withContext(Dispatchers.Default) {
            val renderer = ProgrammeRenderer()
            try {
                val width = if (scene.aspect.portrait) 90 else 160
                val height = if (scene.aspect.portrait) 160 else 90
                android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888).also {
                    renderer.draw(android.graphics.Canvas(it), width, height, scene)
                }
            } finally { renderer.release() }
        }
    }
    bitmap?.let {
        androidx.compose.foundation.Image(it.asImageBitmap(), contentDescription = "Scene thumbnail: ${scene.name}",
            modifier = Modifier.fillMaxWidth().height(112.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    }
}
