package com.jubersaleem.mobilegamingstreamer.studio

import com.jubersaleem.mobilegamingstreamer.studioPageEntrance
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.jubersaleem.mobilegamingstreamer.drawMgsRootBackground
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
import com.jubersaleem.mobilegamingstreamer.sceneengine.LocalSceneSurfaceSkin
import com.jubersaleem.mobilegamingstreamer.sceneengine.SceneSurfaceSkin
import com.jubersaleem.mobilegamingstreamer.clayMaterial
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
    bottomNavigation: @Composable () -> Unit = {}, returnOnEditorClose: Boolean = false,
    onAudio: () -> Unit = {}, onToggleMode: () -> Unit = {}, onSettings: () -> Unit = {},
    status: String = "LOCAL", onMaterial: ((com.jubersaleem.mobilegamingstreamer.MgsMaterial) -> Unit)? = null) {
    val context = LocalContext.current
    val loaded = remember(context, libraryOverride) { runCatching { libraryOverride ?: ReferenceScenes.library(context) } }
    val library = loaded.getOrNull()
    if (library == null) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.compactSpace)) {
            Text(loaded.exceptionOrNull()?.message ?: "Scene library unavailable")
            TextButton(onClick = onClose) { Text("Back") }
        }
        return
    }
    var editor by remember(library, initialEditorId) { mutableStateOf(initialEditorId?.takeIf { id -> library.scenes.any { it.id == id } }) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedRevision by remember(library) { mutableStateOf<Int?>(null) }
    var addSourceOnOpen by remember { mutableStateOf(false) }
    var pendingScreenLayer by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var templatesOpen by remember { mutableStateOf(false) }
    var deleteSceneId by remember { mutableStateOf<String?>(null) }
    val share = rememberScreenShare()
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) BroadcastSceneHolder.refreshSources() else error = "Camera permission was not granted."
    }
    fun save() = (saveOverride?.invoke() ?: ReferenceScenes.save(context)).also {
        if (it) savedRevision = library.revision else error = "Scene save failed; keep this page open and retry."
    }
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
    val nativeScreenSession = com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.captureSession.value
    val captureOwner = CaptureOwnership.gate.holder()
    val nativeCaptureActive = captureOwner == com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST
    val sharedScreenSession = if (nativeCaptureActive) nativeScreenSession else share.session()
    LaunchedEffect(sharedScreenSession, pendingScreenLayer) {
        val session = sharedScreenSession
        val target = pendingScreenLayer
        if (session.state == com.arcstream.studio.capture.ScreenCapture.State.LIVE && session.width > 0 && target != null) {
            library.adoptDisplayShape(target.first, target.second, session.aspect)
            pendingScreenLayer = null
        }
    }
    fun requestShare(id: String?) {
        // SCREEN layers are independent transforms of one process-wide capture, not capture owners.
        pendingScreenLayer = id?.let { scene.id to it }
        when (CaptureOwnership.gate.holder()) {
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST -> Unit // borrow native read; never request/revoke its consent
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.DESIGNER -> share.request() // idempotent attach
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.DIAGNOSTIC -> error = "Stop the capture diagnostic before sharing a screen."
            null -> share.request()
        }
    }
    fun stopSharedCapture() {
        if (CaptureOwnership.gate.holder() == com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST)
            error = "This shared input belongs to the broadcast. Hide individual scene layers, or use Stop broadcast to end the session."
        else share.stop()
    }
    val hostPalette = com.jubersaleem.mobilegamingstreamer.LocalMgsPalette.current
    val hostBackdropStyle = com.jubersaleem.mobilegamingstreamer.LocalMgsStyle.current
    val hostBackdropBrush = com.jubersaleem.mobilegamingstreamer.rememberStudioBackdropBrush(hostPalette, hostBackdropStyle)
    val sceneSkin: SceneSurfaceSkin = { shape, inset, pressed ->
        Modifier.clayMaterial(hostPalette, shape,
            if (inset) hostPalette.inset else hostPalette.surface,
            relief = if (inset) com.jubersaleem.mobilegamingstreamer.ClayRelief.Concave
                else com.jubersaleem.mobilegamingstreamer.ClayRelief.Convex,
            rank = com.jubersaleem.mobilegamingstreamer.ClayRank.Control,
            state = com.jubersaleem.mobilegamingstreamer.MgsSurfaceState(pressed = pressed))
    }
    CompositionLocalProvider(LocalSceneSurfaceSkin provides sceneSkin) {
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
        Surface(Modifier.fillMaxSize().studioPageEntrance(
            if (editor == null) "SCENES" else "SCENE_EDITOR", animateInitial = true, allowMotion = !broadcastActive).drawBehind {
            drawMgsRootBackground(hostPalette, size, hostBackdropStyle, hostBackdropBrush)
        }, color = Color.Transparent) {
            if (editor != null) Box(Modifier.fillMaxSize().testTag("reference_scene_editor")) { SceneEngineEditor(
                library = library, sceneId = scene.id,
                nativePreview = if (nativeCaptureActive) { { key(scene.id) { NativeProgrammeMonitor(scene, draft = true) } } } else null,
                screenShare = sharedScreenSession,
                onRequestScreenShare = ::requestShare,
                onStopScreenShare = ::stopSharedCapture,
                onRequestCameraPermission = { cameraPermission.launch(Manifest.permission.CAMERA) },
                shareNotificationBlocked = share.notificationsBlocked(),
                onOpenNotificationSettings = share.openNotificationSettings,
                onSave = ::save,
                onClose = { if (returnOnEditorClose) onClose() else editor = null },
                onPersistenceError = { error = "Could not save scene. Original saved library has been retained." },
                onMediaError = { error = it },
                initialAddSource = addSourceOnOpen
            ) } else SceneStudioHome(
                scenes = library.scenes, active = library.active,
                saved = savedRevision == library.revision, broadcastActive = broadcastActive,
                status = status, onClose = { if (save()) onClose() }, onAudio = onAudio,
                onToggleMode = onToggleMode, onSettings = onSettings, onMaterial = onMaterial,
                onCreate = { addSourceOnOpen = false; editor = library.create().id },
                onTemplates = { templatesOpen = true },
                onStretchScreens = { library.stretchScreenLayers(); save() },
                onEdit = { addSourceOnOpen = false; editor = it },
                onAddSource = { addSourceOnOpen = true; editor = library.activeSceneId },
                onSave = { save() },
                onSelect = { id ->
                    library.select(id)
                    if (!broadcastActive) onOrientation(if (library.active.aspect.portrait) "PORTRAIT" else "LANDSCAPE")
                    save()
                },
                onTake = { id -> library.scenes.firstOrNull { it.id == id }?.let {
                    if (!ReferenceScenes.take(it)) error = "This take changes orientation or camera capture. Stop and restart with this scene to apply it safely."
                } },
                onRename = { renameId = it }, onCopy = { library.duplicate(it) },
                onDelete = { deleteSceneId = it }, onShare = { requestShare(null) }, onStopShare = ::stopSharedCapture,
                captureStatus = sharedScreenSession.state.name,
                monitor = { LocalProgrammeMonitor(library.active, broadcastActive || nativeCaptureActive,
                    renameId == null && deleteSceneId == null && !templatesOpen) },
                bottomNavigation = bottomNavigation
            )
        }
        if (templatesOpen) ModalBottomSheet(onDismissRequest = { templatesOpen = false }) {
            com.arcstream.studio.ui.components.TemplateGallerySheet(onApply = { template ->
                val created = library.createFromTemplate(template, library.active.aspect)
                created.sources.filter { it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CHAT || it.kind == com.arcstream.studio.ui.model.SceneSourceKind.ALERT }
                    .forEach { library.renameLayer(created.id, it.id, it.label + " · not connected") }
                templatesOpen = false
                addSourceOnOpen = false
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
}

/** Actual reference compositor output; selection handles are never part of this monitor. */
@Composable
private fun LocalProgrammeMonitor(scene: SceneState, broadcastActive: Boolean, enabled: Boolean) {
    if (broadcastActive && enabled) {
        key(scene.id) { NativeProgrammeMonitor(scene) }
        return
    }
    var monitorWidth by remember { mutableIntStateOf(256) }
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
    frame?.let { bitmap -> androidx.compose.foundation.Image(bitmap = bitmap.asImageBitmap(),
        contentDescription = "Local composed scene",
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .onSizeChanged {
                val fittedWidth = minOf(it.width, (it.height * scene.aspect.ratio).toInt())
                if (fittedWidth > 0) monitorWidth = fittedWidth.coerceAtMost(1080)
            }) }
}

/** Broadcast monitor samples the same native capture; never asks for a second projection or CPU readback. */
@Composable
private fun NativeProgrammeMonitor(scene: SceneState, draft: Boolean = false) {
    val request = remember { java.util.concurrent.atomic.AtomicReference<com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.Request?>() }
    SideEffect { request.get()?.draft?.set(if (draft) scene else null) }
    DisposableEffect(Unit) {
        onDispose { request.getAndSet(null)?.let { com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.detach(it) } }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.aspectRatio(scene.aspect.ratio),
            factory = { context -> android.view.TextureView(context).apply {
                contentDescription = "Local composed scene"
                surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                        val next = com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.Request(texture, scene.id, width, height)
                        next.draft.set(if (draft) scene else null)
                        request.set(next)
                        com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.attach(next)
                    }
                    override fun onSurfaceTextureSizeChanged(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                        request.get()?.size?.set(width to height)
                    }
                    override fun onSurfaceTextureDestroyed(texture: android.graphics.SurfaceTexture): Boolean {
                        request.getAndSet(null)?.let { com.jubersaleem.mobilegamingstreamer.capture.NativeScenePreviewRegistry.detach(it) }
                        return false
                    }
                    override fun onSurfaceTextureUpdated(texture: android.graphics.SurfaceTexture) = Unit
                }
            } }
        )
    }
}
