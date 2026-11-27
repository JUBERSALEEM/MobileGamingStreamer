package com.jubersaleem.mobilegamingstreamer

// State/action contracts retained from the functional layer, not the removed UI.
import com.jubersaleem.mobilegamingstreamer.capture.*
import com.jubersaleem.mobilegamingstreamer.scene.*
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute

object SettingsRoutes {
    const val ACCOUNTS = "ACCOUNTS"
    const val BROADCAST_MANAGER = "BROADCAST_MANAGER"
    const val APPEARANCE = "APPEARANCE"
    const val ADVANCED = "ADVANCED"
    const val DIAGNOSTICS = "DIAGNOSTICS"
    const val OUTPUT_ENGINEERING = "OUTPUT_ENGINEERING"
}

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
    /** Settings rows straight from the activity's real destination builder. */
    val outputDestinations: List<OutputLayoutDestination> = emptyList(),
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
    /** Appearance: surface material (Clay, Glass or Neumorphism). */
    /** Appearance: colour theme (ProGlass, or a fixed studio palette). */
    /** Appearance: wallpaper, frost blur and neumorphic extrusion. */
    /** Broadcast metadata + presets (local persistence, YouTube title/desc/privacy sent). */
    val broadcastMetadata: BroadcastMetadata = BroadcastMetadata(),
    val metadataPresets: List<MetadataPreset> = emptyList(),
    val activeSceneName: String? = null,
    val sceneStatusLine: String = "—",
    /** Stream tab destination rows (YouTube plus each RTMP record). */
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
    val onDirectTitleChange: (String) -> Unit = {},
    val onDirectPrivacyChange: (String) -> Unit = {},
    val onMicMuteChange: (Boolean) -> Unit = {},
    val onDestinationChange: (StreamDestination) -> Unit = {},
    val onSaveDestination: () -> Unit = {},
    val onAddCustomDestination: (String, String, String) -> Unit = { _, _, _ -> },
    val onUpdateCustomDestination: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    val onDeleteCustomDestination: (String) -> Unit = { _ -> },
    val onToggleCustomDestination: (String, Boolean) -> Unit = { _, _ -> },
    /** Settings: launch the real Google OAuth flow directly. */
    val onYouTubeSignIn: () -> Unit = {},
    val onToggleYouTubeSelection: (Boolean) -> Unit = { _ -> },
    val onToggleYouTubeDualVertical: (Boolean) -> Unit = { _ -> },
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
    /** Appearance: wallpaper, frost blur and neumorphic extrusion. */
    /** Broadcast metadata + presets. */
    val onMetadataChange: (BroadcastMetadata) -> Unit = { _ -> },
    val onSaveMetadataPreset: (String) -> Unit = { _ -> },
    val onApplyMetadataPreset: (String) -> Unit = { _ -> },
    val onDeleteMetadataPreset: (String) -> Unit = { _ -> }
)

data class StreamQualityUiState(
    val profileSupport: Map<String, Boolean> = emptyMap(),
    /** Honest per-combo states for labels. Empty means not probed yet (UNKNOWN). */
    val profileStates: Map<String, CapabilityState> = emptyMap(),
    val bitrateMbps: String = "8",
    val iframeSeconds: String = "2",
    val health: String = StreamHealth.UNKNOWN.name,
    val encoderOk: Boolean = false,
    val senderOk: Boolean = false,
    val networkOk: Boolean = false,
    val droppedVideo: Long = 0L,
    val droppedAudio: Long = 0L,
    val surfaceHint: Boolean = false,
    // N4/N6 dashboard truth (defaults = idle card).
    val outputsLine: String = "",
    val primaryState: String = "IDLE",
    val secondaryState: String = "IDLE",
    val secondaryBitrate: Long = 0L,
    val secondaryHealth: String = StreamHealth.UNKNOWN.name,
    val secondaryDroppedVideo: Long = 0L,
    val secondaryDroppedAudio: Long = 0L,
    val reconnectsPrimary: Int = 0,
    val reconnectsSecondary: Int = 0,
    val requestedBitrate: Int = 0,
    val appliedBitrate: Int = 0,
    val measuredBitrate: Long = 0L,
    val abrEnabled: Boolean = true,
    val abrProof: String = "",
    val micMuted: Boolean = false,
    val outputFps: Int = 0,
    val statsConcurrent: Long = -1L,
    val statsTotal: Long = -1L,
    val statsAt: Long = 0L,
    // Session clock + chat counters (independent lines below).
    val sessionWallStart: Long = 0L,
    val sessionChatYt: Long = 0L,
    val sessionChatTw: Long = 0L,
    val provisioning: Boolean = false,
    val directTitle: String = "ARCSTREAM",
    val directPrivacy: String = "unlisted"
)

data class OutputLayoutDestination(
    val id: String,
    val name: String,
    val initial: String,
    val detail: String,
    val chip: String,
    val chipTone: ArcstreamTone,
    val enabled: Boolean,
    val selectable: Boolean,
    val profile: com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile,
    /** What the current mode would run for this destination. Null when not computed. */
    val selection: com.jubersaleem.mobilegamingstreamer.capture.StreamingSelection? = null
)

enum class ArcstreamTone { Neutral, Primary, Secondary, Success, Warning, Danger, Info, Active, Idle }
