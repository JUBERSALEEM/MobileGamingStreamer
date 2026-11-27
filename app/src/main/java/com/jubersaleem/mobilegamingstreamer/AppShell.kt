package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.OrientationAssignment
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import com.jubersaleem.mobilegamingstreamer.product.DestinationSettingsSection
import com.jubersaleem.mobilegamingstreamer.product.OrientationLanesCard
import com.jubersaleem.mobilegamingstreamer.product.StreamLayout
import com.jubersaleem.mobilegamingstreamer.product.StreamLayoutCard
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationReadiness
import com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountLinkStatus
import com.jubersaleem.mobilegamingstreamer.studio.accounts.accountLinkStatus
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualitySettings
import com.jubersaleem.mobilegamingstreamer.scene.SceneExchange
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerAnimation
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.LiveApplyStatus
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneTheme
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorScreen
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.studio.home.ImportPreviewDialog
import com.jubersaleem.mobilegamingstreamer.studio.home.SceneHomeActions
import com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountsHub
import com.jubersaleem.mobilegamingstreamer.studio.accounts.AccountsPage
import com.jubersaleem.mobilegamingstreamer.studio.home.ScenesHomeScreen
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute

/**
 * The clay navigation dock entries: FOUR destinations. The old four-page
 * dock (Stream, Scenes, Audio, Settings) merged Scenes + Audio into one
 * STUDIO page (segmented, see [ClayStudioHub]); page tokens "SCENES" and
 * "AUDIO" both land there, so existing deep links keep working. ACCOUNT
 * (redesign phase 1) is its own dock destination: every sign-in task —
 * YouTube grant, Custom RTMP servers, sign-out — lives there, and no
 * other page asks for a login.
 */
private val clayNavItems = listOf(
    ClayNavItem("STREAM", "Live", Icons.Rounded.PlayArrow),
    ClayNavItem("SCENES", "Studio", Icons.Rounded.Layers),
    ClayNavItem("ACCOUNTS", "Account", Icons.Rounded.Person),
    ClayNavItem("SETTINGS", "Settings", Icons.Rounded.Settings)
)

/**
 * The page the dock highlights: the Studio item covers both of the merged
 * page's tokens, so toggling the hub's AUDIO segment keeps Studio lit.
 */
private fun dockSelection(page: String): String = if (page == "AUDIO") "SCENES" else page

/** Settings sub-routes (not in the dock; reached from Settings). */
object SettingsRoutes {
    const val ACCOUNTS = "ACCOUNTS"
    const val OUTPUT_LAYOUT = "OUTPUT_LAYOUT"
    const val BROADCAST_MANAGER = "BROADCAST_MANAGER"
    const val APPEARANCE = "APPEARANCE"
    const val ADVANCED = "ADVANCED"
    const val DIAGNOSTICS = "DIAGNOSTICS"
    const val OUTPUT_ENGINEERING = "OUTPUT_ENGINEERING"
}

/** Everything the shell renders, owned by the activity and pushed down. */
data class StudioUiState(
    val page: String = "STREAM",
    val status: String = "Ready to stream",
    val captureActive: Boolean = false,
    val broadcastActive: Boolean = false,
    val videoPaused: Boolean = false,
    val broadcastStarting: Boolean = false,
    val liveBitrate: Long = 0L,
    val notificationsAllowed: Boolean = true,
    val accessibilityMicEnabled: Boolean = false,
    val aecActive: Boolean = false,
    val nsActive: Boolean = false,
    val voiceOptimizationActive: Boolean = false,
    val micSource: Int = AudioRouteLabels.SOURCE_NONE,
    val headsetConnected: Boolean = false,
    val streamAudioMuted: Boolean = false,
    val audioCaptureActive: Boolean = false,
    val capturePhase: String = "NOT_STARTED",
    val directPhase: String = "IDLE",
    val directPhaseDetail: String = "",
    val directLiveConfirmed: Boolean = false,
    val floatingControlsAvailable: Boolean = false,
    val server: String = "",
    val key: String = "",
    val rememberStreamKey: Boolean = true,
    val quality: String = "1080p",
    val fps: String = "30",
    val orientation: String = "LANDSCAPE",
    val streamQuality: StreamQualityUiState = StreamQualityUiState(),
    val destination: StreamDestination = StreamDestination.NONE,
    val customDestinations: List<com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination> = emptyList(),
    val liveSelection: com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection = com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection(),
    val customDestinationKeys: Map<String, Boolean> = emptyMap(),
    /** True when the user picked a custom thumbnail for the broadcast. */
    val thumbnailSet: Boolean = false,

    /** YouTube Dual-stream vertical feed setup. Holds no key material. */
    val youTubeDualVertical: com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot =
        com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot(
            enabled = false,
            serverUrl = "",
            keySaved = false
        ),
    /** Stage 0 editor model: destination id → its own saved profile. */
    val destinationProfiles: Map<String, com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile> = emptyMap(),
    /**
     * GO LIVE compatibility line for the current selection: null when
     * the selection can start, else why not. Computed from the same
     * objects the gate uses.
     */
    val outputPlanLine: String? = null,
    val visualMode: VisualQualityMode = VisualQualityMode.STANDARD,
    val visualCustom: VisualQualitySettings = VisualQualitySettings(),
    val canGoLive: Boolean = false,
    val goLiveBlockReason: String? = null,
    /** Stats-pacing mode label for the Direct dashboard (NORMAL / BATTERY SAVER / MANUAL). */
    val statsModeLabel: String = "",
    val audioMode: String = "BALANCED",
    val showStreamKeyDialog: Boolean = false,
    val showAccessibilityDisclosure: Boolean = false,
    val crashReport: String? = null,
    val scenes: List<StreamScene> = emptyList(),
    val activeSceneId: String? = null,
    val sceneRoute: SceneStudioRoute = SceneStudioRoute.Home,
    val sceneDeleteTargetName: String? = null,
    val sceneError: String? = null,
    val sceneTransition: SceneTransition = SceneTransition.DEFAULT,
    val sceneCollections: List<StreamSceneCollection> = emptyList(),
    val activeCollectionId: String = ALL_SCENES_COLLECTION_ID,
    val collectionDeleteTargetName: String? = null,
    val sceneSources: List<StreamSceneSource> = emptyList(),
    val sourceDeleteTargetName: String? = null,
    val sceneThemes: List<StreamSceneTheme> = emptyList(),
    val liveApplyStatus: LiveApplyStatus = LiveApplyStatus.NOT_LIVE,
    val pushLiveInFlight: Boolean = false,
    val pendingImportPreview: SceneExchange.ImportPreview? = null,
    val importRoomScenes: Int = 0,
    val importRoomSources: Int = 0,
    val importRoomCollections: Int = 0,
    val importRoomThemes: Int = 0,
    /** Appearance: persistent theme mode. */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Appearance: the persisted color-plate id (see [ColorPlateRegistry]). */
    val colorPlateId: String = ColorPlateRegistry.DEFAULT_ID,
    /** Broadcast metadata + presets (local persistence, YouTube title/desc/privacy sent). */
    val broadcastMetadata: BroadcastMetadata = BroadcastMetadata(),
    val metadataPresets: List<MetadataPreset> = emptyList(),
    /** Stream control centre summaries (derived from real state). */
    /** Phase 2: ONE card per destination on the Live page. */
    val destinationCards: List<DestinationCard> = emptyList(),
    val preflight: List<PreflightRow> = emptyList(),
    val activeSceneName: String? = null,
    val sceneStatusLine: String = "—",
    /** Output Layout destinations (independent profiles). */
    val outputLayoutDestinations: List<OutputLayoutDestination> = emptyList(),
    /** Step 2 streaming mode (AUTO by default). */
    val streamingMode: com.jubersaleem.mobilegamingstreamer.capture.StreamingMode =
        com.jubersaleem.mobilegamingstreamer.capture.StreamingMode.AUTO,
    /** Diagnostics telemetry (genuine values; "—" when unavailable). */
    val diagOutputsLine: String = "",
    val diagDroppedVideo: Long = 0L,
    val diagDroppedAudio: Long = 0L,
    val diagOutputFps: Int = 0,
    val diagReconnectsPrimary: Int = 0,
    val diagReconnectsSecondary: Int = 0,
    val diagEncoderOk: Boolean = false,
    val diagNetworkOk: Boolean = false,
    val diagHealth: String = ""
)

/** Callbacks the shell triggers, implemented by the activity. */
data class StudioActions(
    val onPageChange: (String) -> Unit = {},
    val onGoLive: () -> Unit = {},
    val onStopLive: () -> Unit = {},
    val onReconnectCapture: () -> Unit = {},
    val onAllowNotifications: () -> Unit = {},
    val onStartCaptureTest: () -> Unit = {},
    val onStopCaptureTest: () -> Unit = {},
    val onEnableFloatingControls: () -> Unit = {},
    val onEnableAccessibility: () -> Unit = {},
    val onDismissAccessibility: () -> Unit = {},
    val onConfirmAccessibility: () -> Unit = {},
    val onDismissStreamKey: () -> Unit = {},
    val onConfirmStreamKey: () -> Unit = {},
    val onCopyCrashReport: () -> Unit = {},
    val onDismissCrashReport: () -> Unit = {},
    val onServerChange: (String) -> Unit = {},
    val onKeyChange: (String) -> Unit = {},
    val onRememberStreamKeyChange: (Boolean) -> Unit = {},
    val onQualityChange: (String) -> Unit = {},
    val onFpsChange: (String) -> Unit = {},
    val onOrientationChange: (String) -> Unit = {},
    val onIframeChange: (String) -> Unit = {},
    val onAbrChange: (Boolean) -> Unit = {},
    val onStatsModeChange: (String) -> Unit = {},
    val onDirectTitleChange: (String) -> Unit = {},
    val onDirectPrivacyChange: (String) -> Unit = {},
    val onMicMuteChange: (Boolean) -> Unit = {},
    val onStreamAudioMuteChange: (Boolean) -> Unit = {},
    val onDestinationChange: (StreamDestination) -> Unit = {},
    val onSaveDestination: () -> Unit = {},
    val onAddCustomDestination: (String, String, String) -> Unit = { _, _, _ -> },
    val onUpdateCustomDestination: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    val onDeleteCustomDestination: (String) -> Unit = { _ -> },
    val onToggleCustomDestination: (String, Boolean) -> Unit = { _, _ -> },
    val onToggleYouTubeSelection: (Boolean) -> Unit = { _ -> },
    val onToggleYouTubeDualVertical: (Boolean) -> Unit = { _ -> },
    val onPickThumbnail: () -> Unit = {},
    val onClearThumbnail: () -> Unit = {},
    /** Returns the named error to show, or null when saved. */
    val onSaveYouTubeDualVertical: (String, String) -> String? = { _, _ -> null },
    val onClearYouTubeDualKey: () -> Unit = {},
    /** Stage 0: save ONE destination's own output profile. */
    val onSaveDestinationProfile: (
        String,
        com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
    ) -> Unit = { _, _ -> },
    /** Step 2: choose Auto, High Quality, Performance or Custom. */
    val onSelectStreamingMode: (com.jubersaleem.mobilegamingstreamer.capture.StreamingMode) -> Unit = {},
    val onVisualModeChange: (VisualQualityMode) -> Unit = {},
    val onVisualCustomChange: (VisualQualitySettings) -> Unit = {},
    val onVisualReset: () -> Unit = {},
    val onAudioModeChange: (String) -> Unit = {},
    val onCreateScene: () -> Unit = {},
    val onPushLive: (String) -> Unit = { _ -> },
    /** Undo the last committed edit to the open scene. */
    val onUndoScene: (String) -> Unit = { _ -> },
    /** Re-apply the last undone edit to the open scene. */
    val onRedoScene: (String) -> Unit = { _ -> },
    val sceneCanUndo: Boolean = false,
    val sceneCanRedo: Boolean = false,
    val onCreateSceneFromTemplate: (String) -> Unit = { _ -> },
    val onApplyTheme: (String, String) -> Unit = { _, _ -> },
    val onCaptureTheme: (String, String) -> Unit = { _, _ -> },
    val onRenameTheme: (String, String) -> Unit = { _, _ -> },
    val onDeleteTheme: (String) -> Unit = { _ -> },
    val onActiveScene: (String) -> Unit = {},
    val onEditScene: (String?) -> Unit = {},
    val onDuplicateScene: (String) -> Unit = {},
    val onDeleteScene: (String) -> Unit = {},
    val onConfirmDeleteScene: () -> Unit = {},
    val onDismissDeleteScene: () -> Unit = {},
    val onRenameScene: (String, String) -> Unit = { _, _ -> },
    val onSelectCollection: (String) -> Unit = { _ -> },
    val onCreateCollection: () -> Unit = {},
    val onDeleteCollection: (String) -> Unit = {},
    val onConfirmDeleteCollection: () -> Unit = {},
    val onDismissDeleteCollection: () -> Unit = {},
    val onRenameCollection: (String, String) -> Unit = { _, _ -> },
    val onAddSceneToActiveCollection: (String) -> Unit = {},
    val onRemoveSceneFromActiveCollection: (String) -> Unit = {},
    val onExportStudio: () -> Unit = {},
    val onImportStudio: () -> Unit = {},
    val onConfirmImport: () -> Unit = {},
    val onDismissImport: () -> Unit = {},
    val onCreateSource: (com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind) -> Unit = { _ -> },
    val onRenameSource: (String, String) -> Unit = { _, _ -> },
    val onUpdateSourceText: (String, String) -> Unit = { _, _ -> },
    val onReplaceSourceMedia: (String) -> Unit = {},
    val onDeleteSource: (String) -> Unit = {},
    val onConfirmDeleteSource: () -> Unit = {},
    val onDismissDeleteSource: () -> Unit = {},
    val onPlaceSource: (String) -> Unit = {},
    val onLinkLayerToSource: (String, String, String) -> Unit = { _, _, _ -> },
    val onUnlinkLayer: (String, String) -> Unit = { _, _ -> },
    val onClearLayerOverride: (String, String) -> Unit = { _, _ -> },
    val onUpdateLayerTransform: (String, String, com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform) -> Unit = { _, _, _ -> },
    val onSceneTransition: (SceneTransition) -> Unit = { _ -> },
    val onSceneOrientation: (String, com.jubersaleem.mobilegamingstreamer.scene.SceneDesignOrientation) -> Unit = { _, _ -> },
    val onAddLayer: (String) -> Unit = {},
    val onAddImageLayer: (String) -> Unit = {},
    val onAddVideoLayer: (String) -> Unit = {},
    val onAddClockLayer: (String) -> Unit = {},
    val onAddTimerLayer: (String) -> Unit = {},
    val onAddViewersLayer: (String) -> Unit = {},
    val onAddStatusLayer: (String) -> Unit = {},
    val onReplaceImageLayer: (String, String) -> Unit = { _, _ -> },
    val onReplaceVideoLayer: (String, String) -> Unit = { _, _ -> },
    val onRemoveLayer: (String, String) -> Unit = { _, _ -> },
    val onMoveLayer: (String, String, Boolean) -> Unit = { _, _, _ -> },
    val onMoveLayerToIndex: (String, String, Int) -> Unit = { _, _, _ -> },
    val onDuplicateLayer: (String, String) -> Unit = { _, _ -> },
    val onToggleLayerLock: (String, String) -> Unit = { _, _ -> },
    val onMoveLayerToEdge: (String, String, Boolean) -> Unit = { _, _, _ -> },
    val onToggleLayer: (String, String) -> Unit = { _, _ -> },
    val onLayerText: (String, String, String) -> Unit = { _, _, _ -> },
    val onLayerAnchor: (String, String, SceneOverlayAnchor) -> Unit = { _, _, _ -> },
    val onLayerMargin: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerMaxWidth: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerAlpha: (String, String, Float) -> Unit = { _, _, _ -> },
    val onLayerScaleMode: (String, String, SceneScaleMode) -> Unit = { _, _, _ -> },
    val onLayerAnimation: (String, String, SceneLayerAnimation?) -> Unit = { _, _, _ -> },
    val onLayerTextColor: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerBackground: (String, String, Int?) -> Unit = { _, _, _ -> },
    val onLayerBorderWidth: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerBorderColor: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerCornerRadius: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerShadowOffset: (String, String, Int) -> Unit = { _, _, _ -> },
    val onLayerShadowColor: (String, String, Int) -> Unit = { _, _, _ -> },
    val onDismissSceneError: () -> Unit = {},
    /** Appearance: persistent theme mode. */
    val onThemeModeChange: (ThemeMode) -> Unit = { _ -> },
    /** Appearance: switch the system-wide color plate. */
    val onColorPlateChange: (String) -> Unit = { _ -> },
    /** Broadcast metadata + presets. */
    val onMetadataChange: (BroadcastMetadata) -> Unit = { _ -> },
    val onSaveMetadataPreset: (String) -> Unit = { _ -> },
    val onApplyMetadataPreset: (String) -> Unit = { _ -> },
    val onDeleteMetadataPreset: (String) -> Unit = { _ -> }
)

/**
 * The whole clay application shell: header, page content, dialogs and the
 * bottom navigation dock. Every surface is sculpted with the shared clay
 * tokens from [AppTheme].
 */
@Composable
fun StudioShell(
    state: StudioUiState,
    actions: StudioActions,
    editorState: SceneEditorState = SceneEditorState()
) {
    val palette = LocalMgsPalette.current
    if (state.showAccessibilityDisclosure) {
        ClayDialog(
            title = "Microphone compatibility permission",
            onDismiss = actions.onDismissAccessibility,
            confirmLabel = "CONTINUE TO ANDROID SETTINGS",
            onConfirm = actions.onConfirmAccessibility
        ) {
            Text(
                text = "Mobile Gaming Streamer uses Android's Accessibility Service to help capture your microphone while BGMI is using voice chat. The service listens for window-state changes only. It does not read screen text, retrieve window content, perform gestures or control other apps. Your microphone audio is included in the live stream you start. You can decline or disable this service at any time in Android settings.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
    if (state.crashReport != null) {
        ClayDialog(
            title = "The app closed unexpectedly",
            onDismiss = actions.onDismissCrashReport,
            confirmLabel = "COPY REPORT",
            onConfirm = actions.onCopyCrashReport,
            dismissLabel = "CLOSE"
        ) {
            Text(
                text = "Copy this report and send it to the developer. It names " +
                    "what failed and where — stream keys, URLs, and tokens are removed.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Text(
                text = state.crashReport,
                color = palette.text,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            )
        }
    }
    if (state.sceneDeleteTargetName != null) {
        ClayDialog(
            title = "Delete scene",
            onDismiss = actions.onDismissDeleteScene,
            confirmLabel = "DELETE SCENE",
            onConfirm = actions.onConfirmDeleteScene
        ) {
            Text(
                text = "Delete \"" + state.sceneDeleteTargetName + "\" and all its layers? This cannot be undone.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
    if (state.collectionDeleteTargetName != null) {
        ClayDialog(
            title = "Delete collection",
            onDismiss = actions.onDismissDeleteCollection,
            confirmLabel = "DELETE COLLECTION",
            onConfirm = actions.onConfirmDeleteCollection
        ) {
            Text(
                text = "Delete \"" + state.collectionDeleteTargetName + "\"? The scenes inside it stay in All Scenes — only the collection is removed.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
    if (state.sourceDeleteTargetName != null) {
        ClayDialog(
            title = "Delete source",
            onDismiss = actions.onDismissDeleteSource,
            confirmLabel = "DELETE SOURCE",
            onConfirm = actions.onConfirmDeleteSource
        ) {
            Text(
                text = "Delete \"" + state.sourceDeleteTargetName + "\"? It is not used by any scene.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
    }
    if (state.pendingImportPreview != null) {
        ImportPreviewDialog(
            preview = state.pendingImportPreview,
            roomScenes = state.importRoomScenes,
            roomSources = state.importRoomSources,
            roomCollections = state.importRoomCollections,
            roomThemes = state.importRoomThemes,
            onDismiss = actions.onDismissImport,
            onConfirm = actions.onConfirmImport
        )
    }
    if (state.showStreamKeyDialog) {
        ClayDialog(
            title = "Stream key required",
            onDismiss = actions.onDismissStreamKey,
            confirmLabel = "SAVE KEY & CONTINUE",
            confirmEnabled = state.key.isNotBlank(),
            onConfirm = actions.onConfirmStreamKey
        ) {
            Text(
                text = "Enter your RTMP stream key to start broadcasting. Your key stays private and is not shown on screen.",
                color = palette.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            ClayTextField(
                value = state.key,
                onValueChange = actions.onKeyChange,
                label = "Stream key",
                password = true,
                mono = true
            )
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.background, palette.surfaceDeep)))
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ClayTopBar(
                    onSettings = { actions.onPageChange("SETTINGS") },
                    statusPill = when (classifyBroadcastStatus(state.status, state.broadcastActive, state.broadcastStarting)) {
                        BroadcastStatusKind.LIVE -> "ON AIR" to ClayTone.Live
                        BroadcastStatusKind.RECONNECTING -> "RECONNECTING" to ClayTone.Warning
                        BroadcastStatusKind.STARTING -> "CONNECTING" to ClayTone.Active
                        BroadcastStatusKind.PARTIAL -> "PARTLY LIVE" to ClayTone.Warning
                        BroadcastStatusKind.ERROR -> "ERROR" to ClayTone.Alert
                        BroadcastStatusKind.STANDBY -> null
                    }
                )
                when (state.page) {
                    "SETTINGS" -> SettingsPage(
                        onAppearance = { actions.onPageChange(SettingsRoutes.APPEARANCE) },
                        onAdvanced = { actions.onPageChange(SettingsRoutes.ADVANCED) },
                        onDiagnostics = { actions.onPageChange(SettingsRoutes.DIAGNOSTICS) },
                        onTerms = { actions.onPageChange("TERMS") },
                        onPrivacy = { actions.onPageChange("PRIVACY") },
                        onAbout = { actions.onPageChange("ABOUT") },
                        destinations = {
                            // Real state only, read exactly the way the
                            // accounts page reads it, so the two pages
                            // cannot disagree. Nothing here is fabricated:
                            // an unknown connection stays UNVERIFIED and an
                            // unvalidated URL stays MISSING/INVALID.
                            val ctx = LocalContext.current
                            val manager = remember {
                                ChatManagerHolder.get(ctx)
                            }
                            var snap by remember {
                                mutableStateOf(
                                    ChatBus.current
                                )
                            }
                            var ytAuth by remember {
                                mutableStateOf(
                                    manager.authState(
                                        ChatProviderId.YOUTUBE
                                    )
                                )
                            }
                            LaunchedEffect(Unit) {
                                while (true) {
                                    try {
                                        snap = ChatBus.current
                                        ytAuth = manager.authState(
                                            ChatProviderId.YOUTUBE
                                        )
                                    } catch (_: Exception) {
                                    }
                                    kotlinx.coroutines.delay(1_500L)
                                }
                            }
                            val ytProvider = snap.providers[
                                ChatProviderId.YOUTUBE
                            ]
                            val ytStatus =
                                accountLinkStatus(
                                    id = ChatProviderId.YOUTUBE,
                                    enabled = true,
                                    clientIdBlank = false,
                                    auth = ytAuth,
                                    conn = ytProvider?.state
                                        ?: ChatConnectionState.DISCONNECTED,
                                    channelMissing = snap.notes["YOUTUBE:channel_missing"] == "1"
                                )
                            val ytConnection =
                                DestinationReadiness
                                    .connectionFromLinkStatus(ytStatus)

                            // The legacy custom destination is the one the
                            // RTMP row manages; its key presence comes from
                            // the vault-backed map, never from the field.
                            val legacyId =
                                CustomDestinationPolicy.LEGACY_ID
                            val legacyDestination = state.customDestinations
                                .firstOrNull { it.id == legacyId }
                            val legacyHasKey = state.customDestinationKeys[legacyId] == true
                            val legacyServerValid = legacyDestination != null &&
                                StreamUrlValidator
                                    .isValidRtmpServerUrl(legacyDestination.serverUrl)
                            val rtmpState = when {
                                legacyDestination == null ||
                                    legacyDestination.serverUrl.isBlank() ->
                                    DestinationReadiness.EndpointState.MISSING
                                !legacyServerValid ->
                                    DestinationReadiness.EndpointState.INVALID
                                !legacyHasKey ->
                                    DestinationReadiness.EndpointState.NO_KEY
                                else ->
                                    DestinationReadiness.EndpointState.VALID
                            }

                            // Device ask: the Settings "Streaming Destination"
                            // entry must be a FULL manager, not a read-only
                            // reference. The card reads the same persisted
                            // destinations the Live page reads and edits
                            // through the same shell actions, so the two
                            // pages cannot disagree.
                            DestinationsManagerCard(
                                destinations = state.customDestinations,
                                selectedIds = state.liveSelection.customIds.toSet(),
                                youtubeSelected = state.liveSelection.youtube,
                                keys = state.customDestinationKeys,
                                maxDestinations = CustomDestinationPolicy.MAX_DESTINATIONS,
                                onAdd = actions.onAddCustomDestination,
                                onUpdate = { id, name, server, key ->
                                    actions.onUpdateCustomDestination(id, name, server, key)
                                },
                                onDelete = actions.onDeleteCustomDestination,
                                onToggleSelected = actions.onToggleCustomDestination,
                                onToggleYoutubeSelected = actions.onToggleYouTubeSelection
                            )

                            DestinationSettingsSection(
                                youTubeConnection = ytConnection,
                                youTubeHasChannel = ytStatus !=
                                    AccountLinkStatus.NO_CHANNEL,
                                youTubeChannelTitle = null,
                                youTubeEnabled = state.liveSelection.youtube,
                                onYouTubeToggle = { on -> actions.onToggleYouTubeSelection(on) },
                                onYouTubeConnect = { actions.onPageChange(AccountsHub.ROUTE) },
                                onYouTubeDisconnect = { actions.onPageChange(AccountsHub.ROUTE) },
                                rtmpEndpointState = rtmpState,
                                rtmpName = legacyDestination?.name,
                                rtmpEnabled = state.liveSelection.customIds.contains(legacyId),
                                onRtmpToggle = { on -> actions.onToggleCustomDestination(legacyId, on) },
                                onRtmpEdit = { actions.onPageChange(AccountsHub.ROUTE) },
                                onRtmpValidate = { actions.onPageChange(AccountsHub.ROUTE) }
                            )
                        }
                    )
                    AccountsHub.ROUTE -> AccountsPage(
                        // Dock destination (redesign phase 1): back returns
                        // to the Live page, like every dock page.
                        onBack = { actions.onPageChange("STREAM") },
                        customDestinations = state.customDestinations,
                        liveSelection = state.liveSelection,
                        customDestinationKeys = state.customDestinationKeys,
                        onAddCustomDestination = actions.onAddCustomDestination,
                        onUpdateCustomDestination = actions.onUpdateCustomDestination,
                        onDeleteCustomDestination = actions.onDeleteCustomDestination,
                        onToggleCustomDestination = actions.onToggleCustomDestination,
                        onToggleYouTubeSelection = actions.onToggleYouTubeSelection,
                        youTubeDualVertical = state.youTubeDualVertical,
                        onToggleYouTubeDualVertical = actions.onToggleYouTubeDualVertical,
                        onSaveYouTubeDualVertical = actions.onSaveYouTubeDualVertical,
                        onClearYouTubeDualKey = actions.onClearYouTubeDualKey
                    )
                    // Retired routes (redesign phase 4): destination
                    // setup lives in the Live page's destination sheets.
                    // Keep the tokens resolvable for deep links and
                    // process-death restore, then land on STREAM.
                    SettingsRoutes.OUTPUT_LAYOUT,
                    SettingsRoutes.BROADCAST_MANAGER -> RetiredRouteRedirect(
                        onLanded = { actions.onPageChange("STREAM") }
                    )
                    SettingsRoutes.APPEARANCE -> AppearancePage(
                        mode = state.themeMode,
                        onModeChange = actions.onThemeModeChange,
                        colorPlateId = state.colorPlateId,
                        onColorPlateChange = actions.onColorPlateChange,
                        onBack = { actions.onPageChange("SETTINGS") }
                    )
                    SettingsRoutes.ADVANCED -> AdvancedSettingsPage(
                        abrEnabled = state.streamQuality.abrEnabled,
                        onAbrChange = actions.onAbrChange,
                        iframeSeconds = state.streamQuality.iframeSeconds,
                        onIframeChange = actions.onIframeChange,
                        visualModeLabel = state.visualMode.name,
                        onOpenOutputEngineering = { actions.onPageChange(SettingsRoutes.OUTPUT_ENGINEERING) },
                        onBack = { actions.onPageChange("SETTINGS") },
                        floatingControlsAvailable = state.floatingControlsAvailable,
                        onEnableFloatingControls = actions.onEnableFloatingControls
                    )
                    SettingsRoutes.DIAGNOSTICS -> DiagnosticsPage(
                        capturePhase = state.capturePhase,
                        broadcastActive = state.broadcastActive,
                        broadcastStarting = state.broadcastStarting,
                        status = state.status,
                        liveBitrate = state.liveBitrate,
                        outputsLine = state.diagOutputsLine,
                        droppedVideo = state.diagDroppedVideo,
                        droppedAudio = state.diagDroppedAudio,
                        outputFps = state.diagOutputFps,
                        reconnectsPrimary = state.diagReconnectsPrimary,
                        reconnectsSecondary = state.diagReconnectsSecondary,
                        micMuted = state.streamQuality.micMuted,
                        streamAudioMuted = state.streamAudioMuted,
                        audioCaptureActive = state.audioCaptureActive,
                        encoderOk = state.diagEncoderOk,
                        networkOk = state.diagNetworkOk,
                        health = state.diagHealth,
                        onBack = { actions.onPageChange("SETTINGS") }
                    )
                    "ABOUT" -> AboutPage(
                        onTerms = { actions.onPageChange("TERMS") },
                        onPrivacy = { actions.onPageChange("PRIVACY") }
                    )
                    "TERMS" -> LegalPage(
                        title = "Terms & Conditions",
                        body = TermsText,
                        onBack = { actions.onPageChange("SETTINGS") }
                    )
                    "PRIVACY" -> LegalPage(
                        title = "Privacy Policy",
                        body = PrivacyText,
                        onBack = { actions.onPageChange("SETTINGS") }
                    )
                    "STREAM" -> run {
                        // The sheet's "not linked" hint: a recorded YouTube
                        // grant IS the link (same rule the Account page uses).
                        val ctx = LocalContext.current
                        val ytLinkConnected = remember(ctx) {
                            try {
                                ChatManagerHolder.get(ctx).authState(ChatProviderId.YOUTUBE) is
                                    ChatDeviceAuth.State.Authorized
                            } catch (_: Exception) {
                                false
                            }
                        }
                        StreamControlCentrePage(
                        status = state.status,
                        broadcastActive = state.broadcastActive,
                        broadcastStarting = state.broadcastStarting,
                        captureActive = state.captureActive,
                        canGoLive = state.canGoLive,
                        goLiveBlockReason = state.goLiveBlockReason,
                        outputPlanLine = state.outputPlanLine,
                        destinationCards = state.destinationCards,
                        broadcastTitle = state.broadcastMetadata.title,
                        gameName = state.broadcastMetadata.gameName,
                        activeSceneName = state.activeSceneName,
                        sceneStatus = state.sceneStatusLine,
                        preflight = state.preflight,
                        streamAudioMuted = state.streamAudioMuted,
                        onStreamAudioMuted = actions.onStreamAudioMuteChange,
                        micMuted = state.streamQuality.micMuted,
                        onMicMuted = actions.onMicMuteChange,
                        onGoLive = actions.onGoLive,
                        onStopLive = actions.onStopLive,
                        // Direct fix for a GO LIVE block: the destination
                        // manager (device ask).
                        onResolveGoLiveBlock = { actions.onPageChange(AccountsHub.ROUTE) },
                        onOpenSceneDesigner = { actions.onPageChange("SCENES") },
                        onOpenOutputEngineering = { actions.onPageChange(SettingsRoutes.OUTPUT_ENGINEERING) },
                        broadcastMetadata = state.broadcastMetadata,
                        onMetadataChange = actions.onMetadataChange,
                        metadataPresets = state.metadataPresets,
                        onSaveMetadataPreset = actions.onSaveMetadataPreset,
                        onApplyMetadataPreset = actions.onApplyMetadataPreset,
                        onDeleteMetadataPreset = actions.onDeleteMetadataPreset,
                        qualityDestinations = state.outputLayoutDestinations,
                        onSaveQualityProfile = actions.onSaveDestinationProfile,
                        verticalEnabled = state.youTubeDualVertical.enabled,
                        verticalReady = state.youTubeDualVertical.serverUrl.isNotBlank() &&
                            state.youTubeDualVertical.keySaved,
                        thumbnailSet = state.thumbnailSet,
                        onPickThumbnail = actions.onPickThumbnail,
                        onClearThumbnail = actions.onClearThumbnail,
                        youTubeLinked = ytLinkConnected,
                        onVerticalToggle = actions.onToggleYouTubeDualVertical,
                        onOpenAccounts = { actions.onPageChange("ACCOUNTS") },
                        customServers = state.customDestinations.map {
                            CustomServerRef(id = it.id, name = it.displayName(), server = it.serverUrl)
                        },
                        onSaveCustomServer = { id, name, server, key ->
                            if (id == null) {
                                actions.onAddCustomDestination(name, server, key)
                            } else {
                                actions.onUpdateCustomDestination(id, name, server, key.ifBlank { null })
                            }
                        },
                        onDeleteCustomServer = actions.onDeleteCustomDestination,
                        onToggleDestination = { id, on ->
                            when {
                                id == "YOUTUBE" -> actions.onToggleYouTubeSelection(on)
                                id == "YOUTUBE_VERTICAL" -> actions.onToggleYouTubeDualVertical(on)
                                id.startsWith("CUSTOM:") ->
                                    actions.onToggleCustomDestination(id.removePrefix("CUSTOM:"), on)
                            }
                        },
                        layoutCard = {
                            // The simple Landscape / Portrait / Dual choice
                            // (device ask). The derivation and the persistence
                            // are the SAME ones the orientation lanes use, so
                            // the simple choice and the advanced view always
                            // agree and GO LIVE reads exactly what is shown.
                            val selected = buildList {
                                if (state.liveSelection.youtube) {
                                    add(
                                        CustomDestinationPolicy.YOUTUBE_ID to
                                            CustomDestinationPolicy.YOUTUBE_LABEL
                                    )
                                }
                                state.liveSelection.customIds.forEach { id ->
                                    val label = state.customDestinations
                                        .firstOrNull { it.id == id }?.displayName() ?: id
                                    add(id to label)
                                }
                            }
                            fun baseProfile(
                                id: String,
                                label: String,
                                lane: OrientationAssignment.Lane
                            ) = OrientationAssignment.Assignment(
                                destinationId = id,
                                label = label,
                                lane = lane,
                                quality = state.destinationProfiles[id]?.quality ?: state.quality,
                                fps = state.destinationProfiles[id]?.fps
                                    ?: (state.fps.toIntOrNull() ?: 30),
                                scaling = state.destinationProfiles[id]?.scaling
                                    ?: if (lane == OrientationAssignment.Lane.PORTRAIT) {
                                        ScalingMode.FILL
                                    } else {
                                        ScalingMode.FIT
                                    }
                            ).toProfile()
                            val current = when {
                                state.youTubeDualVertical.enabled -> StreamLayout.DUAL
                                selected.isEmpty() -> null
                                selected.all {
                                    state.destinationProfiles[it.first]?.orientation ==
                                        OutputOrientation.PORTRAIT
                                } -> StreamLayout.PORTRAIT
                                selected.all {
                                    (state.destinationProfiles[it.first]?.orientation
                                        ?: OutputOrientation.LANDSCAPE) ==
                                        OutputOrientation.LANDSCAPE
                                } -> StreamLayout.LANDSCAPE
                                else -> null
                            }
                            StreamLayoutCard(
                                current = current,
                                verticalReady = state.youTubeDualVertical.serverUrl.isNotBlank() &&
                                    state.youTubeDualVertical.keySaved,
                                onSelect = { layout ->
                                    when (layout) {
                                        StreamLayout.DUAL -> {
                                            selected.forEach { (id, label) ->
                                                actions.onSaveDestinationProfile(
                                                    id,
                                                    baseProfile(
                                                        id, label, OrientationAssignment.Lane.LANDSCAPE
                                                    )
                                                )
                                            }
                                            actions.onToggleYouTubeDualVertical(true)
                                        }
                                        StreamLayout.LANDSCAPE, StreamLayout.PORTRAIT -> {
                                            val lane = if (layout == StreamLayout.PORTRAIT) {
                                                OrientationAssignment.Lane.PORTRAIT
                                            } else {
                                                OrientationAssignment.Lane.LANDSCAPE
                                            }
                                            if (state.youTubeDualVertical.enabled) {
                                                actions.onToggleYouTubeDualVertical(false)
                                            }
                                            selected.forEach { (id, label) ->
                                                actions.onSaveDestinationProfile(
                                                    id,
                                                    baseProfile(id, label, lane)
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    )
                    }
                    SettingsRoutes.OUTPUT_ENGINEERING -> StreamWorkspacePage(
                        server = state.server,
                        onServer = actions.onServerChange,
                        key = state.key,
                        onKey = actions.onKeyChange,
                        rememberStreamKey = state.rememberStreamKey,
                        onRememberStreamKey = actions.onRememberStreamKeyChange,
                        quality = state.quality,
                        onQuality = actions.onQualityChange,
                        fps = state.fps,
                        onFps = actions.onFpsChange,
                        orientation = state.orientation,
                        onOrientation = actions.onOrientationChange,
                        audioMode = state.audioMode,
                        broadcastActive = state.broadcastActive,
                        broadcastStarting = state.broadcastStarting,
                        capturePhase = state.capturePhase,
                        directPhase = state.directPhase,
                        directPhaseDetail = state.directPhaseDetail,
                        onGoLive = actions.onGoLive,
                        onStopLive = actions.onStopLive,
                        onReconnectCapture = actions.onReconnectCapture,
                        qualityUi = state.streamQuality,
                        onIframe = actions.onIframeChange,
                        destination = state.destination,
                        onDestination = actions.onDestinationChange,
                        onSaveDestination = actions.onSaveDestination,
                        customDestinations = state.customDestinations,
                        destinationProfiles = state.destinationProfiles,
                        onSaveDestinationProfile = actions.onSaveDestinationProfile,
                        streamingMode = state.streamingMode,
                        onSelectStreamingMode = actions.onSelectStreamingMode,
                        outputPlanLine = state.outputPlanLine,
                        canGoLive = state.canGoLive,
                        goLiveBlockReason = state.goLiveBlockReason,
                        visualMode = state.visualMode,
                        visualCustom = state.visualCustom,
                        onVisualMode = actions.onVisualModeChange,
                        onVisualCustom = actions.onVisualCustomChange,
                        onVisualReset = actions.onVisualReset,
                        onAbr = actions.onAbrChange,
                        statsModeLabel = state.statsModeLabel,
                        onStatsMode = actions.onStatsModeChange,
                        onDirectTitle = actions.onDirectTitleChange,
                        onDirectPrivacy = actions.onDirectPrivacyChange,
                        onMicMuted = actions.onMicMuteChange,
                        orientationLanes = {
                            // The assignment is DERIVED from the destinations
                            // the user actually selected, so a platform that
                            // is not part of this broadcast cannot appear in
                            // a group.
                            val selected = buildList {
                                if (state.liveSelection.youtube) {
                                    add(
                                        CustomDestinationPolicy.YOUTUBE_ID to
                                            CustomDestinationPolicy.YOUTUBE_LABEL
                                    )
                                }
                                state.liveSelection.customIds.forEach { id ->
                                    val label = state.customDestinations
                                        .firstOrNull { it.id == id }?.displayName() ?: id
                                    add(id to label)
                                }
                            }

                            // Seed each lane from the destination's SAVED
                            // profile, not from a blanket default: a
                            // destination the user already set to portrait
                            // must appear in the portrait group.
                            fun seeded(): List<OrientationAssignment.Assignment> =
                                selected.map { (id, label) ->
                                    val saved = state.destinationProfiles[id]
                                    val lane = if (saved?.orientation ==
                                        OutputOrientation.PORTRAIT
                                    ) {
                                        OrientationAssignment.Lane.PORTRAIT
                                    } else {
                                        OrientationAssignment.Lane.LANDSCAPE
                                    }
                                    OrientationAssignment.Assignment(
                                        destinationId = id,
                                        label = label,
                                        lane = lane,
                                        quality = saved?.quality ?: state.quality,
                                        fps = saved?.fps ?: (state.fps.toIntOrNull() ?: 30),
                                        scaling = saved?.scaling
                                            ?: if (lane == OrientationAssignment.Lane.PORTRAIT) {
                                                ScalingMode.FILL
                                            } else {
                                                ScalingMode.FIT
                                            }
                                    )
                                }

                            var assignments by remember(selected) {
                                mutableStateOf(seeded())
                            }
                            val evaluated = OrientationAssignment.evaluate(assignments)
                            OrientationLanesCard(
                                assignments = assignments,
                                conflict = evaluated.conflict?.describe(),
                                usesBothOrientations = evaluated.usesBothOrientations,
                                onMove = { destinationId, lane ->
                                    val moved = OrientationAssignment.moveTo(
                                        assignments, destinationId, lane
                                    )
                                    assignments = moved
                                    // Persist so the lane actually drives
                                    // the encoder: GO LIVE reads each
                                    // destination's saved profile through
                                    // resolveOutputPlan(), so writing the
                                    // profile here is what makes the choice
                                    // real rather than decorative.
                                    moved.firstOrNull { it.destinationId == destinationId }
                                        ?.let { assignment ->
                                            actions.onSaveDestinationProfile(
                                                assignment.destinationId,
                                                assignment.toProfile()
                                            )
                                        }
                                }
                            )
                        }
                    )
                    // STUDIO: the merged Scenes + Audio page (dock item 2).
                    // Both legacy tokens land here; the segment follows the
                    // token so deep links open the right half.
                    "SCENES", "AUDIO" -> ClayStudioHub(
                        segment = if (state.page == "AUDIO") "AUDIO" else "SCENES",
                        onSegment = { actions.onPageChange(it) },
                        scenesContent = {
                        // R1: Scenes Home <-> Scene Editor routing. A
                        // dangling editor target falls back to Home
                        // (the nav holder validates too — belt and
                        // braces, never a ghost editor).
                        val route = state.sceneRoute
                        val editorScene = (route as? SceneStudioRoute.Editor)?.sceneId
                            ?.let { id -> state.scenes.firstOrNull { it.id == id } }
                        if (route is SceneStudioRoute.Editor && editorScene != null) {
                            SceneEditorScreen(
                                scene = editorScene,
                                allScenes = state.scenes,
                                sceneSources = state.sceneSources,
                                sceneThemes = state.sceneThemes,
                                liveApplyStatus = state.liveApplyStatus,
                                pushLiveInFlight = state.pushLiveInFlight,
                                isActive = editorScene.id == state.activeSceneId,
                                sceneTransition = state.sceneTransition,
                                onSceneTransition = actions.onSceneTransition,
                                streamOrientation = state.orientation,
                                broadcastActive = state.broadcastActive,
                                videoPaused = state.videoPaused,
                                sceneError = state.sceneError,
                                onDismissSceneError = actions.onDismissSceneError,
                                editorState = editorState,
                                actions = actions
                            )
                        } else {
                            ScenesHomeScreen(
                                scenes = state.scenes,
                                activeSceneId = state.activeSceneId,
                                sceneSources = state.sceneSources,
                                sceneCollections = state.sceneCollections,
                                activeCollectionId = state.activeCollectionId,
                                sceneError = state.sceneError,
                                onDismissSceneError = actions.onDismissSceneError,
                                actions = SceneHomeActions(
                                    onOpenEditor = { actions.onEditScene(it) },
                                    onCreateScene = actions.onCreateScene,
                                    onCreateSceneFromTemplate = actions.onCreateSceneFromTemplate,
                                    onActiveScene = actions.onActiveScene,
                                    onDuplicateScene = actions.onDuplicateScene,
                                    onDeleteScene = actions.onDeleteScene,
                                    onRenameScene = actions.onRenameScene,
                                    onSelectCollection = actions.onSelectCollection,
                                    onCreateCollection = actions.onCreateCollection,
                                    onDeleteCollection = actions.onDeleteCollection,
                                    onRenameCollection = actions.onRenameCollection,
                                    onAddSceneToActiveCollection =
                                        actions.onAddSceneToActiveCollection,
                                    onRemoveSceneFromActiveCollection =
                                        actions.onRemoveSceneFromActiveCollection,
                                    onExportStudio = actions.onExportStudio,
                                    onImportStudio = actions.onImportStudio
                                )
                            )
                        }
                    },
                        audioContent = {
                            AudioMixerPage(
                                audioMode = state.audioMode,
                                onAudioMode = actions.onAudioModeChange,
                                accessibilityMicEnabled = state.accessibilityMicEnabled,
                                aecActive = state.aecActive,
                                nsActive = state.nsActive,
                                voiceOptimizationActive = state.voiceOptimizationActive,
                                micSource = state.micSource,
                                headsetConnected = state.headsetConnected,
                                streamAudioMuted = state.streamAudioMuted,
                                audioCaptureActive = state.audioCaptureActive,
                                onEnableAccessibility = actions.onEnableAccessibility,
                                micMuted = state.streamQuality.micMuted,
                                onMicMuted = actions.onMicMuteChange
                            )
                        }
                    )
                }
            }
            ClayNavDock(
                items = clayNavItems,
                selected = dockSelection(state.page),
                onSelect = actions.onPageChange,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    }
}

/**
 * Sculpted clay header: studio identity, a live broadcast pill only while a
 * session is getting started, running or faulted, the build badge and the
 * settings shortcut.
 */
@Composable
private fun ClayTopBar(onSettings: () -> Unit, statusPill: Pair<String, ClayTone>?) {
    val palette = LocalMgsPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clayRaisedModifier(RoundedCornerShape(28.dp), ClayDepth.Medium))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(clayInsetModifier(RoundedCornerShape(18.dp))),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_mgs_clay_mark),
                contentDescription = "Mobile Gaming Streamer",
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "MOBILE GAMING STREAMER",
                color = palette.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.2.sp
            )
            Text(
                text = "YOUR MOBILE STUDIO",
                color = palette.muted,
                fontSize = 9.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        if (statusPill != null) {
            ClayStatusPill(label = statusPill.first, tone = statusPill.second)
            Spacer(Modifier.width(10.dp))
        }
        ClayBuildBadge(MgsVersionName)
        Spacer(Modifier.width(10.dp))
        ClayIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Open settings",
            onClick = onSettings
        )
    }
}

/** Recessed clay badge that shows the current build. */
@Composable
private fun ClayBuildBadge(build: String) {
    val palette = LocalMgsPalette.current
    Column(
        modifier = Modifier
            .then(clayInsetModifier(RoundedCornerShape(14.dp)))
            .padding(horizontal = 11.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = "BUILD",
            color = palette.muted,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Text(
            text = build,
            color = palette.primaryInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

/**
 * The merged STUDIO page: ONE clay segmented control (SCENES | AUDIO) above
 * the section the user chose. Replaces the old two-dock-pages split; both
 * sections keep their full existing screens, so no function is lost by the
 * merge.
 */
@Composable
private fun ClayStudioHub(
    segment: String,
    onSegment: (String) -> Unit,
    scenesContent: @Composable () -> Unit,
    audioContent: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ClayOptionGroup(
            title = "Studio",
            options = listOf("SCENES", "AUDIO"),
            selected = segment,
            onSelect = onSegment
        )
        if (segment == "AUDIO") audioContent() else scenesContent()
    }
}

/**
 * A retired route (redesign phase 4): renders nothing and lands the user
 * on the Live page once. Kept so deep links and process-death restores
 * of old route tokens resolve instead of crashing.
 */
@Composable
private fun RetiredRouteRedirect(onLanded: () -> Unit) {
    LaunchedEffect(Unit) { onLanded() }
}
