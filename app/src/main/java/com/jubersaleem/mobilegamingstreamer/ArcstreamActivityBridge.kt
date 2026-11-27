package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.NeuSettingsPresenter
import com.jubersaleem.mobilegamingstreamer.product.ArcstreamDestinationEditor
import com.jubersaleem.mobilegamingstreamer.scene.*
import com.jubersaleem.mobilegamingstreamer.studio.accounts.*
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.studio.home.*
import com.jubersaleem.mobilegamingstreamer.studio.layers.*
import com.jubersaleem.mobilegamingstreamer.studio.components.*
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import com.jubersaleem.mobilegamingstreamer.chat.*

/** Adapts preserved Activity contracts to the newly written presentation. */
@Composable
fun StudioShell(state: StudioUiState, actions: StudioActions, editorState: SceneEditorState) {
    val context = LocalContext.current
    val manager = remember(context) { ChatManagerHolder.get(context) }
    LaunchedEffect(manager) { manager.startAll() }
    var deletingDestination by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var renameId by remember { mutableStateOf<String?>(null) }
    val selected = ArcstreamRoute.entries.firstOrNull { it.name == state.page } ?: ArcstreamRoute.SETTINGS
    val destinationModels = state.outputDestinations.map { row ->
        val youtube = row.id == CustomDestinationPolicy.YOUTUBE_ID
        ArcstreamDestinationUi(row.id, row.initial, if (youtube) Color(0xFFE11D48) else ArcstreamDesign.sky,
            row.name, row.detail, row.chip, row.enabled, row.selectable, youtube && !row.selectable)
    }
    fun navigate(route: String) {
        actions.onPageChange(when (route) {
            "Advanced" -> SettingsRoutes.ADVANCED
            "Diagnostics" -> SettingsRoutes.DIAGNOSTICS
            "About" -> "ABOUT"
            "Privacy" -> "PRIVACY"
            "Terms" -> "TERMS"
            else -> route.uppercase()
        })
    }
    val settingsActions = ArcstreamSettingsActions(
        back = { actions.onPageChange("STREAM") }, addDestination = { adding = true },
        signInYouTube = actions.onYouTubeSignIn, configureDestination = { editing = it },
        toggleDestination = { id, enabled ->
            if (id == CustomDestinationPolicy.YOUTUBE_ID) actions.onToggleYouTubeSelection(enabled)
            else actions.onToggleCustomDestination(id, enabled)
        }, navigate = ::navigate
    )
    ArcstreamAppShell(selected, { actions.onPageChange(it.name) }, notification = {}, stream = {
        ArcstreamPage("ARCSTREAM", { actions.onPageChange("SETTINGS") }) {
            ArcstreamStreamControlCentre(ArcstreamBroadcastUi(state.status, state.broadcastActive, state.broadcastStarting, state.canGoLive), actions.onGoLive, actions.onStopLive)
            ArcstreamActionGroup {
                ArcstreamAction("Output & stream settings", onClick = { navigate("Advanced") })
                ArcstreamAction("Broadcast details", onClick = { navigate("BROADCAST_MANAGER") })
                ArcstreamAction("Audio mixer", onClick = { navigate("AUDIO") })
                ArcstreamAction("Scenes & overlays", onClick = { navigate("SCENES") })
            }
            if (!state.notificationsAllowed) ArcstreamAction("Allow notifications", onClick = actions.onAllowNotifications)
            directPhaseLine(state.directPhase, state.directPhaseDetail)?.let { Text(it, color = ArcstreamDesign.text) }
            Text("Scene: ${state.activeSceneName ?: "None"} · ${state.sceneStatusLine}", color = ArcstreamDesign.text)
            ArcstreamCaptureGuidance()
            ArcstreamCaptureRecovery(state.streamQuality.surfaceHint, actions.onReconnectCapture)
            if (state.broadcastActive) ArcstreamTelemetry(state.streamQuality)
            state.goLiveBlockReason?.let { Text(it, color = ArcstreamDesign.muted) }
            Text("${state.liveBitrate / 1000} kbps", color = ArcstreamDesign.muted)
            ArcstreamField("Broadcast title", state.broadcastMetadata.title, { actions.onMetadataChange(state.broadcastMetadata.copy(title = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TITLE))) })
            ArcstreamCard {
                Text("Streaming mode", color = ArcstreamDesign.text)
                com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.entries.forEach { mode ->
                    ArcstreamAction((if (mode == state.streamingMode) "✓ " else "") + mode.name.replace('_', ' '), onClick = { actions.onSelectStreamingMode(mode) })
                }
            }
            ArcstreamCard {
                Text("Stream destinations", color = ArcstreamDesign.text)
                destinationModels.forEach { row ->
                    Text(row.name + " • " + row.status, color = ArcstreamDesign.text)
                    ArcstreamSwitch(row.selected, row.configured, row.name) { settingsActions.toggleDestination(row.id, !row.selected) }
                }
                state.customDestinations.forEach { destination -> ArcstreamAction("Delete ${destination.name}", onClick = { deletingDestination = destination.id }) }
                ArcstreamAction("Manage destinations", onClick = { navigate("Settings") })
            }
            state.outputDestinations.forEach { output ->
                Text("${output.name}: ${output.profile.label()} · ${output.profile.dimensions().first} × ${output.profile.dimensions().second}", color = ArcstreamDesign.text)
                ArcstreamDisclosure("Edit ${output.name} output profile") { ArcstreamProfileEditor(output, actions.onSaveDestinationProfile, state.streamQuality.profileSupport) }
            }
            ArcstreamAction(if (state.floatingControlsAvailable) "Show floating controls" else "Enable floating controls", onClick = actions.onEnableFloatingControls)
            ArcstreamAction(if (state.captureActive) "Stop capture test" else "Start capture test", enabled = !state.broadcastActive, onClick = { if (state.captureActive) actions.onStopCaptureTest() else actions.onStartCaptureTest() })
        }
    }, scenes = {
        val route = state.sceneRoute
        val scene = (route as? SceneStudioRoute.Editor)?.sceneId?.let { id -> state.scenes.firstOrNull { it.id == id } }
        if (scene == null) {
            ArcstreamScenesHomeScreen(state.scenes.filter { scene -> state.activeCollectionId == ALL_SCENES_COLLECTION_ID || state.sceneCollections.firstOrNull { it.id == state.activeCollectionId }?.sceneIds?.contains(scene.id) == true }.map { ArcstreamSceneCardUi(it.id, it.name, it.layers.size, it.id == state.activeSceneId, SceneSourceRegistry.resolveScene(it, state.sceneSources)) },
                SceneHomeActions(onOpenEditor = { actions.onEditScene(it) }, onCreateScene = actions.onCreateScene,
                    onCreateSceneFromTemplate = actions.onCreateSceneFromTemplate,
                    onActiveScene = actions.onActiveScene, onDuplicateScene = actions.onDuplicateScene,
                    onDeleteScene = actions.onDeleteScene, onRenameScene = actions.onRenameScene,
                    onImportStudio = actions.onImportStudio, onExportStudio = actions.onExportStudio),
                onBack = { actions.onPageChange("STREAM") }, extraContent = {
                    SceneErrorBanner(state.sceneError, actions.onDismissSceneError)
                    ArcstreamSceneLibrary(state, actions)
                })
        } else {
            ArcstreamPage(scene.name, { actions.onEditScene(null) }) {
                SceneErrorBanner(state.sceneError, actions.onDismissSceneError)
                ArcstreamDisclosure("Reusable source library") { ArcstreamSourceLibrary(state, actions, true) }
                ArcstreamDisclosure("Scene style presets") { ArcstreamSceneStyles(state, actions, scene) }
                ArcstreamAction("Delete scene", onClick = { actions.onDeleteScene(scene.id) })
                ArcstreamAction("Rename scene", onClick = { renameId = scene.id })
                ArcstreamAction("Set active", enabled = scene.id != state.activeSceneId, onClick = { actions.onActiveScene(scene.id) })
                ArcstreamAction("Push scene live", enabled = state.broadcastActive && !state.pushLiveInFlight, onClick = { actions.onPushLive(scene.id) })
                ArcstreamAction("Add text", onClick = { actions.onAddLayer(scene.id) })
                ArcstreamAction("Add image", onClick = { actions.onAddImageLayer(scene.id) })
                ArcstreamAction("Add video", onClick = { actions.onAddVideoLayer(scene.id) })
                ArcstreamAction("ADD CLOCK", onClick = { actions.onAddClockLayer(scene.id) })
                ArcstreamAction("ADD TIMER", onClick = { actions.onAddTimerLayer(scene.id) })
                ArcstreamAction("ADD VIEWERS", onClick = { actions.onAddViewersLayer(scene.id) })
                ArcstreamAction("ADD STATUS", onClick = { actions.onAddStatusLayer(scene.id) })
                Text("Orientation", color = ArcstreamDesign.text)
                SceneDesignOrientation.entries.forEach { orientation -> ArcstreamAction(orientation.name, onClick = { actions.onSceneOrientation(scene.id, orientation) }) }
                com.jubersaleem.mobilegamingstreamer.studio.canvas.ArcstreamSceneOverlayPreview(
                    SceneSourceRegistry.resolveScene(scene, state.sceneSources), state.streamQuality.sessionWallStart,
                    selectedId = editorState.selectedLayerId(scene.id),
                    onTransform = { id, transform -> actions.onUpdateLayerTransform(scene.id, id, transform) }
                ) { id -> editorState.selectLayer(scene.id, id) }

                scene.layers.forEach { layer ->
                    ArcstreamCard {
                        Text(layer.text.ifBlank { layer.kind.name }, color = ArcstreamDesign.text)
                        if (layer.kind == SceneLayerKind.TEXT && !layer.locked) ArcstreamField("Text", layer.overrideText ?: layer.text, { actions.onLayerText(scene.id, layer.id, it) })
                        com.jubersaleem.mobilegamingstreamer.studio.inspector.ArcstreamLayerTransformControls(scene.id, layer, actions)
                        com.jubersaleem.mobilegamingstreamer.studio.inspector.ArcstreamLayerStyleControls(scene.id, layer, actions)
                        ArcstreamAction("Move to front", enabled = !layer.locked, onClick = { actions.onMoveLayerToEdge(scene.id, layer.id, true) })
                        ArcstreamAction("Move to back", enabled = !layer.locked, onClick = { actions.onMoveLayerToEdge(scene.id, layer.id, false) })
                        ArcstreamLayerAdvanced(state, actions, scene, layer)
                        ArcstreamLayerControls(layer.locked, layer.enabled,
                            { actions.onToggleLayerLock(scene.id, layer.id) }, { actions.onToggleLayer(scene.id, layer.id) },
                            { actions.onDuplicateLayer(scene.id, layer.id) }, { actions.onRemoveLayer(scene.id, layer.id) })
                    }
                }
            }
        }
    }, audio = {
        ArcstreamAudioMixer(state, actions)
    }, settings = {
        when (state.page) {
            SettingsRoutes.ADVANCED, SettingsRoutes.OUTPUT_ENGINEERING -> ArcstreamPage("Advanced Settings", { navigate("Settings") }) {
                ArcstreamCard {
                    ArcstreamField("Keyframe interval (seconds)", state.streamQuality.iframeSeconds, actions.onIframeChange)
                    Text("Adaptive bitrate", color = ArcstreamDesign.text)
                    ArcstreamSwitch(state.streamQuality.abrEnabled, true, "Adaptive bitrate") { actions.onAbrChange(!state.streamQuality.abrEnabled) }
                    Text("Audio mode", color = ArcstreamDesign.text)
                    listOf("MIC", "GAME", "NORMAL", "BALANCED").forEach { mode -> ArcstreamAction(mode, onClick = { actions.onAudioModeChange(mode) }) }
                }
                ArcstreamAction(if (state.captureActive) "Stop capture test" else "Start capture test", enabled = !state.broadcastActive, onClick = { if(state.captureActive) actions.onStopCaptureTest() else actions.onStartCaptureTest() })
                ArcstreamAction(if (state.floatingControlsAvailable) "Show floating controls" else "Enable floating controls", onClick = actions.onEnableFloatingControls)
                state.outputDestinations.forEach { output -> ArcstreamDisclosure("Edit ${output.name} output profile") { ArcstreamProfileEditor(output, actions.onSaveDestinationProfile, state.streamQuality.profileSupport) } }
                ArcstreamVisualControls(state, actions)
            }
            SettingsRoutes.DIAGNOSTICS -> ArcstreamDiagnosticsPage(listOf(
                ArcstreamMetric("Status", state.status), ArcstreamMetric("Capture", state.capturePhase),
                ArcstreamMetric("Outputs", state.diagOutputsLine.ifBlank { null }),
                ArcstreamMetric("Bitrate", if (state.broadcastActive) "${state.liveBitrate / 1000} kbps" else null),
                ArcstreamMetric("Video frames dropped", if (state.broadcastActive) state.diagDroppedVideo.toString() else null),
                ArcstreamMetric("Audio frames dropped", if (state.broadcastActive) state.diagDroppedAudio.toString() else null),
                ArcstreamMetric("Output FPS", if (state.broadcastActive) state.diagOutputFps.toString() else null),
                ArcstreamMetric("Primary reconnects", if (state.broadcastActive) state.diagReconnectsPrimary.toString() else null),
                ArcstreamMetric("Secondary reconnects", if (state.broadcastActive) state.diagReconnectsSecondary.toString() else null),
                ArcstreamMetric("Encoder", if (state.broadcastActive) state.diagEncoderOk.toString() else null),
                ArcstreamMetric("Network", if (state.broadcastActive) state.diagNetworkOk.toString() else null),
                ArcstreamMetric("Health", state.diagHealth.ifBlank { null })
            ), { navigate("Settings") }, {
                val report = "ARCSTREAM diagnostics\nStatus: ${state.status}\nCapture: ${state.capturePhase}\nBitrate: ${state.liveBitrate}\nDropped video: ${state.diagDroppedVideo}"
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("ARCSTREAM diagnostics", report))
            })
            "ABOUT" -> ArcstreamAboutPage(MgsVersionName, { navigate("Settings") })
            "TERMS", "PRIVACY" -> ArcstreamLegalPage(if (state.page == "TERMS") "Terms & Conditions" else "Privacy Policy",
                listOf(if (state.page == "TERMS") TermsText else PrivacyText), { navigate("Settings") })
            SettingsRoutes.APPEARANCE -> ArcstreamDesignInfoPage { navigate("Settings") }
            SettingsRoutes.ACCOUNTS -> {
                ArcstreamPage("Accounts & integrations", { navigate("Settings") }) {
                    ArcstreamProviderControls(manager, actions.onYouTubeSignIn)
                    ArcstreamYouTubeDualSection(state.youTubeDualVertical, actions.onToggleYouTubeDualVertical,
                        actions.onSaveYouTubeDualVertical, actions.onClearYouTubeDualKey)
                }
            }
            SettingsRoutes.BROADCAST_MANAGER -> ArcstreamPage("Broadcast Manager", { navigate("Settings") }) {
                ArcstreamField("Title", state.broadcastMetadata.title, { actions.onMetadataChange(state.broadcastMetadata.copy(title = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TITLE))) })
                ArcstreamField("Description", state.broadcastMetadata.description, { actions.onMetadataChange(state.broadcastMetadata.copy(description = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_DESCRIPTION))) }, singleLine = false)
                Text("YouTube Direct sends title, description and privacy. Other fields are local-only; RTMP sends no metadata.", color = ArcstreamDesign.muted)
                ArcstreamField("Tags (local only)", state.broadcastMetadata.tags, { actions.onMetadataChange(state.broadcastMetadata.copy(tags = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_TAGS))) })
                ArcstreamField("Category (local only)", state.broadcastMetadata.category, { actions.onMetadataChange(state.broadcastMetadata.copy(category = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_CATEGORY))) })
                ArcstreamField("Game (local only)", state.broadcastMetadata.gameName, { actions.onMetadataChange(state.broadcastMetadata.copy(gameName = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_GAME))) })
                ArcstreamField("Thumbnail reference (local only)", state.broadcastMetadata.thumbnailRef, { actions.onMetadataChange(state.broadcastMetadata.copy(thumbnailRef = BroadcastMetadata.cap(it, BroadcastMetadata.MAX_THUMB))) })
                BroadcastMetadata.validate(state.broadcastMetadata)?.let { Text(it, color = ArcstreamDesign.text) }
                listOf("private", "unlisted", "public").forEach { privacy -> ArcstreamAction(privacy, onClick = { actions.onMetadataChange(state.broadcastMetadata.copy(privacy = privacy)) }) }
                ArcstreamMetadataPresets(state, actions)
            }
            else -> ArcstreamSettingsPage(destinationModels, settingsActions)
        }
    })
    deletingDestination?.let { id -> ArcstreamDialog("Delete destination?", { deletingDestination = null }) {
        ArcstreamAction("Confirm delete destination", onClick = { actions.onDeleteCustomDestination(id); deletingDestination = null; editing = null })
        ArcstreamAction("Cancel", onClick = { deletingDestination = null })
    } }
    if (adding || editing != null) {
        val item = state.customDestinations.firstOrNull { it.id == editing }
        ArcstreamDestinationEditor(item?.name ?: "", item?.serverUrl ?: "", { adding = false; editing = null },
            { name, server, key ->
                if (item == null) actions.onAddCustomDestination(name, server, key)
                else actions.onUpdateCustomDestination(item.id, name, server, key.ifBlank { null })
                adding = false; editing = null
            }, { name, server, key -> when {
                name.isBlank() -> "Enter a destination label."
                !StreamUrlValidator.isValidRtmpServerUrl(server) -> "Enter a valid rtmp:// or rtmps:// server URL."
                item == null && key.isBlank() -> "Enter a stream key."
                else -> null
            } })
    }
    state.pendingImportPreview?.let { preview ->
        ArcstreamImportPreviewDialog(preview.scenes.map { it.name },
            listOf("${preview.droppedBlocks} rejected blocks; ${preview.strippedUris} media references removed",
                "Import: ${preview.scenes.size} scenes, ${preview.sources.size} sources, ${preview.collections.size} collections, ${preview.themes.size} styles",
                "Available capacity: ${state.importRoomScenes} scenes, ${state.importRoomSources} sources, ${state.importRoomCollections} collections, ${state.importRoomThemes} styles. Excess entries are skipped.") + preview.unknownSections.map { "Unknown section skipped: $it" },
            true, actions.onDismissImport, actions.onConfirmImport)
    }
    renameId?.let { id -> state.scenes.firstOrNull { it.id == id }?.let { scene ->
        RenameDialog("Rename scene", scene.name, { renameId = null }, { actions.onRenameScene(id, it); renameId = null })
    } }
    state.collectionDeleteTargetName?.let { name -> ArcstreamDialog("Delete collection $name? Scenes are kept.", actions.onDismissDeleteCollection) {
        ArcstreamAction("Confirm delete collection", onClick = actions.onConfirmDeleteCollection)
        ArcstreamAction("Cancel", onClick = actions.onDismissDeleteCollection)
    } }
    state.sourceDeleteTargetName?.let { name -> ArcstreamDialog("Delete source $name?", actions.onDismissDeleteSource) {
        ArcstreamAction("Confirm delete source", onClick = actions.onConfirmDeleteSource)
        ArcstreamAction("Cancel", onClick = actions.onDismissDeleteSource)
    } }
    state.sceneDeleteTargetName?.let { name -> ArcstreamDialog("Delete $name?", actions.onDismissDeleteScene) {
        ArcstreamAction("Delete scene", onClick = actions.onConfirmDeleteScene)
        ArcstreamAction("Cancel", onClick = actions.onDismissDeleteScene)
    } }
    state.crashReport?.let { report -> ArcstreamDialog("Previous session crash", actions.onDismissCrashReport) {
        Text(report, color = ArcstreamDesign.text)
        ArcstreamAction("COPY REPORT", onClick = actions.onCopyCrashReport)
        ArcstreamAction("Dismiss", onClick = actions.onDismissCrashReport)
    } }
    if (state.showAccessibilityDisclosure) ArcstreamDialog("Microphone accessibility", actions.onDismissAccessibility) {
        Text(context.getString(R.string.accessibility_service_description), color = ArcstreamDesign.text)
        ArcstreamAction("Continue", onClick = actions.onConfirmAccessibility)
        ArcstreamAction("Cancel", onClick = actions.onDismissAccessibility)
    }
    if (state.showStreamKeyDialog) ArcstreamDialog("Stream key", actions.onDismissStreamKey) {
        ArcstreamField("Server", state.server, actions.onServerChange)
        ArcstreamField("Stream key", state.key, actions.onKeyChange, secret = true)
        Text("Remember stream key on this device", color = ArcstreamDesign.text)
        ArcstreamSwitch(state.rememberStreamKey, true, "Remember stream key") { actions.onRememberStreamKeyChange(!state.rememberStreamKey) }
        ArcstreamAction("Save", onClick = actions.onConfirmStreamKey)
    }
}
