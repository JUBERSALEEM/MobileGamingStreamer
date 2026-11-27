package com.jubersaleem.mobilegamingstreamer

import android.Manifest
import com.jubersaleem.mobilegamingstreamer.destination.DestinationCardsUi
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jubersaleem.mobilegamingstreamer.capture.BitratePolicy
import com.jubersaleem.mobilegamingstreamer.capture.CaptureConsent
import com.jubersaleem.mobilegamingstreamer.capture.CapturePhase
import com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy
import com.jubersaleem.mobilegamingstreamer.capture.DeviceEncoderEvidence
import com.jubersaleem.mobilegamingstreamer.capture.EncoderCapabilityProbe
import com.jubersaleem.mobilegamingstreamer.capture.EncoderEvidenceReader
import com.jubersaleem.mobilegamingstreamer.capture.StreamRequest
import com.jubersaleem.mobilegamingstreamer.capture.StreamingMode
import com.jubersaleem.mobilegamingstreamer.capture.StreamingModeCodec
import com.jubersaleem.mobilegamingstreamer.capture.NetworkMemory
import com.jubersaleem.mobilegamingstreamer.capture.StreamingProfileSelector
import com.jubersaleem.mobilegamingstreamer.capture.MgsMicAccessibilityService
import com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService
import com.jubersaleem.mobilegamingstreamer.capture.ScreenCaptureService
import com.jubersaleem.mobilegamingstreamer.capture.StartupSessionGate
import com.jubersaleem.mobilegamingstreamer.capture.VideoSourcePolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityPolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualitySettings
import com.jubersaleem.mobilegamingstreamer.capture.StreamHealth
import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState
import com.jubersaleem.mobilegamingstreamer.capture.VideoCapabilityGate
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeAuthActivity
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.SilentAuth
import com.jubersaleem.mobilegamingstreamer.chat.UrlConnectionTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import com.jubersaleem.mobilegamingstreamer.direct.CdnProfile
import com.jubersaleem.mobilegamingstreamer.direct.DirectErrors
import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle
import com.jubersaleem.mobilegamingstreamer.direct.DirectProvisioning
import com.jubersaleem.mobilegamingstreamer.direct.DirectQuota
import com.jubersaleem.mobilegamingstreamer.direct.VideoMetadataPlan
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeDirectApi
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlan
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlanCodec
import com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection
import com.jubersaleem.mobilegamingstreamer.destinations.LiveSelectionCodec
import com.jubersaleem.mobilegamingstreamer.destinations.LiveSelectionPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.OutputRef
import com.jubersaleem.mobilegamingstreamer.destinations.PlannedEndpoint
import com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualStreamPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings
import com.jubersaleem.mobilegamingstreamer.overlay.FloatingControlService
import com.jubersaleem.mobilegamingstreamer.scene.ALL_SCENES_COLLECTION_ID
import com.jubersaleem.mobilegamingstreamer.scene.DEFAULT_SCENE_ID
import com.jubersaleem.mobilegamingstreamer.scene.MAX_COLLECTION_NAME_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_SCENE_NAME_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STATIC_OVERLAY_LAYERS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STORED_COLLECTIONS
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STORED_SOURCES
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STORED_SCENES
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STORED_THEMES
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STYLE_BORDER_PX
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STYLE_RADIUS_PX
import com.jubersaleem.mobilegamingstreamer.scene.MAX_STYLE_SHADOW_PX
import com.jubersaleem.mobilegamingstreamer.scene.MAX_TEXT_LAYER_CHARS
import com.jubersaleem.mobilegamingstreamer.scene.SceneCollectionCodec
import com.jubersaleem.mobilegamingstreamer.scene.SceneCollectionStore
import com.jubersaleem.mobilegamingstreamer.scene.SceneExchange
import com.jubersaleem.mobilegamingstreamer.scene.SceneSourceRegistry
import com.jubersaleem.mobilegamingstreamer.scene.SceneConfigCodec
import com.jubersaleem.mobilegamingstreamer.scene.SceneUndoRedo
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerKind
import com.jubersaleem.mobilegamingstreamer.scene.LayerManagerPolicy
import com.jubersaleem.mobilegamingstreamer.scene.DeliveryOutcome
import com.jubersaleem.mobilegamingstreamer.scene.LiveApplyStatus
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerOrg
import com.jubersaleem.mobilegamingstreamer.scene.SceneLiveApply
import com.jubersaleem.mobilegamingstreamer.scene.SceneTemplates
import com.jubersaleem.mobilegamingstreamer.scene.SceneThemes
import com.jubersaleem.mobilegamingstreamer.scene.SourcePickerPolicy
import com.jubersaleem.mobilegamingstreamer.studio.editor.SceneEditorState
import com.jubersaleem.mobilegamingstreamer.studio.editor.decodeEditorSelections
import com.jubersaleem.mobilegamingstreamer.studio.editor.encodeEditorSelections
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioNavState
import com.jubersaleem.mobilegamingstreamer.studio.navigation.SceneStudioRoute
import com.jubersaleem.mobilegamingstreamer.studio.navigation.decodeSceneStudioRoute
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MAX_MARGIN_UI_PX
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MAX_MAX_WIDTH_UI_PX
import com.jubersaleem.mobilegamingstreamer.studio.components.SCENE_LAYER_MIN_MAX_WIDTH_UI_PX
import com.jubersaleem.mobilegamingstreamer.scene.SceneLayerTransform
import com.jubersaleem.mobilegamingstreamer.scene.SceneOverlayAnchor
import com.jubersaleem.mobilegamingstreamer.scene.SceneScaleMode
import com.jubersaleem.mobilegamingstreamer.scene.SceneTextLayerLayout
import com.jubersaleem.mobilegamingstreamer.scene.StreamScene
import com.jubersaleem.mobilegamingstreamer.scene.WidgetMetricsBus
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneCollection
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneSource
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneTheme
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransition
import com.jubersaleem.mobilegamingstreamer.scene.StreamSceneLayer
import com.jubersaleem.mobilegamingstreamer.scene.designOrientationForOutputToken
import com.jubersaleem.mobilegamingstreamer.scene.switchDesignOrientation

class MainActivity : ComponentActivity() {
    // Next-launch crash report (null = none): shown once with COPY.
    private var pendingCrashReport by mutableStateOf<String?>(null)
    private var status by mutableStateOf("Ready to stream")
    private var liveBitrate by mutableStateOf(0L)
    private var page by mutableStateOf("STREAM")
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)
    private var colorPlateId by mutableStateOf(ColorPlateRegistry.DEFAULT_ID)
    private var broadcastMetadata by mutableStateOf(BroadcastMetadata())
    private var metadataPresets by mutableStateOf<List<MetadataPreset>>(emptyList())
    private var showStreamKeyDialog by mutableStateOf(false)
    private var captureActive by mutableStateOf(false)
    private var broadcastActive by mutableStateOf(false)
    private var broadcastStarting by mutableStateOf(false)
    private var notificationsAllowed by mutableStateOf(true)
    private var accessibilityMicEnabled by mutableStateOf(false)
    private var aecActive by mutableStateOf(false)
    private var nsActive by mutableStateOf(false)
    private var voiceOptimizationActive by mutableStateOf(false)
    private var micSource by mutableStateOf(AudioRouteLabels.SOURCE_NONE)
    private var headsetConnected by mutableStateOf(false)
    private var streamAudioMuted by mutableStateOf(false)
    private var audioCaptureActive by mutableStateOf(false)
    private var showAccessibilityDisclosure by mutableStateOf(false)
    // Blank by default. A pre-filled YouTube primary ingest made a Custom RTMP
    // session collide with YouTube's own primary ingest ("More than one
    // ingestion is using the primary URL").
    private var server by mutableStateOf("")
    private var key by mutableStateOf("")
    private var rememberStreamKey by mutableStateOf(true)
    private var destination by mutableStateOf(StreamDestination.NONE)
    private var visualMode by mutableStateOf(VisualQualityMode.STANDARD)
    private var visualCustom by mutableStateOf(VisualQualitySettings())
    private var quality by mutableStateOf("1440p")
    private var fps by mutableStateOf("60")
    private var orientation by mutableStateOf("LANDSCAPE")
    // M2–M7 Phase M workspace state: manual bitrate (profile default
    // until the user picks), I-frame interval, pre-flight support
    // (fail-open until the probe reports), and live telemetry.
    private var streamBitrateMbps by mutableStateOf("8")
    /** Step 2 streaming mode. AUTO by default; read at GO LIVE, never while live. */
    private var streamingMode by mutableStateOf(StreamingMode.AUTO)
    /** Selected configuration per destination for the GO LIVE being resolved. */
    private var liveSelectedProfiles: Map<String, DestinationProfile> = emptyMap()
    /** Platform codec read once per process. Read-only; runs no encoder test. */
    private val encoderEvidence: DeviceEncoderEvidence by lazy { EncoderEvidenceReader.read() }
    private var iframeSeconds by mutableStateOf("2")
    private var profileSupport by mutableStateOf(VideoCapabilityGate.allSupported())
    // Honest per-combo states for labels. UNKNOWN until the probe reports.
    private var profileStates by mutableStateOf(VideoCapabilityGate.unknownStates())
    private var streamHealth by mutableStateOf(StreamHealth.UNKNOWN.name)
    private var telemetryEncoderOk by mutableStateOf(false)
    private var telemetrySenderOk by mutableStateOf(false)
    private var telemetryNetworkOk by mutableStateOf(false)
    private var telemetryDroppedVideo by mutableStateOf(0L)
    private var telemetryDroppedAudio by mutableStateOf(0L)
    private var telemetrySurfaceHint by mutableStateOf(false)
    // N4/N6 session dashboard state (every publish carries these).
    private var outputsLine by mutableStateOf("")
    private var primaryState by mutableStateOf("IDLE")
    private var secondaryState by mutableStateOf("IDLE")
    private var secondaryBitrate by mutableStateOf(0L)
    private var secondaryHealth by mutableStateOf(StreamHealth.UNKNOWN.name)
    private var secondaryDroppedVideo by mutableStateOf(0L)
    private var secondaryDroppedAudio by mutableStateOf(0L)
    private var reconnectsPrimary by mutableStateOf(0)
    private var reconnectsSecondary by mutableStateOf(0)
    private var requestedBitrate by mutableStateOf(0)
    private var appliedBitrate by mutableStateOf(0)
    private var measuredBitrate by mutableStateOf(0L)
    private var abrEnabled by mutableStateOf(true)
    /** Dashboard statistics cadence label (quota-optimization task). */
    private var statsModeLabel by mutableStateOf(
        com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry.StatsMode.NORMAL.label
    )
    private var abrProof by mutableStateOf("")
    private var micMuted by mutableStateOf(false)
    private var outputFps by mutableStateOf(0)
    private var sessionWallStart by mutableStateOf(0L)
    private var statsConcurrent by mutableStateOf(-1L)
    private var statsTotal by mutableStateOf(-1L)
    private var statsLikes by mutableStateOf(-1L)
    private var statsAt by mutableStateOf(0L)
    private var directPhase by mutableStateOf(com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE)
    private var directPhaseDetail by mutableStateOf("")
    private var directLiveConfirmed by mutableStateOf(false)
    private var sessionChatYt by mutableStateOf(0L)
    private var sessionChatTw by mutableStateOf(0L)
    // N3 provisioning state (per GO LIVE; the RTMP key inside
    // [provisioned] is memory-only and cleared after handoff).
    private var provisioning by mutableStateOf(false)
    private var directTitle by mutableStateOf("Mobile Gaming Streamer")
    private var directPrivacy by mutableStateOf("unlisted")
    private var provisionThread: Thread? = null
    @Volatile private var provisionCancelled = false
    private var provisioned: DirectProvisioning.Provisioned? = null
    // P1 startup-session gate: every GO LIVE mints a generation; STOP
    // cancels it so late provisioning/consent completions are ignored
    // instead of launching a session the user already stopped.
    private val startupGate = StartupSessionGate()

    /**
     * GO LIVE hit a missing grant and opened the Google UI. When the
     * activity resumes with a grant (one-shot GO LIVE), provisioning
     * resumes by itself; without this the user had to find the Stream
     * page and tap GO LIVE again even though they had just finished
     * exactly the sign-in it asked for.
     */
    @Volatile private var awaitingYouTubeGrant = false

    /** One resume-wait at a time (resume can fire more than once). */
    @Volatile private var goLiveResumeArmed = false

    // P0 diagnostics: whether THIS GO LIVE attempt actually dispatched
    // ACTION_START to the RTMP service. Persisted with the failure
    // record so "RTMP failed" is never claimed when the app failed
    // before dispatching the start action.
    private var lastGoLiveStartDispatched = false
    private var startupToken = 0L
    // Part A/E destination store: custom RTMP records (keys in vault
    // slots) plus the multi-select GO LIVE selection, migrated once
    // from the legacy single server/key setup.
    private var customDestinations by mutableStateOf(listOf<CustomRtmpDestination>())
    private var liveSelection by mutableStateOf(LiveSelection())
    /**
     * Bumped while the Stream page is showing so the GO LIVE gate
     * re-derives from LIVE auth truth. Before this, canGoLive /
     * goLiveBlockReason were computed only when some unrelated
     * mutable state changed: after a successful Google sign-in the
     * button stayed disabled with "Link your YouTube account first"
     * until the user happened to change something — the exact
     * "login doesn't connect / GO LIVE stays blocked" symptom.
     */
    private var authGateTick by mutableStateOf(0)
    /** Bumped after the Dual-stream vertical settings change, to recompose the UI. */
    private var dualVerticalTick by mutableStateOf(0)
    private var audioMode by mutableStateOf("BALANCED")
    private var pendingLive by mutableStateOf(false)
    private var pendingReauth by mutableStateOf(false)
    private var capturePhase by mutableStateOf(CapturePhase.NOT_STARTED.name)
    private var waitingForOverlayPermission = false
    /**
     * URGENT regression fix: set when the overlay ask was DEFERRED because
     * the streaming startup owned the UI. The ask runs once, only when the
     * flow has settled — never during a pending startup.
     */
    private var floatingAskDeferred = false
    /**
     * Interactive Google sign-in rounds opened by THIS startup generation.
     * The pure bound (GoLiveAuthContinuation.MAX_INTERACTIVE_ROUNDS = 1)
     * is what kills the silent open-activity/resume/restart loop.
     */
    private var interactiveAuthRounds = 0
    private var lastAnnouncedKind = BroadcastStatusKind.STANDBY
    private var scenes by mutableStateOf(listOf<StreamScene>())
    private var sceneTransition by mutableStateOf(SceneTransition.DEFAULT)
    private var activeSceneId by mutableStateOf<String?>(null)
    // R1: the studio route is the single source of editing truth
    // (see docs/SCENE_STUDIO_FILE_ARCHITECTURE.md).
    private var studioNav = SceneStudioNavState()
    private var sceneRoute by mutableStateOf<SceneStudioRoute>(SceneStudioRoute.Home)
    private val editorState = SceneEditorState()
    /** Dock + legal pages restorable across process death. The dock is three
     * items (Live, Studio, Settings); the Studio page answers to both of its
     * segment tokens ("SCENES"/"AUDIO"). "TOOLS"/"STUDIO" were retired dead
     * routes, so a restore carrying them falls back to the default page. */
    private val knownStudioPages = setOf(
        "STREAM", "SCENES", "AUDIO", "SETTINGS",
        "ABOUT", "TERMS", "PRIVACY", "ACCOUNTS"
    )
    private var sceneDeleteTargetId by mutableStateOf<String?>(null)
    private var sceneError by mutableStateOf<String?>(null)
    private var sceneCollections by mutableStateOf(listOf<StreamSceneCollection>())
    private var activeCollectionId by mutableStateOf(ALL_SCENES_COLLECTION_ID)
    private var defaultCollectionId by mutableStateOf(ALL_SCENES_COLLECTION_ID)
    private var collectionDeleteTargetId by mutableStateOf<String?>(null)
    private var videoPaused by mutableStateOf(false)
    private var pendingImageSceneId: String? = null
    private var pendingVideoSceneId: String? = null
    private var pendingVideoReplaceLayerId: String? = null
    private val videoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onVideoPicked(uri)
    }
    private var pendingImageReplaceLayerId: String? = null
    private var sceneSources by mutableStateOf(listOf<StreamSceneSource>())
    private var sceneThemes by mutableStateOf(listOf<StreamSceneTheme>())
    /**
     * K8 last-pushed delivery encoding (null = nothing pushed, or
     * the pushed scene had no streamable layers). Compared against
     * the staged encoding for the push-live status; the only
     * writers are the GO LIVE handoff, the H8 switch push, and
     * the staged push — edits never touch it.
     */
    private var liveSceneEncoding by mutableStateOf<String?>(null)
    /**
     * R9 delivery flight: a push/switch is sent (pending bytes held)
     * until the service ack resolves it — APPLIED confirms the bytes
     * as the delivery truth, FAILED keeps last-good and re-arms.
     */
    private var pushLiveInFlight by mutableStateOf(false)
    private var pendingPushEncoding: String? = null
    private var lastPushOutcome by mutableStateOf<DeliveryOutcome?>(null)
    private var lastPushOutcomeEncoding by mutableStateOf<String?>(null)
    private var sourceDeleteTargetId by mutableStateOf<String?>(null)
    private var pendingCreateSourceKind: SceneLayerKind? = null
    private var pendingSourceMediaId: String? = null
    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onImagePicked(uri)
    }
    /** K10: held between file read and IMPORT confirmation (null = no pending import). */
    private var pendingImportPreview by mutableStateOf<SceneExchange.ImportPreview?>(null)
    private val exportPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            onExportTargetPicked(uri)
        }
    private val importPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onImportFilePicked(uri)
    }

    private val broadcastStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != RtmpBroadcastService.ACTION_STATUS) return
            broadcastActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
            status = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE) ?: status
            liveBitrate = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_BITRATE, 0L)
            aecActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_AEC, false)
            nsActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_NS, false)
            voiceOptimizationActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_VOICE, false)
            micSource = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_SOURCE, AudioRouteLabels.SOURCE_NONE)
            headsetConnected = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_HEADSET, false)
            streamAudioMuted = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_STREAM_MUTED, false)
            videoPaused = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_VIDEO_PAUSED, false)
            audioCaptureActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_CAPTURE, false)
            capturePhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_CAPTURE_STATE) ?: capturePhase
            // M6 telemetry (measured values; every publish carries them).
            streamHealth = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_HEALTH) ?: streamHealth
            telemetryEncoderOk = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_ENCODER_OK, false)
            telemetrySenderOk = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_SENDER_OK, false)
            telemetryNetworkOk = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_NETWORK_OK, false)
            telemetryDroppedVideo = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_DROPPED_VIDEO, 0L)
            telemetryDroppedAudio = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_DROPPED_AUDIO, 0L)
            telemetrySurfaceHint = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_SURFACE_HINT, false)
            // N4/N6 dashboard truth (every publish carries them).
            outputsLine = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_LINE) ?: outputsLine
            primaryState = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_PRIMARY_STATE) ?: primaryState
            secondaryState = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_STATE) ?: secondaryState
            secondaryBitrate = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_BITRATE, 0L)
            secondaryHealth = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_HEALTH) ?: secondaryHealth
            secondaryDroppedVideo = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_DROPPED_VIDEO, 0L)
            secondaryDroppedAudio = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_DROPPED_AUDIO, 0L)
            reconnectsPrimary = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_RECONNECTS_PRIMARY, 0)
            reconnectsSecondary = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_RECONNECTS_SECONDARY, 0)
            requestedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_REQUESTED_BITRATE, 0)
            appliedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_APPLIED_BITRATE, 0)
            measuredBitrate = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_MEASURED_BITRATE, 0L)
            abrProof = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_ABR_PROOF) ?: abrProof
            micMuted = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_MUTED, false)
            outputFps = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_FPS, 0)
            sessionWallStart = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START, 0L)
            statsConcurrent = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_CONCURRENT, -1L)
            statsTotal = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_TOTAL, -1L)
            statsLikes = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_LIKES, -1L)
            statsAt = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_AT, 0L)
            directPhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE)
                ?: directPhase
            directPhaseDetail = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL)
                ?: directPhaseDetail
            directLiveConfirmed = intent.getBooleanExtra(
                RtmpBroadcastService.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED,
                directLiveConfirmed
            )
            // Exact per-provider chat counts (same process, same
            // manager the overlay reads — refreshed each tick).
            try {
                val counts = ChatManagerHolder.get(this@MainActivity).sessionMessageCounts()
                sessionChatYt = counts[ChatProviderId.YOUTUBE] ?: 0L
                sessionChatTw = counts[ChatProviderId.TWITCH] ?: 0L
            } catch (_: Exception) {
            }
            broadcastStarting = !broadcastActive && isStartingBroadcastMessage(status)
            // K8: a fully stopped session drops the last-pushed
            // encoding (kept while starting — the GO LIVE handoff
            // is already the delivery truth).
            if (!broadcastActive && !broadcastStarting) {
                liveSceneEncoding = null
                // R9: a stop also sinks any flight (the session it
                // targeted is gone) and its outcome.
                pushLiveInFlight = false
                pendingPushEncoding = null
                lastPushOutcome = null
                lastPushOutcomeEncoding = null
                if (directPhase != com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.COMPLETED &&
                    directPhase != com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED
                ) {
                    directPhase = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
                    directPhaseDetail = ""
                    directLiveConfirmed = false
                }
            }
            // R9 ack: exactly one pending delivery resolves per ack.
            // APPLIED confirms the bytes as the truth; FAILED keeps
            // last-good (liveSceneEncoding untouched) and re-arms.
            val delivery = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DELIVERY)
            if (delivery != null && pushLiveInFlight) {
                pushLiveInFlight = false
                lastPushOutcomeEncoding = pendingPushEncoding
                pendingPushEncoding = null
                if (delivery == RtmpBroadcastService.DELIVERY_APPLIED) {
                    liveSceneEncoding = lastPushOutcomeEncoding
                    lastPushOutcome = DeliveryOutcome.APPLIED
                } else if (delivery == RtmpBroadcastService.DELIVERY_FAILED) {
                    lastPushOutcome = DeliveryOutcome.FAILED
                    sceneError = "Live apply failed — keeping the last-good stream."
                }
            }
            val kind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
            if (kind != lastAnnouncedKind) {
                lastAnnouncedKind = kind
                window.decorView?.announceForAccessibility(broadcastAnnouncement(kind, status))
            }
        }
    }

    private fun restoreBroadcastState() {
        val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
        val savedActive = prefs.getBoolean(RtmpBroadcastService.KEY_ACTIVE, false)
        val heartbeat = prefs.getLong(RtmpBroadcastService.KEY_HEARTBEAT, 0L)
        val sessionFresh = heartbeat > 0L && System.currentTimeMillis() - heartbeat <= 8_000L
        broadcastActive = savedActive && sessionFresh
        broadcastStarting = false
        status = if (savedActive && !sessionFresh) {
            prefs.edit().putBoolean(RtmpBroadcastService.KEY_ACTIVE, false).putLong(RtmpBroadcastService.KEY_BITRATE, 0L).apply()
            "Previous broadcast ended unexpectedly"
        } else {
            prefs.getString(RtmpBroadcastService.KEY_MESSAGE, "Ready to stream") ?: "Ready to stream"
        }
        liveBitrate = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_BITRATE, 0L) else 0L
        capturePhase = if (broadcastActive) {
            prefs.getString(RtmpBroadcastService.KEY_CAPTURE_STATE, CapturePhase.ACTIVE.name)
                ?: CapturePhase.ACTIVE.name
        } else {
            CapturePhase.NOT_STARTED.name
        }
        // M6: last-known telemetry while the UI recreates (idle when stopped).
        streamHealth = if (broadcastActive) {
            prefs.getString(RtmpBroadcastService.KEY_HEALTH, StreamHealth.UNKNOWN.name)
                ?: StreamHealth.UNKNOWN.name
        } else {
            StreamHealth.UNKNOWN.name
        }
        telemetryEncoderOk = broadcastActive && prefs.getBoolean(RtmpBroadcastService.KEY_ENCODER_OK, false)
        telemetrySenderOk = broadcastActive && prefs.getBoolean(RtmpBroadcastService.KEY_SENDER_OK, false)
        telemetryNetworkOk = broadcastActive && prefs.getBoolean(RtmpBroadcastService.KEY_NETWORK_OK, false)
        telemetryDroppedVideo = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_DROPPED_VIDEO, 0L) else 0L
        telemetryDroppedAudio = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_DROPPED_AUDIO, 0L) else 0L
        telemetrySurfaceHint = broadcastActive && prefs.getBoolean(RtmpBroadcastService.KEY_SURFACE_HINT, false)
        // N4/N6: last-known dashboard truth while the UI recreates.
        outputsLine = if (broadcastActive) prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_LINE, "").orEmpty() else ""
        primaryState = prefs.getString(RtmpBroadcastService.KEY_PRIMARY_STATE, "IDLE") ?: "IDLE"
        secondaryState = prefs.getString(RtmpBroadcastService.KEY_SECONDARY_STATE, "IDLE") ?: "IDLE"
        // P0: activity-side Direct phase truth survives process
        // recreation — a FAILED GO LIVE must never come back as IDLE
        // after the user reopens the app.
        directPhase = prefs.getString(
            RtmpBroadcastService.KEY_DIRECT_PHASE,
            com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        ) ?: com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        directPhaseDetail = prefs.getString(RtmpBroadcastService.KEY_DIRECT_DETAIL, "").orEmpty()
        secondaryBitrate = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_BITRATE, 0L) else 0L
        secondaryHealth = prefs.getString(RtmpBroadcastService.KEY_SECONDARY_HEALTH, StreamHealth.UNKNOWN.name)
            ?: StreamHealth.UNKNOWN.name
        secondaryDroppedVideo = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_VIDEO, 0L) else 0L
        secondaryDroppedAudio = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_AUDIO, 0L) else 0L
        reconnectsPrimary = if (broadcastActive) prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_PRIMARY, 0) else 0
        reconnectsSecondary = if (broadcastActive) prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_SECONDARY, 0) else 0
        requestedBitrate = if (broadcastActive) prefs.getInt(RtmpBroadcastService.KEY_REQUESTED_BITRATE, 0) else 0
        appliedBitrate = if (broadcastActive) prefs.getInt(RtmpBroadcastService.KEY_APPLIED_BITRATE, 0) else 0
        measuredBitrate = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_MEASURED_BITRATE, 0L) else 0L
        abrProof = if (broadcastActive) prefs.getString(RtmpBroadcastService.KEY_ABR_PROOF, "").orEmpty() else ""
        micMuted = broadcastActive && prefs.getBoolean(RtmpBroadcastService.KEY_MIC_MUTED, false)
        outputFps = if (broadcastActive) prefs.getInt(RtmpBroadcastService.KEY_OUTPUT_FPS, 0) else 0
        sessionWallStart = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_SESSION_WALL_START, 0L) else 0L
        statsConcurrent = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_STATS_CONCURRENT, -1L) else -1L
        statsTotal = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_STATS_TOTAL, -1L) else -1L
        statsLikes = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_STATS_LIKES, -1L) else -1L
        statsAt = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_STATS_AT, 0L) else 0L
        // Seed the announcement tracker silently so a cold start never speaks.
        lastAnnouncedKind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    override fun onStart() {
        super.onStart()
        restoreBroadcastState()
        val filter = IntentFilter(RtmpBroadcastService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(broadcastStatusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(broadcastStatusReceiver, filter)
        // Keep the GO LIVE gate live while the Stream page is open:
        // a sign-in that completed in another activity (or in the
        // overlay) must unblock GO LIVE here within a second, without
        // waiting for an unrelated state change.
        authGateTickerStopped = false
        authGateTicker = Thread({
            while (!authGateTickerStopped) {
                try {
                    Thread.sleep(AUTH_GATE_TICK_MS)
                    runOnUiThread {
                        try {
                            authGateTick += 1
                        } catch (_: Exception) {
                        }
                    }
                } catch (_: InterruptedException) {
                    return@Thread
                } catch (_: Exception) {
                    return@Thread
                }
            }
        }, "MGS-AuthGate").apply { isDaemon = true; start() }
    }

    @Volatile private var authGateTickerStopped = false
    private var authGateTicker: Thread? = null

    private companion object {
        // P0 GO-LIVE diagnostics: the last startup failure, persisted so
        // process recreation keeps the evidence (stage, reason, whether
        // ACTION_START was ever dispatched). No secrets — reason strings
        // are user-facing status lines, never tokens or keys.
        private const val KEY_LAST_GO_LIVE_FAIL_STAGE = "last_go_live_fail_stage"
        private const val KEY_LAST_GO_LIVE_FAIL_REASON = "last_go_live_fail_reason"
        private const val KEY_LAST_GO_LIVE_FAIL_DISPATCHED = "last_go_live_fail_dispatched"
        /** Gate refresh cadence while the activity is shown (cheap reads only). */
        const val AUTH_GATE_TICK_MS = 1_500L

        /** How long a returning GO LIVE waits for the grant handoff. */
        const val GRANT_RESUME_WAIT_MS = 20_000L
        const val GRANT_RESUME_POLL_MS = 200L
    }

    override fun onStop() {
        authGateTickerStopped = true
        try { authGateTicker?.interrupt() } catch (_: Exception) { }
        authGateTicker = null
        try { unregisterReceiver(broadcastStatusReceiver) } catch (_: IllegalArgumentException) { }
        super.onStop()
    }

    override fun onDestroy() {
        // A provisioning round must never outlive the activity: cancel
        // it so no stale handoff can fire after recreation.
        startupGate.cancel()
        provisionCancelled = true
        try {
            provisionThread?.interrupt()
        } catch (_: Exception) { }
        provisionThread = null
        super.onDestroy()
    }

    /** Copy the pending crash report (writing the clipboard needs no permission). */
    private fun copyCrashReport() {
        val report = pendingCrashReport ?: return
        try {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(
                android.content.ClipData.newPlainText("MGS crash report", report)
            )
            status = "Crash report copied — paste it to the developer"
        } catch (_: Exception) {
            status = "Couldn't copy the crash report"
        }
    }

    /**
     * P1 STOP-before-service: cancel the startup generation FIRST so
     * late provisioning/consent completions are ignored, sink the
     * startup state, then stop any live session. Works while
     * provisioning, while the consent picker is open, and mid-session.
     */
    private fun onStopLive() {
        CrashCapture.crumb(this, "stop requested")
        startupGate.cancel()
        provisionCancelled = true
        // Regression hardening: a STOP during the interactive sign-in must
        // also sink the pending grant wait — the resume handler must never
        // restart the flow after the user stopped it.
        awaitingYouTubeGrant = false
        try {
            provisionThread?.interrupt()
        } catch (_: Exception) { }
        provisionThread = null
        provisioned = null
        provisioning = false
        pendingLive = false
        broadcastStarting = false
        RtmpBroadcastService.requestStop(this)
        status = BroadcastStatusMessages.STOPPED
    }

    override fun onResume() {
        super.onResume()
        accessibilityMicEnabled = MgsMicAccessibilityService.isEnabled(this)
        resumeProvisioningIfGrantArrived()
        if (waitingForOverlayPermission) {
            waitingForOverlayPermission = false
            // URGENT regression fix: the overlay return may NOT overwrite
            // the primary streaming stage. While the startup flow is
            // mid-flight the decision only arms (or defers) silently —
            // the user keeps seeing the actual provisioning status.
            val pending = provisioning || broadcastStarting || pendingLive ||
                awaitingYouTubeGrant || pendingReauth
            val decision = FloatingAskPolicy.decideOnResume(
                overlayGranted = Settings.canDrawOverlays(this),
                startupPending = pending
            )
            if (decision.action == FloatingAskPolicy.Action.ARM) {
                try {
                    startService(Intent(this, FloatingControlService::class.java).setAction(FloatingControlService.ACTION_ARM))
                } catch (_: Exception) {
                }
                if (decision.mayWriteStatus) {
                    status = "Floating controls armed — they appear the moment the stream starts"
                }
            } else if (decision.mayWriteStatus) {
                status = "Floating bubble permission was not granted"
            }
        } else if (floatingAskDeferred) {
            // A deferred ask (permission was missing mid-startup) runs once
            // the flow settles and the app is foreground again — never
            // during a pending startup.
            val settledNow = !(provisioning || broadcastStarting || pendingLive ||
                awaitingYouTubeGrant || pendingReauth)
            if (settledNow) {
                floatingAskDeferred = false
                if (!Settings.canDrawOverlays(this)) {
                    status = "Allow \"Display over other apps\" to see the floating " +
                        "controls — open Settings → Floating controls to enable them."
                }
            }
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = it
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchProjectionConsent()
        else {
            startupGate.cancel()
            pendingLive = false
            broadcastStarting = false
            provisioned = null
            status = "Audio permission is required for microphone or eligible game-audio capture"
            // P0: the Direct phase must record the failure — the old
            // code left a YouTube GO LIVE showing PROVISIONING forever.
            applyDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                    directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.MicDenied
                )
            )
        }
    }

    private val projectionPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) {
            if (pendingReauth) {
                // Denied reauth: the service sticks the need-for-action
                // state (same string — the broadcast confirms it); the
                // local set covers the stop-raced-denial window.
                pendingReauth = false
                status = CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE
                RtmpBroadcastService.notifyCaptureReauthDenied(this)
            } else {
                status = "Screen sharing permission was not granted"
                CrashCapture.crumb(this, "consent denied")
                startupGate.cancel()
                pendingLive = false
                broadcastStarting = false
                // A denied consent sinks the provisioned endpoint with
                // it (a fresh GO LIVE provisions fresh — no stale keys
                // linger in memory).
                provisioned = null
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.ConsentDenied
                    )
                )
            }
            return@registerForActivityResult
        }
        if (pendingReauth) {
            pendingReauth = false
            if (!broadcastActive) {
                status = "Broadcast ended — tap GO LIVE for a fresh session"
                return@registerForActivityResult
            }
            status = CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE
            RtmpBroadcastService.requestCaptureReauth(this, result.resultCode, data)
        } else if (pendingLive) {
            // P1: a STOP that raced consent sinks this completion —
            // no session may launch after the user cancelled.
            if (!startupGate.isCurrent(startupToken)) {
                pendingLive = false
                broadcastStarting = false
                provisioned = null
                status = BroadcastStatusMessages.STOPPED
                CrashCapture.crumb(this, "stale consent ignored")
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.StoppedBeforeStart
                    )
                )
                return@registerForActivityResult
            }
            CrashCapture.crumb(this, "consent granted")
            // N3/N4/Part E handoff: the YouTube leg (when selected)
            // travels on the provisioned endpoint (memory-only; the
            // field clears the moment the intent is built), custom
            // legs on their server + vault key. Ordered outputs map
            // to primary/secondary/extras; single/dual selections
            // reproduce the historical handoff exactly.
            val selection = currentLiveSelection()
            val outputs = planOutputs(selection)
            val direct = if (selection.youtube) provisioned else null
            val manualUrl = server.trimEnd('/') + "/" + key.trim()
            val primaryOutput = outputs.firstOrNull()
            val primaryUrl = when {
                direct != null && primaryOutput?.isYouTube == true -> direct.rtmpUrl
                primaryOutput != null -> customOutputUrl(primaryOutput) ?: manualUrl
                else -> manualUrl
            }
            val secondOutput = outputs.getOrNull(1)?.takeIf { !it.isYouTube }
            val secondUrl = secondOutput?.let { customOutputUrl(it) }
            val extraPairs = outputs.drop(2).filter { !it.isYouTube }.mapNotNull { output ->
                customOutputUrl(output)?.let { it to output.label }
            }
            // Part B: each destination's OWN profile decides the output,
            // and the plan refuses a combination this engine genuinely
            // cannot honour (one shared encoder). The plan's profile —
            // not a global setting — drives the encoder intent below.
            // Route FIRST. Each distinct output profile gets its own pipeline,
            // fed by one shared capture owner. Only a selection where every
            // destination wants the same output uses the one-encoder plan.
            // A refusal names the destination and what must change.
            // Phase 3: each endpoint is resolved ONCE, from the same sources
            // the primary/secondary/extra extras use, so the v2 plan can never
            // disagree with them.
            val liveRouting = resolveDestinationPlan(
                outputs = outputs,
                directRtmpUrl = direct?.rtmpUrl,
                manualUrl = manualUrl
            )
            val routed = liveRouting.routed
            routed.refusal?.let { refusal ->
                status = refusal.describe()
                CrashCapture.crumb(this, "output routing refused")
                broadcastStarting = false
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.RoutingRefused(status)
                    )
                )
                startupGate.cancel()
                return@registerForActivityResult
            }
            val independent = routed.usesIndependentPipelines
            val plan: LiveOutputPlan? = if (independent) null else resolveOutputPlan(outputs)
            if (!independent && plan == null) {
                // resolveOutputPlan already set an actionable status line.
                broadcastStarting = false
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.RoutingRefused(status)
                    )
                )
                // Kill the startup token so a later consent completion
                // cannot resurrect this refused session.
                startupGate.cancel()
                return@registerForActivityResult
            }
            // The scalar extras only feed the shared path. A pipelined session
            // is driven entirely by the v2 plan, so they carry the first
            // destination's values for display and are never used to encode.
            val scalarProfile = plan?.encoderProfile ?: routed.bound.first().profile
            val v2Plan = liveRouting.decoded
            val liveIntent = Intent(this, RtmpBroadcastService::class.java).apply {
                action = RtmpBroadcastService.ACTION_START
                putExtra(RtmpBroadcastService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(RtmpBroadcastService.EXTRA_RESULT_DATA, data)
                putExtra(RtmpBroadcastService.EXTRA_STREAM_URL, primaryUrl)
                putExtra(RtmpBroadcastService.EXTRA_QUALITY, plan?.qualityIntent() ?: scalarProfile.quality)
                putExtra(RtmpBroadcastService.EXTRA_FPS, plan?.fpsIntent() ?: scalarProfile.fps)
                // M3/M4: manual workspace selections (service clamps both).
                // Step 2: the shared encoder runs the SELECTED configuration's bitrate,
                // the same value the summary shows. The global manual field no longer
                // overrides it, so the summary and the stream cannot disagree.
                putExtra(
                    RtmpBroadcastService.EXTRA_STREAM_BITRATE,
                    (routed.sharedProfile?.effectiveVideoBitrateKbps() ?: 0) * 1_000
                )
                putExtra(
                    RtmpBroadcastService.EXTRA_IFRAME_SECONDS,
                    iframeSeconds.toIntOrNull() ?: 0
                )
                putExtra(
                    RtmpBroadcastService.EXTRA_ORIENTATION,
                    plan?.orientationIntent()
                        ?: if (scalarProfile.orientation == OutputOrientation.PORTRAIT) "PORTRAIT" else "LANDSCAPE"
                )
                // Stage 0: the service CONSUMES this (live output plan
                // codec v1) and derives the encoder input from it, so
                // there is one authoritative plan instead of a prose
                // string plus three unverified scalars.
                // Phase 3 (plan v2): the SAME selection, additionally
                // carrying each destination's endpoint and its route, so
                // the service can start the right engine per destination
                // instead of inferring everything from scalars. The v1
                // extra is kept: the service reads v2 first and falls
                // back, so an older build of either side still works.
                // v1 describes ONE shared encoder. A pipelined session has none,
                // so it is omitted and the v2 plan below is authoritative.
                plan?.let {
                    putExtra(RtmpBroadcastService.EXTRA_OUTPUT_PLAN, LiveOutputPlanCodec.encode(it))
                }
                putExtra(
                    RtmpBroadcastService.EXTRA_OUTPUT_PLAN_V2,
                    DestinationPlanCodec.encode(v2Plan)
                )
                putExtra(RtmpBroadcastService.EXTRA_AUDIO_MODE, audioMode)
                // H2 scene seam: an explicit launch-intent extra (default
                // false) selects the compositor for device validation via
                // `am start ... --ez scene_source true`. The H5 editor path
                // below activates the same seam only with a valid scene;
                // normal launches omit both, keeping the ScreenSource
                // production path identical.
                val adbSceneSource =
                    getIntent().getBooleanExtra(RtmpBroadcastService.EXTRA_SCENE_SOURCE, false)
                // R4/K6: bake the GO LIVE output orientation's
                // placements (AUTO/unknown falls back to the design
                // list inside the codec). K8: null = the service
                // keeps its ScreenSource default — a scene failure
                // aborts the scene, never the GO LIVE.
                val sceneConfig = try {
                    SceneConfigCodec.activeSceneEncoding(
                        scenes, activeSceneId, sceneSources,
                        designOrientationForOutputToken(orientation)
                    )
                } catch (_: Exception) {
                    null
                }
                // P3: explicit means EXPLICIT (the ADB override only).
                // A delivered scene encoding is not a compositor
                // request — the service policy decides (edited scene
                // → compositor, pristine Starter → direct). The old
                // `|| sceneConfig != null` forced SceneSource on
                // every GO LIVE and bypassed the policy entirely.
                putExtra(
                    RtmpBroadcastService.EXTRA_SCENE_SOURCE,
                    adbSceneSource
                )
                // H3 text layer: forwarded content (absent/null = no overlay).
                putExtra(RtmpBroadcastService.EXTRA_SCENE_TEXT,
                    getIntent().getStringExtra(RtmpBroadcastService.EXTRA_SCENE_TEXT))
                // H4 second overlay: forwarded content (absent/null = no layer).
                putExtra(RtmpBroadcastService.EXTRA_SCENE_TEXT2,
                    getIntent().getStringExtra(RtmpBroadcastService.EXTRA_SCENE_TEXT2))
                // H5 scene delivery: encoded active scene for the service
                // (parsed through the pure codec + H4 validation there).
                // Omitted on the legacy ADB path, which keeps H2/H3/H4
                // extras behavior as the validation override.
                if (!adbSceneSource && sceneConfig != null) {
                    putExtra(RtmpBroadcastService.EXTRA_SCENE_CONFIG, sceneConfig)
                }
                // K8: the handoff is the delivery truth going forward
                // (null = the service keeps its ScreenSource default).
                liveSceneEncoding = sceneConfig
                // P3: the pristine-default flag travels with the scene
                // encoding (untouched Starter = capture-only intent).
                val defaultSceneEncoding = try {
                    SceneConfigCodec.activeSceneEncoding(
                        listOf(SceneConfigCodec.defaultScene()),
                        DEFAULT_SCENE_ID,
                        sceneSources,
                        designOrientationForOutputToken(orientation)
                    )
                } catch (_: Exception) {
                    null
                }
                putExtra(
                    RtmpBroadcastService.EXTRA_SCENE_PRISTINE_DEFAULT,
                    VideoSourcePolicy.isPristineDefaultEncoding(sceneConfig, defaultSceneEncoding)
                )
                // N3/N4/N6/Part E handoff: secondary URL + labels,
                // extra outputs, governor switch, provisioned ids
                // (broadcast id doubles as the stats video id when no
                // explicit one exists).
                if (secondOutput != null && secondUrl != null) {
                    putExtra(RtmpBroadcastService.EXTRA_SECONDARY_STREAM_URL, secondUrl)
                    putExtra(RtmpBroadcastService.EXTRA_SECONDARY_LABEL, secondOutput.label)
                }
                if (extraPairs.isNotEmpty()) {
                    putStringArrayListExtra(
                        RtmpBroadcastService.EXTRA_EXTRA_STREAM_URLS,
                        ArrayList(extraPairs.map { it.first })
                    )
                    putStringArrayListExtra(
                        RtmpBroadcastService.EXTRA_EXTRA_LABELS,
                        ArrayList(extraPairs.map { it.second })
                    )
                }
                putExtra(
                    RtmpBroadcastService.EXTRA_PRIMARY_LABEL,
                    primaryOutput?.label ?: if (direct != null) "YouTube" else "Manual RTMP"
                )
                putExtra(RtmpBroadcastService.EXTRA_ABR_ENABLED, abrEnabled)
                if (direct != null) {
                    putExtra(RtmpBroadcastService.EXTRA_DIRECT_BROADCAST_ID, direct.broadcastId)
                    // Explicit stats video source (shared-ID with the
                    // broadcast by API definition; the service keeps
                    // the broadcast id as the documented fallback).
                    putExtra(RtmpBroadcastService.EXTRA_DIRECT_VIDEO_ID, direct.videoId)
                }
            }
            // The provisioned key material leaves memory with the
            // handoff (the running session owns its copy now).
            provisioned = null
            CrashCapture.crumb(this, "handoff built outputs=" + outputs.size)
            try {
                startForegroundService(liveIntent)
                // A user-initiated GO LIVE must always restore the floating controls,
                // including during encoder preparation or RTMP connection failures.
                // ACTION_SHOW clears any previous drag-to-dismiss preference.
                if (Settings.canDrawOverlays(this)) {
                    startService(
                        Intent(this, FloatingControlService::class.java)
                            .setAction(FloatingControlService.ACTION_SHOW)
                    )
                }
                broadcastActive = false
                broadcastStarting = true
                status = "Starting stream service • preparing encoders"
                // P0 diagnostics: the start action WAS dispatched — any
                // later failure is the service's to report (encoder,
                // RTMP connect), never a phantom "provisioning failed".
                lastGoLiveStartDispatched = true
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.StartDispatched
                    )
                )
            } catch (error: Exception) {
                broadcastStarting = false
                status = "Could not start streaming service: ${error.message ?: error.javaClass.simpleName}"
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.ServiceStartFailed(status)
                    )
                )
            }
            pendingLive = false
        } else {
            // The capture test creates its own VirtualDisplay. A broadcast owns the
            // session's single capture, so the test must never run beside it.
            if (broadcastActive || broadcastStarting) {
                status = "Capture test not started: a broadcast is running. Stop it first."
                return@registerForActivityResult
            }
            val testIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            startForegroundService(testIntent)
            captureActive = true
            status = "H.264 capture test running"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A crash report left by the previous process shows once (COPY
        // lets it leave the phone with no PC involved).
        pendingCrashReport = CrashCapture.pendingReport(this)
        // H5 scenes: persisted source of truth, reloaded on every create
        // (including Activity recreation); mutations write through.
        val stored = ScenePrefsStore.load(this)
        scenes = stored.scenes
        activeSceneId = stored.activeSceneId
        sceneTransition = ScenePrefsStore.loadTransition(this)
        // K1: scenes load first (live scene untouched); collections
        // resolve against the stored scene ids (absent keys → All).
        sceneSources = stored.sources
        // K7: user themes ride the same persisted store.
        sceneThemes = stored.themes
        // K9: seed the widget bus with the last-known provider half
        // (decode forces live=false — connection truth arrives from
        // the service's status broadcast, never from disk).
        try {
            WidgetMetricsBus.update(
                WidgetMetricsBus.decodeSnapshot(
                    getSharedPreferences(
                        RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE
                    ).getString(RtmpBroadcastService.KEY_WIDGET_METRICS, null)
                )
            )
        } catch (_: Exception) {
        }
        val storedCollections = SceneCollectionStore(
            getSharedPreferences(ScenePrefsStore.PREFS, MODE_PRIVATE)
        ).load(scenes.map { it.id }.toSet())
        sceneCollections = storedCollections.collections
        activeCollectionId = storedCollections.activeCollectionId
        defaultCollectionId = storedCollections.defaultCollectionId
        // R1: restore dock page + studio route + selections (every
        // value validated; corrupt/unknown degrades to Studio/Home).
        val navLoaded = ScenePrefsStore.loadNav(this)
        if (navLoaded.page in knownStudioPages) page = navLoaded.page!!
        studioNav = SceneStudioNavState(
            decodeSceneStudioRoute(navLoaded.route, scenes.map { it.id })
        )
        sceneRoute = studioNav.current
        // The floating card's Settings action asks for a page. Unknown values are ignored.
        applyRequestedPage(intent)
        editorState.restore(
            decodeEditorSelections(navLoaded.selections)
                .filterKeys { id -> scenes.any { it.id == id } }
        )
        notificationsAllowed = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val appPreferences = getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE)
        rememberStreamKey = appPreferences.getBoolean("remember_stream_key", true)
        key = if (rememberStreamKey) StreamKeyVault.load(this).orEmpty() else ""
        // Saved manual destination (validated; corrupt values fall back
        // to the default server rather than breaking the setup).
        appPreferences.getString(StreamDestinationPolicy.KEY_SAVED_SERVER, null)
            ?.takeIf { StreamUrlValidator.isValidRtmpServerUrl(it) }
            ?.let { server = it }
        visualMode = VisualQualityPolicy.parseMode(
            appPreferences.getString(VisualQualityPolicy.KEY_MODE, null)
        ) ?: VisualQualityMode.STANDARD
        visualCustom = VisualQualityPolicy.decode(
            appPreferences.getString(VisualQualityPolicy.KEY_CUSTOM, null)
        )
        val manualOk = StreamDestinationPolicy.manualStatus(server, key.isNotBlank()) ==
            ManualRtmpStatus.CONFIGURED
        destination = StreamDestinationPolicy.parseSelection(
            appPreferences.getString(StreamDestinationPolicy.KEY_SELECTED, null)
        ) ?: StreamDestinationPolicy.defaultSelection(manualOk)
        // Part A/E: load the destination store (one-time legacy
        // migration inside); the legacy fields above stay authoritative
        // for the Stream page until the multi-select UI lands.
        loadCustomDestinations()
        loadStreamingMode()
        // N3/N6: governor switch + Direct broadcast metadata (validated).
        abrEnabled = appPreferences.getBoolean("abr_enabled", true)
        statsModeLabel = com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry
            .decodeMode(appPreferences.getString("yt_stats_mode", null)).label
        directTitle = appPreferences.getString("direct_title", "Mobile Gaming Streamer")
            ?.ifBlank { "Mobile Gaming Streamer" } ?: "Mobile Gaming Streamer"
        directPrivacy = appPreferences.getString("direct_privacy", "unlisted")
            ?.takeIf { YouTubeDirectApi.Privacy.isValid(it) }
            ?: "unlisted"
        // Appearance + broadcast metadata (persistent, local-only).
        themeMode = ThemePrefs.decode(
            appPreferences.getString(ThemePrefs.KEY_THEME_MODE, null)
        )
        colorPlateId = ColorPlateRegistry.decode(
            appPreferences.getString(ColorPlateRegistry.KEY_COLOR_PLATE, null)
        )
        val (loadedMeta, loadedPresets) = BroadcastMetadataCodec.decode(
            appPreferences.getString(BroadcastMetadataCodec.PREFS_KEY, null)
        )
        broadcastMetadata = loadedMeta.copy(
            title = directTitle,
            privacy = directPrivacy
        )
        metadataPresets = loadedPresets
        // Device ask: 10 ready-to-use broadcast templates on first load.
        // Seeded ONCE (flag-guarded): the user's own saves and deletions
        // always win afterwards.
        if (loadedPresets.isEmpty() &&
            !appPreferences.getBoolean(BroadcastMetadataSeeder.SEEDED_FLAG, false)
        ) {
            metadataPresets = BroadcastMetadataSeeder.templates()
            try {
                appPreferences.edit()
                    .putString(
                        BroadcastMetadataCodec.PREFS_KEY,
                        BroadcastMetadataCodec.encode(broadcastMetadata, metadataPresets)
                    )
                    .putBoolean(BroadcastMetadataSeeder.SEEDED_FLAG, true)
                    .apply()
            } catch (_: Exception) {
            }
        }
        // M2: pre-flight encoder support (background; UI fail-open).
        refreshEncoderSupport()
        setContent {
            // Custom broadcast thumbnail picker (professional metadata):
            // a picked image is re-encoded (≤1280 px wide JPEG) into the
            // app's own files, so the path survives and the upload reads
            // exactly what the user chose — never a content-uri that
            // expires after the picker process dies.
            val thumbnailPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    val stored = runCatching { storePickedThumbnail(uri) }.getOrNull()
                    if (stored != null) {
                        broadcastMetadata = broadcastMetadata.copy(thumbnailRef = stored)
                        authGateTick += 1
                        status = "Custom thumbnail set — uploaded with the next broadcast."
                    } else {
                        status = "Could not read that image — try another one."
                    }
                }
            }
            MgsTheme(
                darkTheme = ThemePrefs.isDark(
                    themeMode,
                    androidx.compose.foundation.isSystemInDarkTheme()
                ),
                colorPlateId = colorPlateId
            ) {
                BackHandler(enabled = page != "STREAM") {
                    // R1 back order: editor -> Scenes Home -> Stream
                    // (R6-R8 sheets plug in before the editor step).
                    if (page == "SCENES" && studioNav.handleBack()) {
                        syncSceneRoute()
                    } else {
                        page = when (page) {
                            // ACCOUNTS is a dock page (redesign phase 1): its back lands on the
                            // Live page through the shared else branch below.
                            "ABOUT", "TERMS", "PRIVACY" -> "SETTINGS"
                            SettingsRoutes.OUTPUT_LAYOUT,
                            SettingsRoutes.BROADCAST_MANAGER,
                            SettingsRoutes.APPEARANCE,
                            SettingsRoutes.ADVANCED,
                            SettingsRoutes.DIAGNOSTICS -> "SETTINGS"
                            SettingsRoutes.OUTPUT_ENGINEERING -> "STREAM"
                            "STUDIO", "TOOLS" -> "STREAM"
                            else -> "STREAM"
                        }
                        persistNav()
                    }
                }
                StudioShell(
                    state = StudioUiState(
                        page = page,
                        status = status,
                        captureActive = captureActive,
                        broadcastActive = broadcastActive,
                        videoPaused = videoPaused,
                        broadcastStarting = broadcastStarting,
                        liveBitrate = liveBitrate,
                        notificationsAllowed = notificationsAllowed,
                        accessibilityMicEnabled = accessibilityMicEnabled,
                        aecActive = aecActive,
                        nsActive = nsActive,
                        voiceOptimizationActive = voiceOptimizationActive,
                        micSource = micSource,
                        headsetConnected = headsetConnected,
                        streamAudioMuted = streamAudioMuted,
                        audioCaptureActive = audioCaptureActive,
                        capturePhase = capturePhase,
                        directPhase = directPhase,
                        directPhaseDetail = directPhaseDetail,
                        directLiveConfirmed = directLiveConfirmed,
                        statsModeLabel = statsModeLabel,
                        floatingControlsAvailable = Settings.canDrawOverlays(this@MainActivity),
                        server = server,
                        key = key,
                        rememberStreamKey = rememberStreamKey,
                        quality = quality,
                        fps = fps,
                        orientation = orientation,
                        destination = destination,
                        customDestinations = liveCustomRecords(),
                        liveSelection = currentLiveSelection(),
                        thumbnailSet = broadcastMetadata.thumbnailRef.isNotBlank(),
                        customDestinationKeys = liveCustomRecords().associate { it.id to hasCustomKey(it.id) },
                        youTubeDualVertical = dualVerticalTick.let {
                            YouTubeDualVerticalSettings.read(this@MainActivity)
                        },
                        // Stage 0: the per-destination profiles the editor
                        // edits, and the pre-GO-LIVE compatibility line
                        // computed from the same plan GO LIVE builds.
                        destinationProfiles = authGateTick.let { editableDestinationProfiles() },
                        outputPlanLine = authGateTick.let { outputPlanPreview() },
                        visualMode = visualMode,
                        visualCustom = visualCustom,
                        canGoLive = authGateTick.let { computeGoLiveBlockReason() == null },
                        goLiveBlockReason = authGateTick.let { computeGoLiveBlockReason() },
                        streamQuality = StreamQualityUiState(
                            profileSupport = profileSupport,
                            profileStates = profileStates,
                            bitrateMbps = streamBitrateMbps,
                            iframeSeconds = iframeSeconds,
                            health = streamHealth,
                            encoderOk = telemetryEncoderOk,
                            senderOk = telemetrySenderOk,
                            networkOk = telemetryNetworkOk,
                            droppedVideo = telemetryDroppedVideo,
                            droppedAudio = telemetryDroppedAudio,
                            surfaceHint = telemetrySurfaceHint,
                            outputsLine = outputsLine,
                            primaryState = primaryState,
                            secondaryState = secondaryState,
                            secondaryBitrate = secondaryBitrate,
                            secondaryHealth = secondaryHealth,
                            secondaryDroppedVideo = secondaryDroppedVideo,
                            secondaryDroppedAudio = secondaryDroppedAudio,
                            reconnectsPrimary = reconnectsPrimary,
                            reconnectsSecondary = reconnectsSecondary,
                            requestedBitrate = requestedBitrate,
                            appliedBitrate = appliedBitrate,
                            measuredBitrate = measuredBitrate,
                            abrEnabled = abrEnabled,
                            abrProof = abrProof,
                            micMuted = micMuted,
                            outputFps = outputFps,
                            statsConcurrent = statsConcurrent,
                            statsTotal = statsTotal,
                            statsLikes = statsLikes,
                            statsAt = statsAt,
                            sessionWallStart = sessionWallStart,
                            sessionChatYt = sessionChatYt,
                            sessionChatTw = sessionChatTw,
                            provisioning = provisioning,
                            directTitle = directTitle,
                            directPrivacy = directPrivacy
                        ),
                        audioMode = audioMode,
                        showStreamKeyDialog = showStreamKeyDialog,
                        crashReport = pendingCrashReport,
                        showAccessibilityDisclosure = showAccessibilityDisclosure,
                        scenes = scenes,
                        activeSceneId = activeSceneId,
                        sceneRoute = sceneRoute,
                        // K8: delivery status for the edited scene
                        // (NOT_LIVE off-route — the editor is hidden).
                        liveApplyStatus = SceneLiveApply.statusFor(
                            broadcasting = broadcastActive,
                            isActiveScene = (sceneRoute as? SceneStudioRoute.Editor)?.sceneId ==
                                activeSceneId && activeSceneId != null,
                            stagedEncoding = SceneConfigCodec.activeSceneEncoding(
                                scenes, activeSceneId, sceneSources,
                                designOrientationForOutputToken(orientation)
                            ),
                            liveEncoding = liveSceneEncoding,
                            lastOutcome = lastPushOutcome,
                            lastOutcomeEncoding = lastPushOutcomeEncoding
                        ),
                        pushLiveInFlight = pushLiveInFlight,
                        sceneDeleteTargetName = scenes.firstOrNull { it.id == sceneDeleteTargetId }?.name,
                        sceneError = sceneError,
                        sceneTransition = sceneTransition,
                        sceneCollections = sceneCollections,
                        activeCollectionId = activeCollectionId,
                        collectionDeleteTargetName = sceneCollections.firstOrNull { it.id == collectionDeleteTargetId }?.name,
                        sceneSources = sceneSources,
                        sourceDeleteTargetName = sceneSources.firstOrNull { it.id == sourceDeleteTargetId }?.name,
                        sceneThemes = sceneThemes,
                        pendingImportPreview = pendingImportPreview,
                        importRoomScenes = (MAX_STORED_SCENES - scenes.size).coerceAtLeast(0),
                        importRoomSources = (MAX_STORED_SOURCES - sceneSources.size).coerceAtLeast(0),
                        importRoomCollections =
                            (MAX_STORED_COLLECTIONS - sceneCollections.size).coerceAtLeast(0),
                        importRoomThemes = (MAX_STORED_THEMES - sceneThemes.size).coerceAtLeast(0),
                        themeMode = themeMode,
                        colorPlateId = colorPlateId,
                        broadcastMetadata = broadcastMetadata,
                        metadataPresets = metadataPresets,
                        destinationCards = buildDestinationCards(),
                        preflight = buildPreflight(),
                        activeSceneName = scenes.firstOrNull { it.id == activeSceneId }?.name,
                        sceneStatusLine = buildSceneStatusLine(),
                        outputLayoutDestinations = buildOutputLayoutDestinations(),
                        streamingMode = streamingMode,
                        diagOutputsLine = outputsLine,
                        diagDroppedVideo = telemetryDroppedVideo,
                        diagDroppedAudio = telemetryDroppedAudio,
                        diagOutputFps = outputFps,
                        diagReconnectsPrimary = reconnectsPrimary,
                        diagReconnectsSecondary = reconnectsSecondary,
                        diagEncoderOk = telemetryEncoderOk,
                        diagNetworkOk = telemetryNetworkOk,
                        diagHealth = streamHealth
                    ),
                    actions = StudioActions(
                        onPageChange = { target -> page = target; persistNav() },
                        onGoLive = { startBroadcastFlow() },
                        onStopLive = { onStopLive() },
                        onReconnectCapture = { reconnectCapture() },
                        onAllowNotifications = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onStartCaptureTest = {
                            // Never ask for a second capture consent while a broadcast owns capture.
                            if (broadcastActive || broadcastStarting) {
                                status = "Capture test not started: a broadcast is running. Stop it first."
                            } else {
                                pendingLive = false
                                requestProjection()
                            }
                        },
                        onStopCaptureTest = {
                            startService(
                                Intent(this@MainActivity, ScreenCaptureService::class.java)
                                    .setAction(ScreenCaptureService.ACTION_STOP)
                            )
                            captureActive = false
                            status = "Capture stopped"
                        },
                        onEnableFloatingControls = { enableFloatingControls() },
                        onEnableAccessibility = { showAccessibilityDisclosure = true },
                        onDismissAccessibility = { showAccessibilityDisclosure = false },
                        onConfirmAccessibility = {
                            showAccessibilityDisclosure = false
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onDismissStreamKey = { showStreamKeyDialog = false },
                        onCopyCrashReport = { copyCrashReport() },
                        onDismissCrashReport = {
                            CrashCapture.clearReport(this@MainActivity)
                            pendingCrashReport = null
                        },
                        onConfirmStreamKey = {
                            showStreamKeyDialog = false
                            startBroadcastFlow()
                        },
                        onServerChange = { server = it },
                        onKeyChange = { key = it },
                        onRememberStreamKeyChange = { enabled ->
                            rememberStreamKey = enabled
                            appPreferences.edit().putBoolean("remember_stream_key", enabled).apply()
                            if (!enabled) {
                                StreamKeyVault.clear(this@MainActivity)
                                status = "Saved stream key removed from this device"
                            } else if (key.isNotBlank()) {
                                runCatching { StreamKeyVault.save(this@MainActivity, key.trim()) }
                                    .onFailure { status = "Could not securely save the stream key" }
                            }
                        },
                        // M3: the bitrate follows the profile default until
                        // the user picks a preset for the new profile.
                        onQualityChange = {
                            quality = it
                            streamBitrateMbps = profileDefaultMbps(it, fps)
                            authGateTick += 1
                        },
                        onFpsChange = {
                            fps = it
                            streamBitrateMbps = profileDefaultMbps(quality, it)
                            authGateTick += 1
                        },
                        onOrientationChange = {
                            orientation = it
                            refreshEncoderSupport()
                            authGateTick += 1
                        },
                        onIframeChange = { iframeSeconds = it },
                        // N3/N6: governor + Direct metadata (persisted) +
                        // the independent mic mute (service-owned).
                        onStatsModeChange = { label ->
                            statsModeLabel = label
                            val mode = com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry.StatsMode
                                .entries.firstOrNull { it.label == label }
                                ?: com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry.StatsMode.NORMAL
                            appPreferences.edit()
                                .putString(
                                    "yt_stats_mode",
                                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry
                                        .encodeMode(mode)
                                ).apply()
                            // A live session picks the new cadence immediately.
                            if (broadcastActive || broadcastStarting) {
                                RtmpBroadcastService.requestStatsMode(
                                    this@MainActivity,
                                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry
                                        .encodeMode(mode)
                                )
                            }
                        },
                        onAbrChange = {
                            abrEnabled = it
                            appPreferences.edit().putBoolean("abr_enabled", it).apply()
                            // Batch 3: a mid-session switch must reach the
                            // RUNNING service too, or the UI and the encoder
                            // disagree until the next session.
                            if (broadcastActive || broadcastStarting) {
                                RtmpBroadcastService.requestAbrEnabled(this@MainActivity, it)
                            }
                        },
                        onDirectTitleChange = {
                            directTitle = it
                            appPreferences.edit().putString("direct_title", it).apply()
                        },
                        onDirectPrivacyChange = {
                            directPrivacy = it
                            appPreferences.edit().putString("direct_privacy", it).apply()
                        },
                        onMicMuteChange = {
                            RtmpBroadcastService.requestMicMuted(this@MainActivity, it)
                        },
                        onStreamAudioMuteChange = {
                            RtmpBroadcastService.requestStreamAudioMuted(this@MainActivity, it)
                        },
                        onDestinationChange = {
                            setLegacyDestination(it)
                            authGateTick += 1
                        },
                        onSaveDestination = {
                            saveDestination()
                            authGateTick += 1
                        },
                        onAddCustomDestination = { name, server, key ->
                            addCustomDestination(name, server, key)
                            authGateTick += 1
                        },
                        onUpdateCustomDestination = { id, name, server, key ->
                            updateCustomDestination(id, name, server, key)
                            authGateTick += 1
                        },
                        onDeleteCustomDestination = { id ->
                            deleteCustomDestination(id)
                            authGateTick += 1
                        },
                        onToggleCustomDestination = { id, selected ->
                            toggleCustomDestinationSelection(id, selected)
                            authGateTick += 1
                        },
                        onToggleYouTubeSelection = {
                            toggleYouTubeSelection(it)
                            authGateTick += 1
                        },
                        onToggleYouTubeDualVertical = {
                            setYouTubeDualVerticalEnabled(it)
                            authGateTick += 1
                        },
                        onPickThumbnail = { thumbnailPicker.launch("image/*") },
                        onClearThumbnail = {
                            broadcastMetadata = broadcastMetadata.copy(thumbnailRef = "")
                            authGateTick += 1
                        },
                        onSaveYouTubeDualVertical = { server, key ->
                            val saveError = saveYouTubeDualVertical(server, key)
                            authGateTick += 1
                            saveError
                        },
                        onClearYouTubeDualKey = {
                            clearYouTubeDualKey()
                            authGateTick += 1
                        },
                        onSaveDestinationProfile = { id, profile ->
                            saveDestinationProfile(id, profile)
                            // Device-reported: the GO LIVE plan line, the
                            // profile rows and the layout card must update
                            // the moment a save lands — not one and a half
                            // seconds later on the auth ticker.
                            authGateTick += 1
                        },
                        onSelectStreamingMode = { mode ->
                            saveStreamingMode(mode)
                            authGateTick += 1
                        },
                        onVisualModeChange = {
                            visualMode = it
                            pushVisualQuality()
                        },
                        onVisualCustomChange = {
                            visualCustom = VisualQualityPolicy.clamp(it)
                            pushVisualQuality()
                        },
                        onVisualReset = {
                            visualCustom = VisualQualitySettings()
                            pushVisualQuality()
                        },
                        onAudioModeChange = { audioMode = it },
                        onCreateScene = { createScene() },
                        onCreateSceneFromTemplate = { templateId ->
                            createSceneFromTemplate(templateId)
                        },
                        onApplyTheme = { sceneId, themeId -> applyThemeToScene(sceneId, themeId) },
                        onCaptureTheme = { sceneId, layerId -> captureThemeFromLayer(sceneId, layerId) },
                        onRenameTheme = { id, name -> renameTheme(id, name) },
                        onDeleteTheme = { id -> deleteTheme(id) },
                        onActiveScene = { id ->
                            activeSceneId = id
                            persistScenes()
                            // H8 live switch: USE while streaming also
                            // pushes the fresh active encoding (or none).
                            // Courtesy gate — the service no-session
                            // guard is authoritative.
                            if (broadcastActive || broadcastStarting) {
                                val pushed = SceneConfigCodec.activeSceneEncoding(
                                    scenes, activeSceneId, sceneSources,
                                    designOrientationForOutputToken(orientation)
                                )
                                // R9: no-op switches don't fly (tapping the
                                // live scene re-asserts nothing), and a
                                // delivery resolves through the ack — the
                                // switch records a flight, not the truth.
                                if (pushed != liveSceneEncoding && !pushLiveInFlight) {
                                    RtmpBroadcastService.requestSceneUpdate(
                                        this@MainActivity,
                                        pushed,
                                        sceneTransition.encode()
                                    )
                                    pushLiveInFlight = true
                                    pendingPushEncoding = pushed
                                    lastPushOutcome = null
                                    lastPushOutcomeEncoding = null
                                }
                            }
                        },
                        onPushLive = { id -> applyStagedSceneToLive(id) },
                        onUndoScene = { id -> undoScene(id) },
                        onRedoScene = { id -> redoScene(id) },
                        sceneCanUndo = (studioNav.current as? SceneStudioRoute.Editor)
                            ?.let { historyFor(it.sceneId).canUndo() } == true,
                        sceneCanRedo = (studioNav.current as? SceneStudioRoute.Editor)
                            ?.let { historyFor(it.sceneId).canRedo() } == true,
                        onEditScene = { id ->
                            // R1 route semantics: null/unknown -> Home.
                            if (id == null || scenes.none { it.id == id }) studioNav.goHome()
                            else studioNav.openEditor(id)
                            syncSceneRoute()
                        },
                        onDuplicateScene = { id -> duplicateScene(id) },
                        onDeleteScene = { id -> sceneDeleteTargetId = id },
                        onConfirmDeleteScene = { confirmDeleteScene() },
                        onDismissDeleteScene = { sceneDeleteTargetId = null },
                        onRenameScene = { id, name -> renameScene(id, name) },
                        onSelectCollection = { id -> selectCollection(id) },
                        onCreateCollection = { createCollection() },
                        onDeleteCollection = { id -> collectionDeleteTargetId = id },
                        onConfirmDeleteCollection = { confirmDeleteCollection() },
                        onDismissDeleteCollection = { collectionDeleteTargetId = null },
                        onRenameCollection = { id, name -> renameCollection(id, name) },
                        onAddSceneToActiveCollection = { id -> addSceneToActiveCollection(id) },
                        onRemoveSceneFromActiveCollection = { id -> removeSceneFromActiveCollection(id) },
                        onExportStudio = { exportStudio() },
                        onImportStudio = { importStudio() },
                        onConfirmImport = { confirmImport() },
                        onDismissImport = { dismissImport() },
                        onCreateSource = { kind -> createSource(kind) },
                        onRenameSource = { id, name -> renameSource(id, name) },
                        onUpdateSourceText = { id, text -> updateSourceText(id, text) },
                        onReplaceSourceMedia = { id -> launchSourceMediaPicker(id) },
                        onDeleteSource = { id ->
                            // R7: refusal wording owned + tested by the
                            // picker policy (registry stays authoritative).
                            val reason = SourcePickerPolicy.deleteRefusalReason(
                                sceneSources.firstOrNull { it.id == id }?.name ?: "Source",
                                SceneSourceRegistry.placementRefCount(scenes, id)
                            )
                            if (reason != null) sceneError = reason
                            else sourceDeleteTargetId = id
                        },
                        onConfirmDeleteSource = { confirmDeleteSource() },
                        onDismissDeleteSource = { sourceDeleteTargetId = null },
                        onPlaceSource = { id -> placeSourceInScene(id) },
                        onLinkLayerToSource = { sceneId, layerId, sourceId ->
                            linkLayerToSource(sceneId, layerId, sourceId)
                        },
                        onUnlinkLayer = { sceneId, layerId -> unlinkLayer(sceneId, layerId) },
                        onClearLayerOverride = { sceneId, layerId -> clearLayerOverride(sceneId, layerId) },
                        onUpdateLayerTransform = { sceneId, layerId, transform ->
                            updateLayerTransform(sceneId, layerId, transform)
                        },
                        onSceneTransition = {
                            sceneTransition = it
                            ScenePrefsStore.saveTransition(this@MainActivity, it)
                        },
                        onSceneOrientation = { id, canvas ->
                            // R4/K6: the ONE orientation write path — a
                            // swap (both layouts survive), never a bare
                            // flag flip (structurally pinned).
                            updateScene(id) { it.switchDesignOrientation(canvas) }
                        },
                        onAddLayer = { id -> addLayer(id) },
                        onAddImageLayer = { id -> launchImagePicker(id, null) },
                        onAddVideoLayer = { id -> launchVideoPicker(id, null) },
                        onAddClockLayer = { id -> addClockLayer(id) },
                        onAddTimerLayer = { id -> addTimerLayer(id) },
                        onAddViewersLayer = { id -> addViewersLayer(id) },
                        onAddStatusLayer = { id -> addStatusLayer(id) },
                        onReplaceImageLayer = { sceneId, layerId -> launchImagePicker(sceneId, layerId) },
                        onReplaceVideoLayer = { sceneId, layerId -> launchVideoPicker(sceneId, layerId) },
                        onRemoveLayer = { sceneId, layerId -> removeLayer(sceneId, layerId) },
                        onDuplicateLayer = { sceneId, layerId ->
                            duplicateLayer(sceneId, layerId)
                        },
                        onToggleLayerLock = { sceneId, layerId ->
                            toggleLayerLock(sceneId, layerId)
                        },
                        onMoveLayerToEdge = { sceneId, layerId, toFront ->
                            moveLayerToEdge(sceneId, layerId, toFront)
                        },
                        onMoveLayer = { sceneId, layerId, towardFront ->
                            moveLayer(sceneId, layerId, towardFront)
                        },
                        onMoveLayerToIndex = { sceneId, layerId, toDisplayIndex ->
                            moveLayerToIndex(sceneId, layerId, toDisplayIndex)
                        },
                        onToggleLayer = { sceneId, layerId -> toggleLayer(sceneId, layerId) },
                        onLayerText = { sceneId, layerId, text ->
                            updateLayerText(sceneId, layerId, text)
                        },
                        onLayerAnchor = { sceneId, layerId, anchor ->
                            updateLayer(sceneId, layerId) { it.copy(anchor = anchor) }
                        },
                        onLayerMargin = { sceneId, layerId, margin ->
                            updateLayer(sceneId, layerId) {
                                it.copy(marginPx = margin.coerceIn(0, SCENE_LAYER_MAX_MARGIN_UI_PX))
                            }
                        },
                        onLayerMaxWidth = { sceneId, layerId, maxWidth ->
                            updateLayer(sceneId, layerId) {
                                it.copy(
                                    maxWidthPx = maxWidth.coerceIn(
                                        SCENE_LAYER_MIN_MAX_WIDTH_UI_PX,
                                        SCENE_LAYER_MAX_MAX_WIDTH_UI_PX
                                    )
                                )
                            }
                        },
                        onLayerAlpha = { sceneId, layerId, alpha ->
                            updateLayer(sceneId, layerId) {
                                it.copy(alpha = alpha.coerceIn(0f, 1f))
                            }
                        },
                        onLayerScaleMode = { sceneId, layerId, mode ->
                            updateLayer(sceneId, layerId) {
                                it.copy(scaleMode = mode)
                            }
                        },
                        onLayerAnimation = { sceneId, layerId, animation ->
                            updateLayer(sceneId, layerId) {
                                it.copy(animation = animation)
                            }
                        },
                        onLayerTextColor = { sceneId, layerId, color ->
                            updateLayer(sceneId, layerId) { it.copy(textColor = color) }
                        },
                        onLayerBackground = { sceneId, layerId, color ->
                            updateLayer(sceneId, layerId) { it.copy(backgroundColor = color) }
                        },
                        onLayerBorderWidth = { sceneId, layerId, width ->
                            updateLayer(sceneId, layerId) {
                                it.copy(borderWidthPx = width.coerceIn(0, MAX_STYLE_BORDER_PX))
                            }
                        },
                        onLayerBorderColor = { sceneId, layerId, color ->
                            updateLayer(sceneId, layerId) { it.copy(borderColor = color) }
                        },
                        onLayerCornerRadius = { sceneId, layerId, radius ->
                            updateLayer(sceneId, layerId) {
                                it.copy(cornerRadiusPx = radius.coerceIn(0, MAX_STYLE_RADIUS_PX))
                            }
                        },
                        onLayerShadowOffset = { sceneId, layerId, offset ->
                            updateLayer(sceneId, layerId) {
                                it.copy(shadowOffsetPx = offset.coerceIn(0, MAX_STYLE_SHADOW_PX))
                            }
                        },
                        onLayerShadowColor = { sceneId, layerId, color ->
                            updateLayer(sceneId, layerId) { it.copy(shadowColor = color) }
                        },
                        onDismissSceneError = { sceneError = null },
                        onThemeModeChange = { mode ->
                            themeMode = mode
                            appPreferences.edit()
                                .putString(ThemePrefs.KEY_THEME_MODE, ThemePrefs.encode(mode))
                                .apply()
                        },
                        onColorPlateChange = { plateId ->
                            colorPlateId = ColorPlateRegistry.decode(plateId)
                            appPreferences.edit()
                                .putString(
                                    ColorPlateRegistry.KEY_COLOR_PLATE,
                                    ColorPlateRegistry.encode(colorPlateId)
                                )
                                .apply()
                        },
                        onMetadataChange = { meta ->
                            broadcastMetadata = meta
                            directTitle = meta.title
                            directPrivacy = meta.privacy
                            appPreferences.edit()
                                .putString(
                                    BroadcastMetadataCodec.PREFS_KEY,
                                    BroadcastMetadataCodec.encode(meta, metadataPresets)
                                )
                                .putString("direct_title", meta.title)
                                .putString("direct_privacy", meta.privacy)
                                .apply()
                        },
                        onSaveMetadataPreset = { name ->
                            val id = "preset-" + System.currentTimeMillis()
                            metadataPresets = metadataPresets + MetadataPreset(id, name, broadcastMetadata)
                            appPreferences.edit()
                                .putString(
                                    BroadcastMetadataCodec.PREFS_KEY,
                                    BroadcastMetadataCodec.encode(broadcastMetadata, metadataPresets)
                                )
                                .apply()
                        },
                        onApplyMetadataPreset = { id ->
                            metadataPresets.firstOrNull { it.id == id }?.let { preset ->
                                broadcastMetadata = preset.metadata
                                directTitle = preset.metadata.title
                                directPrivacy = preset.metadata.privacy
                                appPreferences.edit()
                                    .putString(
                                        BroadcastMetadataCodec.PREFS_KEY,
                                        BroadcastMetadataCodec.encode(preset.metadata, metadataPresets)
                                    )
                                    .putString("direct_title", preset.metadata.title)
                                    .putString("direct_privacy", preset.metadata.privacy)
                                    .apply()
                            }
                        },
                        onDeleteMetadataPreset = { id ->
                            metadataPresets = metadataPresets.filterNot { it.id == id }
                            appPreferences.edit()
                                .putString(
                                    BroadcastMetadataCodec.PREFS_KEY,
                                    BroadcastMetadataCodec.encode(broadcastMetadata, metadataPresets)
                                )
                                .apply()
                        }
                    ),
                    editorState = editorState
                )
            }
        }
    }

    private fun startBroadcastFlow() {
        if (broadcastActive || broadcastStarting) { status = "Broadcast is already running or starting"; return }
        if (provisioning) { status = "Preparing your YouTube broadcast…"; return }
        // P1: every GO LIVE mints a startup generation; STOP cancels
        // it so late completions below are ignored, never launched.
        startupToken = startupGate.begin()
        awaitingYouTubeGrant = false
        interactiveAuthRounds = 0
        CrashCapture.crumb(this, "go-live tapped dest=" + destination.name)
        floatingAskedThisGoLive = false
        // Destination gate (defense in depth: the GO LIVE button already
        // disables, but the flow must never start on a bad selection).
        val selection = currentLiveSelection()
        val youTubeLinked = isYouTubeLinked()
        val gate = LiveSelectionPolicy.blockReason(
            selection = selection,
            customs = customDestinations,
            hasKey = { hasCustomKey(it) },
            youTubeLinked = youTubeLinked,
            youTubeChannelMissing = isYouTubeChannelMissing()
        )
        if (gate != null) {
            CrashCapture.crumb(this, "go-live blocked")
            val legacyDefault = selection.customIds.contains(CustomDestinationPolicy.LEGACY_ID)
            val legacyNeedsKey = legacyDefault && !hasCustomKey(CustomDestinationPolicy.LEGACY_ID)
            if (legacyNeedsKey) {
                showStreamKeyDialog = true
                status = "Stream key required"
            } else {
                status = gate
            }
            return
        }
        CrashCapture.crumb(this, "gate passed")

        // Keep the legacy Stream-page fields in sync for the default
        // manual destination. The default destination continues to use
        // the Stream-page server/key for backward compatibility.
        if (selection.customIds.contains(CustomDestinationPolicy.LEGACY_ID)) {
            val normalizedServer = server.trim()
            if (key.isBlank()) { showStreamKeyDialog = true; status = "Stream key required"; return }
            if (!StreamUrlValidator.isValidRtmpServerUrl(normalizedServer)) {
                status = "Enter a valid RTMP server URL, such as rtmp://server.example/live"; return
            }
            server = normalizedServer
            key = key.trim()
            if (rememberStreamKey) {
                try {
                    StreamKeyVault.save(this, key)
                } catch (error: Exception) {
                    status = "Could not securely save the stream key: " + (error.message ?: "Android Keystore unavailable")
                    return
                }
            } else {
                StreamKeyVault.clear(this)
            }
        }

        // YouTube leg (when selected): provision the bound broadcast +
        // stream first; projection follows on success.
        if (selection.youtube) {
            startProvisioning(startupToken)
            return
        }
        pendingLive = true
        broadcastStarting = true
        prepareFloatingForGoLive()
        status = "Requesting screen/app selection permission…"
        requestProjection()
    }

    /** Linked = the chat grant the Direct control plane reuses (no second OAuth). */
    private fun isYouTubeLinked(): Boolean {
        return try {
            ChatManagerHolder.get(this).authState(ChatProviderId.YOUTUBE) is ChatDeviceAuth.State.Authorized
        } catch (_: Exception) {
            false
        }
    }

    /**
     * One-shot GO LIVE continuation. The Google UI runs in
     * [YouTubeAuthActivity]; when it finishes, this activity resumes
     * and the grant is already recorded (the auth activity forwards
     * it through the chat manager). If that grant arrived while a
     * provisioning round was waiting for it, the round restarts from
     * the normal flow (fresh generation, same gates) instead of
     * making the user tap GO LIVE a second time.
     *
     * A denial or failure clears the wait and says so; the provider's
     * recorded reason is the honest one (cancelled vs. failed).
     */
    private fun resumeProvisioningIfGrantArrived() {
        if (!awaitingYouTubeGrant) return
        if (goLiveResumeArmed) return
        goLiveResumeArmed = true
        // The grant is handed over on the manager's executor, so it
        // can land a beat AFTER this activity resumes. Poll briefly
        // instead of reading once (a single read raced the handoff
        // and left the user tapping GO LIVE again for nothing).
        val app = this
        Thread({
            val deadline = System.currentTimeMillis() + GRANT_RESUME_WAIT_MS
            var settled: ChatDeviceAuth.State? = null
            while (System.currentTimeMillis() < deadline) {
                val state = try {
                    ChatManagerHolder.get(app).authState(ChatProviderId.YOUTUBE)
                } catch (_: Exception) {
                    null
                }
                if (state is ChatDeviceAuth.State.Authorized ||
                    state is ChatDeviceAuth.State.Denied ||
                    state is ChatDeviceAuth.State.Failed
                ) {
                    settled = state
                    break
                }
                try {
                    Thread.sleep(GRANT_RESUME_POLL_MS)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
            val result = settled
            runOnUiThread {
                try {
                    goLiveResumeArmed = false
                    if (!awaitingYouTubeGrant) return@runOnUiThread
                    awaitingYouTubeGrant = false
                    when (result) {
                        is ChatDeviceAuth.State.Authorized -> {
                            CrashCapture.crumb(this, "go-live resumed after sign-in")
                            status = "YouTube connected — continuing GO LIVE"
                            startBroadcastFlow()
                        }
                        is ChatDeviceAuth.State.Denied ->
                            status = result.reason.ifBlank { "Google sign-in was cancelled" }
                        is ChatDeviceAuth.State.Failed ->
                            status = result.reason.ifBlank { "Google sign-in failed" }
                        else -> status =
                            "Google sign-in didn't finish — tap GO LIVE to try again."
                    }
                } catch (_: Exception) {
                }
            }
        }, "MGS-GoLiveResume").apply { isDaemon = true; start() }
    }

    /**
     * N3 provision-on-GO-LIVE: silent token + reuse-or-create broadcast
     * + stream + bind on a worker thread. Success stores the bound
     * endpoint (memory only) and continues to projection; failure
     * reports the honest reason and never requests projection.
     * P1: every continuation re-checks the startup generation — a
     * STOP (or a newer GO LIVE) sinks this round's completion.
     */
    private fun startProvisioning(generation: Long) {
        provisioning = true
        provisionCancelled = false
        broadcastStarting = true
        lastGoLiveStartDispatched = false
        applyDirectPhase(
            com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.ProvisionStart
            )
        )
        status = "Preparing your YouTube broadcast…"
        CrashCapture.crumb(this, "provisioning started")
        prepareFloatingForGoLive()
        val title = directTitle.ifBlank { "Mobile Gaming Streamer" }
        val privacy = directPrivacy
        // The professional metadata (description/tags/category/game/
        // thumbnail) captured HERE, like the title — a mid-provisioning
        // edit cannot desynchronize what the user saw from what YouTube
        // receives.
        val sessionMeta = broadcastMetadata
        // The rendition this session will actually encode, declared to
        // YouTube with the stream. Captured HERE (UI thread, before the
        // worker exists) so the same selection drives the encoder intent
        // and the API declaration — a mid-provisioning change of the
        // quality picker cannot desynchronize the two.
        // The DECLARATION must match what the encoder will really send.
        // When YouTube is a selected output, its own per-destination
        // profile is authoritative (that is the whole point of Part B);
        // the global picker is only a fallback for a session that
        // somehow has no stored profile for it.
        val youTubeSelected = planOutputs(currentLiveSelection()).any { it.isYouTube }
        val directProfile = if (youTubeSelected) {
            destinationProfiles()[CustomDestinationPolicy.YOUTUBE_ID]
        } else {
            null
        }
        val declaredProfile = directProfile?.let {
            CdnProfile.of(it.quality, DestinationProfileRules.snapFps(it.fps))
        } ?: CdnProfile.of(quality, fps.toIntOrNull() ?: 30)
        // Dual-stream broadcasts are created with Autostart off so Studio's
        // vertical layout editor is available. The dual path then requests LIVE.
        val dualPlanned = planOutputs(currentLiveSelection()).any {
            it.id == YouTubeDualVerticalSettings.OUTPUT_ID
        }
        CrashCapture.crumb(this, "ingest profile=" + declaredProfile.label)
        var session = DirectLifecycle.reduce(DirectLifecycle.Session(), DirectLifecycle.Event.StartProvision)
        provisionThread = Thread({
            try {
                val token = when (val auth =
                    ChatManagerHolder.directTokens(this).authorizeSilently()) {
                    is SilentAuth.Granted -> auth.accessToken
                    is SilentAuth.NeedsInteraction -> {
                        runOnUiThread {
                            if (provisionCancelled || !startupGate.isCurrent(generation)) return@runOnUiThread
                            // URGENT regression fix: the decision is pure and
                            // BOUNDED. The old code opened the auth activity
                            // unconditionally — but the activity finishes
                            // instantly when the account is already linked,
                            // and the resume handler restarted the flow, so
                            // a "needs interaction" mint looped forever with
                            // no error. Now: already-linked terminates with
                            // the honest remedy; the sign-in opens at most
                            // ONCE per GO LIVE generation; every failure has
                            // an explicit message and breadcrumb.
                            val alreadyAuthorized = try {
                                ChatManagerHolder.get(this)
                                    .authState(ChatProviderId.YOUTUBE) is ChatDeviceAuth.State.Authorized
                            } catch (_: Exception) {
                                false
                            }
                            val decision = GoLiveAuthContinuation.decide(
                                alreadyAuthorized = alreadyAuthorized,
                                interactiveRoundsUsed = interactiveAuthRounds
                            )
                            CrashCapture.crumb(this, decision.crumb)
                            when (decision.action) {
                                GoLiveAuthContinuation.Action.OPEN_SIGN_IN -> {
                                    var linkSetupFailed = false
                                    try {
                                        val manager = ChatManagerHolder.get(this)
                                        // The grant is useless while the provider
                                        // is disabled: interactiveGrant() records
                                        // the token, but nothing starts its worker
                                        // (reviveIfEnabled bails on disabled), so
                                        // chat/stream sat on "not connected" after
                                        // a successful sign-in. GO LIVE asked for
                                        // the account, so enabling it is the intent.
                                        manager.setEnabled(ChatProviderId.YOUTUBE, true)
                                        manager.beginLink(ChatProviderId.YOUTUBE)
                                    } catch (error: Exception) {
                                        linkSetupFailed = true
                                        CrashCapture.crumb(
                                            this,
                                            "go-live auth link setup failed: " +
                                                error.javaClass.simpleName
                                        )
                                    }
                                    val opened = !linkSetupFailed && YouTubeAuthActivity.open(this)
                                    if (opened) {
                                        interactiveAuthRounds += 1
                                        // One-shot GO LIVE: onResume resumes the
                                        // flow once the grant lands.
                                        awaitingYouTubeGrant = true
                                    }
                                    provisioning = false
                                    broadcastStarting = false
                                    status = when {
                                        linkSetupFailed ->
                                            GoLiveAuthContinuation.linkSetupFailedMessage()
                                        !opened ->
                                            GoLiveAuthContinuation.openFailedMessage()
                                        else -> decision.message
                                    }
                                    applyDirectPhase(
                                        com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                                            directPhase,
                                            if (opened) com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.AuthWait
                                            else com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.AuthTerminal(status)
                                        )
                                    )
                                }
                                else -> {
                                    // ALREADY_AUTHORIZED_STOP / INTERACTIVE_BUDGET_SPENT:
                                    // terminate this round cleanly with the honest
                                    // message — never loop, never open the activity.
                                    provisioning = false
                                    broadcastStarting = false
                                    status = decision.message
                                    applyDirectPhase(
                                        com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                                            directPhase,
                                            com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.AuthTerminal(decision.message)
                                        )
                                    )
                                }
                            }
                        }
                        return@Thread
                    }
                    is SilentAuth.Failed -> {
                        finishProvisioning(
                            generation,
                            null,
                            DirectErrors.fromApi(
                                YouTubeChatApi.ApiError(
                                    0, "token_failed", auth.reason
                                )
                            )
                        )
                        return@Thread
                    }
                }
                if (provisionCancelled || !startupGate.isCurrent(generation)) return@Thread
                runOnUiThread {
                    if (!provisionCancelled && startupGate.isCurrent(generation)) {
                        status = "Reserving your YouTube broadcast…"
                    }
                }
                val outcome = DirectProvisioning.provision(
                    UrlConnectionTransport(), token, title, privacy,
                    provisioningNowIso(), profile = declaredProfile,
                    refund = ::directRefund, spend = ::directSpend,
                    enableAutoStart = !dualPlanned
                )
                if (provisionCancelled || !startupGate.isCurrent(generation)) return@Thread
                when (outcome) {
                    is DirectProvisioning.Outcome.Ok -> {
                        session = DirectLifecycle.reduce(
                            session,
                            DirectLifecycle.Event.Provisioned(
                                outcome.provisioned.broadcastId, outcome.provisioned.videoId,
                                outcome.provisioned.broadcastTitle, outcome.provisioned.quotaSpent
                            )
                        )
                        finishProvisioning(generation, outcome.provisioned, null)
                        // Professional metadata: for a NEWLY created
                        // broadcast, write the user's tags/category/game
                        // name and upload a chosen thumbnail (best-effort,
                        // behind the same guardrail — a refusal or a
                        // network failure never fails the session). A
                        // REUSED broadcast keeps the Studio metadata the
                        // user may have tuned there; only the thumbnail
                        // (which touches no snippet field) is still sent
                        // when one was chosen.
                        enrichBroadcast(
                            token,
                            outcome.provisioned.broadcastId,
                            outcome.provisioned.reused,
                            sessionMeta,
                            title
                        )
                    }
                    is DirectProvisioning.Outcome.Failed -> {
                        session = DirectLifecycle.reduce(session, DirectLifecycle.Event.Fail(outcome.failure))
                        finishProvisioning(generation, null, outcome.failure)
                    }
                }
            } catch (error: Exception) {
                finishProvisioning(
                    generation,
                    null,
                    DirectErrors.fromApi(
                        YouTubeChatApi.ApiError(
                            0, "unexpected", error.javaClass.simpleName
                        )
                    )
                )
            }
        }, "MGS-Provision").also { it.isDaemon = true; it.start() }
    }

    /**
     * Best-effort YouTube enrichment for the session just provisioned:
     * tags, category, game name (+ visible "Game:" description line) on
     * a fresh broadcast via videos.update, and a chosen custom
     * thumbnail via thumbnails.set. Every failure is logged with its
     * stage and never fails the session — the broadcast is already
     * live-bound when this runs.
     */
    private fun enrichBroadcast(
        accessToken: String,
        broadcastId: String,
        reused: Boolean,
        metadata: com.jubersaleem.mobilegamingstreamer.BroadcastMetadata,
        sessionTitle: String
    ) {
        try {
            val snippet = VideoMetadataPlan.snippetFor(metadata, !reused, sessionTitle)
            if (snippet != null) {
                if (!directSpend(YouTubeDirectApi.COST_VIDEO_UPDATE)) {
                    CrashCapture.crumb(this, "metadata videos.update skipped: quota guardrail")
                } else {
                    when (
                        val result = YouTubeDirectApi.updateVideoSnippet(
                            UrlConnectionTransport(), accessToken,
                            broadcastId, snippet.title, snippet.description,
                            snippet.tags, snippet.categoryId
                        )
                    ) {
                        is YouTubeChatApi.ApiOutcome.Ok ->
                            CrashCapture.crumb(this, "metadata sent: tags/category/game")
                        is YouTubeChatApi.ApiOutcome.Error -> {
                            directRefund(YouTubeDirectApi.COST_VIDEO_UPDATE)
                            CrashCapture.crumb(
                                this, "metadata videos.update failed: ${result.error.message}"
                            )
                        }
                        YouTubeChatApi.ApiOutcome.TransportFailed -> {
                            directRefund(YouTubeDirectApi.COST_VIDEO_UPDATE)
                            CrashCapture.crumb(this, "metadata videos.update: network unreachable")
                        }
                    }
                }
            }
            val thumbPath = VideoMetadataPlan.thumbnailFor(metadata, !reused)
            if (thumbPath != null) {
                val file = java.io.File(thumbPath)
                if (file.isFile && file.length() > 0) {
                    if (!directSpend(YouTubeDirectApi.COST_THUMBNAIL_SET)) {
                        CrashCapture.crumb(this, "thumbnail thumbnails.set skipped: quota guardrail")
                    } else {
                        val bytes = file.readBytes()
                        when (
                            val result = YouTubeDirectApi.setThumbnail(
                                UrlConnectionTransport(), accessToken,
                                broadcastId, bytes, "image/jpeg"
                            )
                        ) {
                            is YouTubeChatApi.ApiOutcome.Ok ->
                                CrashCapture.crumb(this, "thumbnail uploaded")
                            is YouTubeChatApi.ApiOutcome.Error -> {
                                directRefund(YouTubeDirectApi.COST_THUMBNAIL_SET)
                                CrashCapture.crumb(
                                    this, "thumbnail thumbnails.set failed: ${result.error.message}"
                                )
                            }
                            YouTubeChatApi.ApiOutcome.TransportFailed -> {
                                directRefund(YouTubeDirectApi.COST_THUMBNAIL_SET)
                                CrashCapture.crumb(this, "thumbnail: network unreachable")
                            }
                        }
                    }
                }
            }
        } catch (error: Exception) {
            CrashCapture.crumb(this, "enrichment failed: ${error.javaClass.simpleName}")
        }
    }

    /**
     * Re-encode a picked gallery image into the app's own storage: bounds
     * decode → sample to ≤1280 px wide → JPEG ~88. YouTube's thumbnail
     * upload accepts ≤2 MB; a re-encode guarantees that AND survives the
     * picker process. Returns the stored path, or null when unreadable.
     */
    private fun storePickedThumbnail(uri: android.net.Uri): String? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1280) sample *= 2
            val bitmap = android.graphics.BitmapFactory.Options().run {
                inSampleSize = sample
                contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, this)
                }
            } ?: return null
            val scaled = if (bitmap.width > 1280) {
                val ratio = 1280f / bitmap.width
                android.graphics.Bitmap.createScaledBitmap(
                    bitmap, 1280, (bitmap.height * ratio).toInt().coerceAtLeast(1), true
                )
            } else {
                bitmap
            }
            // The picker may hand over up to a 4 MB image (device ask);
            // YouTube's upload ceiling is a hard 2 MB, so the stored copy
            // steps the JPEG quality down until it fits (a re-encoded
            // 1280px JPEG lands far below that in practice).
            val file = java.io.File(filesDir, "broadcast_thumbnail.jpg")
            for (quality in intArrayOf(88, 80, 72, 64, 56, 48)) {
                file.outputStream().use {
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, it)
                }
                if (file.length() <= 2_097_152L) break
            }
            if (scaled !== bitmap) bitmap.recycle()
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /**
     * P0: apply one ACTIVITY-side GO-LIVE phase transition (pure
     * policy), persist it (process recreation must never resurrect a
     * misleading IDLE), and mirror it to a live overlay over the same
     * status broadcast channel the service uses — the service is not
     * running during these pre-service phases, so without this mirror
     * an armed overlay would show a bare IDLE chip through the whole
     * startup and after a failure.
     */
    private fun applyDirectPhase(
        outcome: com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome
    ) {
        if (outcome.phase == directPhase && outcome.detail == directPhaseDetail) return
        directPhase = outcome.phase
        directPhaseDetail = outcome.detail
        try {
            val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE).edit()
                .putString(RtmpBroadcastService.KEY_DIRECT_PHASE, outcome.phase)
                .putString(RtmpBroadcastService.KEY_DIRECT_DETAIL, outcome.detail)
            if (outcome.failureStage != null) {
                prefs.putString(KEY_LAST_GO_LIVE_FAIL_STAGE, outcome.failureStage)
                    .putString(KEY_LAST_GO_LIVE_FAIL_REASON, outcome.detail)
                    .putBoolean(KEY_LAST_GO_LIVE_FAIL_DISPATCHED, lastGoLiveStartDispatched)
            }
            prefs.apply()
        } catch (_: Exception) {
        }
        CrashCapture.crumb(
            this,
            "direct phase " + outcome.phase +
                (if (outcome.failureStage != null) " stage=" + outcome.failureStage else "")
        )
        // Mirror to a live overlay (implicit broadcast; same-app
        // RECEIVER_NOT_EXPORTED receivers receive it).
        try {
            sendBroadcast(
                Intent(RtmpBroadcastService.ACTION_STATUS)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE, status)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE, outcome.phase)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL, outcome.detail)
            )
        } catch (_: Exception) {
        }
    }

    private fun finishProvisioning(
        generation: Long,
        provisioned: DirectProvisioning.Provisioned?,
        failure: DirectErrors.Failure?
    ) {
        runOnUiThread {
            if (provisionCancelled || !startupGate.isCurrent(generation)) {
                provisioning = false
                return@runOnUiThread
            }
            provisioning = false
            if (failure != null || provisioned == null) {
                broadcastStarting = false
                status = failure?.message ?: "YouTube provisioning failed."
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.ProvisionFailed(status)
                    )
                )
                CrashCapture.crumb(
                    this@MainActivity,
                    "provisioning failed kind=" + (failure?.kind?.name ?: "empty")
                )
                return@runOnUiThread
            }
            CrashCapture.crumb(
                this@MainActivity,
                "provisioning ok reused=" + (provisioned?.reused == true)
            )
            this.provisioned = provisioned
            pendingLive = true
            broadcastStarting = true
            status = "YouTube broadcast ready • Requesting screen/app selection permission…"
            applyDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                    directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.ProvisionOk
                )
            )
            requestProjection()
        }
    }

    /** Direct guardrail spend (activity side; the service shares the slot). */
    private fun directSpend(cost: Int): Boolean {
        return try {
            val prefs = getSharedPreferences(DirectQuota.PREFS, MODE_PRIVATE)
            val spent = DirectQuota.spend(
                prefs.getString(DirectQuota.KEY_LEDGER, null),
                System.currentTimeMillis(), cost
            ) ?: return false
            prefs.edit().putString(DirectQuota.KEY_LEDGER, spent.second).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** P4 refund (activity side; provisioning settles through this). */
    private fun directRefund(cost: Int) {
        try {
            val prefs = getSharedPreferences(DirectQuota.PREFS, MODE_PRIVATE)
            prefs.edit().putString(
                DirectQuota.KEY_LEDGER,
                DirectQuota.refund(
                    prefs.getString(DirectQuota.KEY_LEDGER, null),
                    System.currentTimeMillis(), cost
                )
            ).apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Per-destination profiles, persisted independently.
     *
     * Read fresh at each GO LIVE so an edit on the Stream page is
     * reflected without a restart, and seeded from the current global
     * selection the first time each destination appears (an upgrading
     * user keeps the output they already had).
     */
    private fun destinationProfiles(): Map<String, DestinationProfile> {
        val prefs = getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE)
        var stored = DestinationProfileCodec.decode(
            prefs.getString(DestinationProfileCodec.PREFS_KEY, null)
        )
        val landscape = orientation != "PORTRAIT"
        val fpsValue = fps.toIntOrNull() ?: 30
        // Seed every destination the user can publish to, from the
        // legacy global settings, the first time it appears. Stored
        // profiles are never overwritten by this.
        val known = customDestinations.map { it.id } +
            listOf(CustomDestinationPolicy.YOUTUBE_ID)
        for (id in known) {
            stored = DestinationProfileCodec.migrateLegacySession(
                stored, id, quality, fpsValue, landscape
            )
        }
        return DestinationProfileCodec.retainOnly(stored, known.toSet())
    }

    /**
     * Resolve the session's plan, or set an actionable status and return
     * null so GO LIVE refuses.
     *
     * This is where "change the portrait RTMP, never touch YouTube" is
     * enforced: each destination's stored profile is submitted, and a
     * combination the one-encoder engine cannot honour is named
     * explicitly instead of being silently merged.
     */
    private fun resolveOutputPlan(
        outputs: List<OutputRef>
    ): LiveOutputPlan? {
        val profiles = destinationProfiles()
        // Step 2: the configuration selected by the streaming mode for this GO LIVE
        // (set by resolveDestinationPlan just before this call). Saved profiles are
        // the fallback only.
        val selected = liveSelectedProfiles
        val dualActive = outputs.any { it.id == YouTubeDualVerticalSettings.OUTPUT_ID }
        val pairs = outputs.map { output ->
            val id = if (output.isYouTube) CustomDestinationPolicy.YOUTUBE_ID else output.id
            output.label to (dualProfileOverride(output, dualActive) ?: selected[id] ?: profiles[id] ?: DestinationProfile(
                orientation = if (orientation == "PORTRAIT") {
                    OutputOrientation.PORTRAIT
                } else {
                    OutputOrientation.LANDSCAPE
                },
                quality = quality,
                fps = fps.toIntOrNull() ?: 30
            ))
        }
        val built = LiveOutputPlan.build(pairs)
        return built.getOrElse { failure ->
            status = failure.message ?: "Those output settings cannot run together."
            CrashCapture.crumb(this, "output plan refused: " + (failure.message ?: "?"))
            null
        }
    }

    /** The routing decision plus its encoded v2 plan, from one resolution of each endpoint. */
    private class LiveRouting(
        val routed: DestinationRouting.Routed,
        val decoded: DestinationPlanCodec.Decoded
    )

    /**
     * Phase 3: build the per-destination plan (endpoints + routes).
     *
     * Routes are decided by [DestinationRouting], the same pure logic the
     * tests cover, so the app and the service cannot disagree about which
     * destinations get their own pipeline. A refusal is returned to the
     * caller, which stops GO LIVE with the named reason.
     */
    private fun resolveDestinationPlan(
        outputs: List<OutputRef>,
        directRtmpUrl: String?,
        manualUrl: String
    ): LiveRouting {
        val empty = DestinationPlanCodec.Decoded(emptyList<DestinationPlanCodec.Entry>())
        if (outputs.isEmpty()) {
            return LiveRouting(
                DestinationRouting.Routed(emptyList(), DestinationRouting.Refusal.NoDestinations),
                empty
            )
        }
        val profiles = destinationProfiles()
        val dualActive = outputs.any { it.id == YouTubeDualVerticalSettings.OUTPUT_ID }
        val requestedRaw = outputs.map { output ->
            val id = if (output.isYouTube) CustomDestinationPolicy.YOUTUBE_ID else output.id
            val profile = dualProfileOverride(output, dualActive) ?: profiles[id] ?: DestinationProfile(
                orientation = if (orientation == "PORTRAIT") {
                    OutputOrientation.PORTRAIT
                } else {
                    OutputOrientation.LANDSCAPE
                },
                quality = quality,
                fps = fps.toIntOrNull() ?: 30
            )
            val url = when {
                output.isYouTube && directRtmpUrl != null -> directRtmpUrl
                output.isYouTube -> ""
                // The vertical feed never falls back to the generic manual URL:
                // a missing second key stops the session by name instead.
                output.id == YouTubeDualVerticalSettings.OUTPUT_ID ->
                    YouTubeDualVerticalSettings.publishUrl(this).orEmpty()
                else -> customOutputUrl(output) ?: manualUrl
            }
            DestinationRouting.Requested(
                destinationId = id,
                label = output.label,
                profile = profile,
                endpointConfigured = url.isNotBlank()
            ) to url
        }
        // Preflight over the complete endpoints, before routing. A blank URL is
        // left to the routing check, which names the missing destination.
        val planned = outputs.zip(requestedRaw).map { (output, entry) ->
            PlannedEndpoint(output.label, plannedRole(output), entry.second)
        }
        if (planned.none { it.url.isBlank() }) {
            YouTubeDualStreamPolicy.preflight(planned)?.let { reason ->
                CrashCapture.crumb(this, "ingest preflight refused")
                return LiveRouting(
                    DestinationRouting.Routed(
                        emptyList(),
                        DestinationRouting.Refusal.IngestConflict(reason)
                    ),
                    DestinationPlanCodec.Decoded(emptyList<DestinationPlanCodec.Entry>())
                )
            }
        }
        // Step 2: the streaming mode turns each saved profile into the configuration
        // this device advertises. A selection that cannot run stops the session with a
        // named reason. Nothing is lowered silently: each change is shown before start.
        val report = StreamingProfileSelector.selectAll(
            requests = requestedRaw.map { (req, _) ->
                StreamRequest(req.destinationId, req.label, req.profile)
            },
            mode = streamingMode,
            evidence = encoderEvidence,
            lastUplinkKbps = lastMeasuredUplinkKbps()
        )
        report.refusal()?.let { (label, reason) ->
            return LiveRouting(
                DestinationRouting.Routed(emptyList(), DestinationRouting.Refusal.InvalidProfile(label, reason)),
                empty
            )
        }
        val selectedById = report.selections.mapNotNull { s -> s.selected?.let { s.destinationId to it } }.toMap()
        liveSelectedProfiles = selectedById
        val requested = requestedRaw.map { (req, url) ->
            req.copy(profile = selectedById[req.destinationId] ?: req.profile) to url
        }
        val routed = DestinationRouting.route(
            requested.map { it.first },
            capabilityProbe = liveCapabilityProbe()
        )
        if (!routed.isStartable) return LiveRouting(routed, empty)
        val urlById = requested.associate { (req, url) -> req.destinationId to url }
        val bound = routed.bound.map { item ->
            DestinationPlanCodec.BoundOutput(
                destinationId = item.destinationId,
                profile = item.profile,
                independent = item.route == DestinationRouting.Route.INDEPENDENT_PIPELINE,
                url = urlById[item.destinationId].orEmpty()
            )
        }
        return LiveRouting(
            routed,
            DestinationPlanCodec.build(
                bound,
                labels = requested.map { it.first }.associate { it.destinationId to it.label }
            )
        )
    }

    /**
     * Whether this device can encode one profile. Read once per resolution
     * from the platform codec list, so the refusal happens before the service
     * is started rather than after it.
     */
    private fun liveCapabilityProbe(): (DestinationProfile) -> Boolean {
        val encoders = EncoderCapabilityProbe.listSurfaceAvcEncoders()
        return { profile ->
            val (w, h) = profile.dimensions()
            encoders.isNotEmpty() &&
                EncoderCapabilityProbe.isComboSupported(
                    encoders, w, h, DestinationProfileRules.snapFps(profile.fps)
                )
        }
    }

    private fun provisioningNowIso(): String {
        return try {
            val format = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            format.timeZone = java.util.TimeZone.getTimeZone("UTC")
            format.format(java.util.Date())
        } catch (_: Exception) {
            "2026-11-23T00:00:00Z"
        }
    }

    /**
     * Part A/E destination store: load records + selection, migrating
     * the legacy single server/key setup once (the legacy server
     * becomes the `default` record; its key keeps living in the
     * legacy vault slot, which the default record reads until the
     * user re-saves it from the new UI).
     */
    private fun loadCustomDestinations() {
        val prefs = getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE)
        var customs = try {
            CustomDestinationCodec.decode(prefs.getString(CustomDestinationCodec.PREFS_KEY, null))
        } catch (_: Exception) {
            emptyList()
        }
        liveSelection = try {
            LiveSelectionCodec.decode(prefs.getString(LiveSelectionCodec.PREFS_KEY, null))
        } catch (_: Exception) {
            LiveSelection()
        }
        if (customs.isEmpty() && StreamUrlValidator.isValidRtmpServerUrl(server.trim())) {
            CustomDestinationPolicy.migrateLegacy(server.trim())?.let {
                customs = listOf(it)
                persistCustomDestinations(customs)
            }
        }
        // Clamp the selection to records that still exist; a fresh
        // store with a legacy non-NONE destination maps forward.
        // The live Manual RTMP record counts as known, so a saved selection of it
        // survives a launch even before the server has been saved.
        val known = CustomDestinationPolicy.withLiveManual(customs, server.trim())
            .map { it.id }.toSet()
        val legacyId = CustomDestinationPolicy.LEGACY_ID.takeIf { it in known }
        liveSelection = if (liveSelection.isEmpty() && destination != StreamDestination.NONE) {
            LiveSelectionPolicy.fromLegacy(destination, legacyId)
        } else {
            liveSelection.copy(customIds = liveSelection.customIds.filter { it in known })
        }
        customDestinations = customs
    }

    /**
     * Save ONE destination's output profile (Stage 0 per-destination
     * editor). Every other destination is untouched.
     *
     * The profile is validated before it is stored: a setting the
     * encoder gate would refuse must not survive a restart looking
     * saved. The status line reports exactly what happened either way.
     */
    private fun saveDestinationProfile(id: String, profile: DestinationProfile) {
        val problem = DestinationProfileRules.validate(profile)
        if (problem != null) {
            status = problem
            CrashCapture.crumb(this, "destination profile refused: " + id)
            return
        }
        val next = DestinationProfileCodec.put(destinationProfiles(), id, profile)
        persistDestinationProfiles(next)
        val (w, h) = profile.dimensions()
        status = "Saved ${profile.label()} (${w}x$h) for " +
            (if (id == CustomDestinationPolicy.YOUTUBE_ID) {
                CustomDestinationPolicy.YOUTUBE_LABEL
            } else {
                customDestinations.firstOrNull { it.id == id }?.displayName() ?: id
            })
        // The capability banner is per-orientation and per-quality, so a
        // profile edit can change what this device can actually encode.
        refreshEncoderSupport()
    }

    /** Persist the whole per-destination profile map (versioned codec). */
    private fun persistDestinationProfiles(profiles: Map<String, DestinationProfile>) {
        try {
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(
                    DestinationProfileCodec.PREFS_KEY,
                    DestinationProfileCodec.encode(profiles)
                )
                .apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Profiles for the destinations the user can edit right now, in
     * stable id order (YouTube first, then customs by creation/order).
     * This is the editor model: id → the profile that will really be
     * used, seeded when absent.
     */
    private fun editableDestinationProfiles(): Map<String, DestinationProfile> {
        val profiles = destinationProfiles()
        val out = linkedMapOf<String, DestinationProfile>()
        out[CustomDestinationPolicy.YOUTUBE_ID] =
            profiles[CustomDestinationPolicy.YOUTUBE_ID] ?: DestinationProfile()
        for (custom in customDestinations) {
            out[custom.id] = profiles[custom.id] ?: DestinationProfile()
        }
        return out
    }

    /**
     * The GO LIVE compatibility line for the current selection, or null
     * when the selection can start.
     *
     * Uses the SAME objects GO LIVE uses ([destinationProfiles] →
     * [LiveOutputPlan.build]), so the card cannot drift from the gate.
     * A differing profile is reported here *before* the tap, which is
     * the whole point of saving profiles independently.
     */
    private fun outputPlanPreview(): String? {
        val outputs = planOutputs(currentLiveSelection())
        if (outputs.isEmpty()) return null
        val profiles = destinationProfiles()
        val dualActive = outputs.any { it.id == YouTubeDualVerticalSettings.OUTPUT_ID }
        val pairs = outputs.map { output ->
            val id = if (output.isYouTube) {
                CustomDestinationPolicy.YOUTUBE_ID
            } else {
                output.id
            }
            output.label to (dualProfileOverride(output, dualActive) ?: profiles[id] ?: DestinationProfile())
        }
        val built = LiveOutputPlan.build(pairs)
        built.getOrNull()?.let { return it.describe() }
        // Differing outputs run on their own pipelines. Any invalid profile
        // still yields no preview.
        if (pairs.any { DestinationProfileRules.validate(it.second) != null }) return null
        return pairs.joinToString(" + ") { (label, profile) ->
            val (w, h) = profile.dimensions()
            "$label ${w}x$h · own encoder"
        }
    }

    /** Persist the destination records (key-free; keys live in vault slots). */
    private fun persistCustomDestinations(customs: List<CustomRtmpDestination>) {
        try {
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(CustomDestinationCodec.PREFS_KEY, CustomDestinationCodec.encode(customs))
                .apply()
        } catch (_: Exception) {
        }
        customDestinations = customs
    }

    /** Persist the multi-select GO LIVE selection. */
    private fun persistLiveSelection(selection: LiveSelection) {
        try {
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(LiveSelectionCodec.PREFS_KEY, LiveSelectionCodec.encode(selection))
                .apply()
        } catch (_: Exception) {
        }
        liveSelection = selection
    }

    /** Vault slot for one custom destination's stream key. */
    private fun customKeySlot(id: String) = "custom_rtmp_key_$id"

    /**
     * Read one custom destination's key (memory only, never logged).
     * The migrated `default` record prefers the legacy vault slot
     * (the Stream page writes there), falling back to its own slot;
     * every other record reads its own slot only.
     */
    private fun readCustomKey(id: String): String? {
        return try {
            if (id == CustomDestinationPolicy.LEGACY_ID) {
                StreamKeyVault.load(this)?.ifBlank { null }
                    ?: StreamKeyVault.loadSecret(this, customKeySlot(id))?.ifBlank { null }
            } else {
                StreamKeyVault.loadSecret(this, customKeySlot(id))?.ifBlank { null }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * GO LIVE selection truth. Prefer the persisted multi-select
     * selection when it names at least one output; fall back to the
     * legacy destination mapping so existing single-manual/dual users
     * keep working without reconfiguration.
     */
    private fun currentLiveSelection(): LiveSelection {
        val records = liveCustomRecords()
        val legacyId = CustomDestinationPolicy.LEGACY_ID
            .takeIf { id -> records.any { it.id == id } }
        val legacy = LiveSelectionPolicy.fromLegacy(destination, legacyId)
        if (!liveSelection.isEmpty()) {
            // Keep legacy enum in sync for old UI surfaces, but trust
            // the explicit multi-select for the actual GO LIVE handoff.
            return liveSelection
        }
        return legacy
    }

    /** Sync legacy destination enum and the multi-select selection. */
    private fun setLegacyDestination(next: StreamDestination) {
        destination = next
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(StreamDestinationPolicy.KEY_SELECTED, next.name)
            .apply()
        val legacyId = CustomDestinationPolicy.LEGACY_ID
            .takeIf { id -> liveCustomRecords().any { it.id == id } }
        persistLiveSelection(LiveSelectionPolicy.fromLegacy(next, legacyId))
    }

    /** Toggle one custom destination in the GO LIVE multi-select. */
    private fun toggleCustomDestinationSelection(id: String, selected: Boolean) {
        val ids = liveSelection.customIds.toMutableList()
        if (selected) {
            if (id !in ids) ids.add(id)
        } else {
            ids.remove(id)
        }
        val next = liveSelection.copy(customIds = ids)
        persistLiveSelection(next)
        destination = LiveSelectionPolicy.toLegacy(next)
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(StreamDestinationPolicy.KEY_SELECTED, destination.name)
            .apply()
    }

    /** Enable or disable the YouTube Dual-stream vertical feed. */
    private fun setYouTubeDualVerticalEnabled(on: Boolean) {
        YouTubeDualVerticalSettings.setEnabled(this, on)
        dualVerticalTick += 1
    }

    /**
     * Save the vertical RTMPS URL and second key. Returns the named error for
     * the settings page, or null. The key is written only to the vault.
     */
    private fun saveYouTubeDualVertical(server: String, secondKey: String): String? {
        val error = YouTubeDualVerticalSettings.save(this, server, secondKey)
        dualVerticalTick += 1
        status = error ?: "YouTube vertical feed saved"
        return error
    }

    private fun clearYouTubeDualKey() {
        YouTubeDualVerticalSettings.clearKey(this)
        dualVerticalTick += 1
        status = "YouTube vertical key removed"
    }

    /** Toggle the YouTube leg in the GO LIVE multi-select. */
    private fun toggleYouTubeSelection(selected: Boolean) {
        val next = liveSelection.copy(youtube = selected)
        persistLiveSelection(next)
        destination = LiveSelectionPolicy.toLegacy(next)
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(StreamDestinationPolicy.KEY_SELECTED, destination.name)
            .apply()
    }

    private fun hasCustomKey(id: String): Boolean {
        // The Manual RTMP key typed in this session counts even when "remember key"
        // is off. GO LIVE already uses it, so the toggle must agree with GO LIVE.
        if (id == CustomDestinationPolicy.LEGACY_ID && key.isNotBlank()) return true
        return try {
            readCustomKey(id)?.isNotBlank() == true
        } catch (_: Exception) {
            false
        }
    }

    private fun computeGoLiveBlockReason(): String? {
        val selection = currentLiveSelection()
        return LiveSelectionPolicy.blockReason(
            selection = selection,
            customs = liveCustomRecords(),
            hasKey = { hasCustomKey(it) },
            youTubeLinked = isYouTubeLinked(),
            youTubeChannelMissing = isYouTubeChannelMissing()
        )
    }

    /**
     * Stream control centre: ONE card per destination (phase 2). The
     * card's toggle IS the GO LIVE selection, so every configured
     * destination appears (not just the enabled ones). Live dots come
     * from the broadcast service's own outputs line.
     */
    private fun buildDestinationCards(): List<DestinationCard> {
        val selection = currentLiveSelection()
        val profiles = destinationProfiles()
        val cards = mutableListOf<DestinationCard>()
        val vertical = dualVerticalTick.let { YouTubeDualVerticalSettings.read(this@MainActivity) }
        cards.add(
            DestinationCard(
                id = "YOUTUBE",
                name = "YouTube",
                detail = (profiles[CustomDestinationPolicy.YOUTUBE_ID] ?: DestinationProfile()).label() +
                    if (isYouTubeLinked()) " · Connected" else " · Not connected",
                enabled = selection.youtube,
                live = DestinationCardsUi.isLive(outputsLine, "YouTube")
            )
        )
        // The vertical feed only shows once its ingest + key are set up
        // (the YouTube card's sheet links the Account page until then).
        if (vertical.serverUrl.isNotBlank() && vertical.keySaved) {
            cards.add(
                DestinationCard(
                    id = "YOUTUBE_VERTICAL",
                    name = "YouTube vertical",
                    detail = "Backup ingest · Ready",
                    enabled = vertical.enabled,
                    live = DestinationCardsUi.isLive(outputsLine, "YouTube vertical")
                )
            )
        }
        customDestinations.forEach { custom ->
            val profile = profiles[custom.id] ?: DestinationProfile()
            val hasKey = hasCustomKey(custom.id)
            val validUrl = StreamUrlValidator.isValidRtmpServerUrl(custom.serverUrl)
            cards.add(
                DestinationCard(
                    id = "CUSTOM:${custom.id}",
                    name = custom.displayName(),
                    detail = profile.label() + when {
                        !validUrl -> " · Invalid URL"
                        !hasKey -> " · Key missing"
                        else -> " · Ready"
                    },
                    enabled = custom.id in selection.customIds,
                    live = DestinationCardsUi.isLive(outputsLine, custom.displayName())
                )
            )
        }
        return cards
    }

    /** Stream control centre: pre-flight from real permissions + service state. */
    private fun buildPreflight(): List<PreflightRow> {
        val micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val blockReason = computeGoLiveBlockReason()
        val encoderState = VideoCapabilityGate.stateOf(
            profileStates, quality, fps.toIntOrNull() ?: 30
        )
        return listOf(
            PreflightRow(
                "Screen capture",
                if (captureActive || broadcastActive) "ACTIVE" else "READY",
                if (captureActive || broadcastActive) ClayTone.Live else ClayTone.Idle
            ),
            PreflightRow(
                "Microphone",
                if (micOk) "GRANTED" else "MISSING",
                if (micOk) ClayTone.Active else ClayTone.Warning
            ),
            PreflightRow(
                "Audio config",
                audioMode,
                ClayTone.Idle
            ),
            PreflightRow(
                "Destinations",
                if (blockReason == null) "READY" else "BLOCKED",
                if (blockReason == null) ClayTone.Active else ClayTone.Warning
            ),
            PreflightRow(
                "Encoder",
                when (encoderState) {
                    CapabilityState.SUPPORTED -> "SUPPORTED"
                    CapabilityState.UNSUPPORTED -> "CHECK"
                    else -> "UNVERIFIED"
                },
                if (encoderState == CapabilityState.SUPPORTED) ClayTone.Active else ClayTone.Warning
            ),
            PreflightRow(
                "Service",
                if (broadcastActive) "LIVE" else if (broadcastStarting) "STARTING" else "STOPPED",
                if (broadcastActive) ClayTone.Live else ClayTone.Idle
            )
        )
    }

    private fun buildSceneStatusLine(): String {
        val active = scenes.firstOrNull { it.id == activeSceneId }
        if (active == null) return "No active scene"
        return if (broadcastActive) "Active · on air" else "Active · standby"
    }

    /** Output Layout: one independent card per destination. */
    private fun buildOutputLayoutDestinations(): List<OutputLayoutDestination> {
        val selection = currentLiveSelection()
        val profiles = destinationProfiles()
        val out = mutableListOf<OutputLayoutDestination>()
        // YouTube
        run {
            val profile = profiles[CustomDestinationPolicy.YOUTUBE_ID] ?: DestinationProfile()
            val linked = isYouTubeLinked()
            val selectable = linked
            out.add(
                OutputLayoutDestination(
                    id = CustomDestinationPolicy.YOUTUBE_ID,
                    name = "YouTube",
                    initial = "YT",
                    detail = if (linked) "Connected" else "Not connected — connect in Accounts",
                    chip = when {
                        !linked -> "OFF"
                        selection.youtube -> "ON"
                        else -> "OFF"
                    },
                    chipTone = when {
                        !linked -> ClayTone.Warning
                        selection.youtube -> ClayTone.Active
                        else -> ClayTone.Idle
                    },
                    enabled = selection.youtube,
                    selectable = selectable,
                    profile = profile
                )
            )
        }
        // Custom RTMP destinations: the stored records plus the live Manual RTMP
        // record. A Manual RTMP row always shows, even before a server is set,
        // so the user can see what to fix.
        val records = liveCustomRecords()
        if (records.none { it.id == CustomDestinationPolicy.LEGACY_ID }) {
            out.add(
                OutputLayoutDestination(
                    id = CustomDestinationPolicy.LEGACY_ID,
                    name = CustomDestinationPolicy.LEGACY_NAME,
                    initial = "MR",
                    detail = "Server URL missing. Add it on the Stream page.",
                    chip = "OFF",
                    chipTone = ClayTone.Warning,
                    enabled = false,
                    selectable = false,
                    profile = profiles[CustomDestinationPolicy.LEGACY_ID] ?: DestinationProfile()
                )
            )
        }
        records.forEach { custom ->
            val profile = profiles[custom.id] ?: DestinationProfile()
            val validUrl = StreamUrlValidator.isValidRtmpServerUrl(custom.serverUrl)
            val hasKey = hasCustomKey(custom.id)
            val selectable = validUrl && hasKey
            val enabled = selection.customIds.contains(custom.id)
            out.add(
                OutputLayoutDestination(
                    id = custom.id,
                    name = custom.displayName(),
                    initial = custom.displayName().take(2).uppercase(),
                    detail = when {
                        !validUrl -> "Invalid server URL"
                        !hasKey -> "Stream key missing"
                        else -> "Server and key saved"
                    },
                    chip = when {
                        !selectable -> "OFF"
                        enabled -> "ON"
                        else -> "OFF"
                    },
                    chipTone = when {
                        !selectable -> ClayTone.Warning
                        enabled -> ClayTone.Active
                        else -> ClayTone.Idle
                    },
                    enabled = enabled,
                    selectable = selectable,
                    profile = profile
                )
            )
        }
        // Step 2: show what the current mode would run for each destination, so the
        // card can state requested versus selected before the user goes live.
        return out.map { dest ->
            dest.copy(
                selection = StreamingProfileSelector.selectOne(
                    destinationId = dest.id,
                    label = dest.name,
                    requested = dest.profile,
                    mode = streamingMode,
                    evidence = encoderEvidence,
                    lastUplinkKbps = lastMeasuredUplinkKbps()
                )
            )
        }
    }

    /**
     * Network memory: the delivered uplink the ABR governor measured in
     * the previous session (0 = none). Selection uses it to start at a
     * sustainable rate instead of the top of the capability ladder
     * (device-reported: a weak uplink starved YouTube's ingest and the
     * broadcast never confirmed LIVE).
     */
    private fun lastMeasuredUplinkKbps(): Int = try {
        NetworkMemory.decode(
            getSharedPreferences(NetworkMemory.PREFS, MODE_PRIVATE)
                .getString(NetworkMemory.KEY, null)
        )
    } catch (_: Exception) {
        0
    }

    private fun loadStreamingMode() {
        streamingMode = StreamingModeCodec.decode(
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE)
                .getString(StreamingModeCodec.PREFS_KEY, null)
        )
    }

    /**
     * Persist the mode. Saved destination profiles are never touched, so switching
     * modes never changes custom values. A running broadcast keeps its encoders.
     */
    // Named saveStreamingMode, not setStreamingMode: the delegated `streamingMode`
    // property already generates a setStreamingMode(StreamingMode) JVM setter, and
    // a same-signature function is a platform declaration clash.
    private fun saveStreamingMode(mode: StreamingMode) {
        streamingMode = mode
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putString(StreamingModeCodec.PREFS_KEY, StreamingModeCodec.encode(mode))
            .apply()
        status = if (broadcastActive) {
            "${mode.label} saved. The running broadcast keeps its settings; the mode applies at the next GO LIVE."
        } else {
            "${mode.label} selected. It applies at the next GO LIVE."
        }
    }

    /**
     * Signed in but the Google account has no YouTube channel
     * (`youtubeSignupRequired`). The chat worker records this after
     * its channels.list probe; it is memory-only on the bus and
     * cleared on a fresh grant, so it can never linger past a
     * genuine account switch.
     */
    private fun isYouTubeChannelMissing(): Boolean {
        return try {
            ChatBus.current.notes["YOUTUBE:channel_missing"] == "1"
        } catch (_: Exception) {
            false
        }
    }

    private fun addCustomDestination(name: String, server: String, streamKey: String) {
        val trimmedName = name.trim()
        val trimmedServer = server.trim()
        val trimmedKey = streamKey.trim()
        if (!CustomDestinationPolicy.isValidName(trimmedName)) {
            status = "Enter a platform name (1–48 characters)."
            return
        }
        if (!StreamUrlValidator.isValidRtmpServerUrl(trimmedServer)) {
            status = "Enter a valid RTMP server URL, such as rtmp://server.example/live"
            return
        }
        if (trimmedKey.isBlank()) {
            status = "Enter the stream key for this destination."
            return
        }
        if (customDestinations.size >= CustomDestinationPolicy.MAX_DESTINATIONS) {
            status = "You can save up to ${CustomDestinationPolicy.MAX_DESTINATIONS} custom destinations."
            return
        }
        val now = System.currentTimeMillis()
        val id = CustomDestinationPolicy.newId(now, (now xor trimmedName.hashCode().toLong()).toInt())
        val entry = CustomRtmpDestination(
            id = id,
            name = trimmedName,
            serverUrl = trimmedServer,
            createdAtMs = now,
            updatedAtMs = now
        )
        try {
            StreamKeyVault.saveSecret(this, customKeySlot(id), trimmedKey)
        } catch (error: Exception) {
            status = "Could not securely save the stream key: " + (error.message ?: "Android Keystore unavailable")
            return
        }
        persistCustomDestinations(CustomDestinationPolicy.upsert(customDestinations, entry))
        status = "Destination saved"
    }

    private fun updateCustomDestination(id: String, name: String, server: String, streamKey: String?) {
        val existing = customDestinations.firstOrNull { it.id == id } ?: run {
            status = "Destination no longer exists."
            return
        }
        val trimmedName = name.trim()
        val trimmedServer = server.trim()
        if (!CustomDestinationPolicy.isValidName(trimmedName)) {
            status = "Enter a platform name (1–48 characters)."
            return
        }
        if (!StreamUrlValidator.isValidRtmpServerUrl(trimmedServer)) {
            status = "Enter a valid RTMP server URL, such as rtmp://server.example/live"
            return
        }
        val trimmedKey = streamKey?.trim()
        if (trimmedKey != null) {
            if (trimmedKey.isEmpty()) {
                status = "Enter the stream key for this destination."
                return
            }
            try {
                if (id == CustomDestinationPolicy.LEGACY_ID) {
                    StreamKeyVault.save(this, trimmedKey)
                }
                StreamKeyVault.saveSecret(this, customKeySlot(id), trimmedKey)
            } catch (error: Exception) {
                status = "Could not securely save the stream key: " + (error.message ?: "Android Keystore unavailable")
                return
            }
            if (id == CustomDestinationPolicy.LEGACY_ID) {
                this.key = trimmedKey
                this.server = trimmedServer
            }
        }
        val updated = existing.copy(
            name = trimmedName,
            serverUrl = trimmedServer,
            updatedAtMs = System.currentTimeMillis()
        )
        persistCustomDestinations(CustomDestinationPolicy.upsert(customDestinations, updated))
        if (id == CustomDestinationPolicy.LEGACY_ID) {
            this.server = trimmedServer
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(StreamDestinationPolicy.KEY_SAVED_SERVER, trimmedServer)
                .apply()
        }
        status = "Destination updated"
    }

    private fun deleteCustomDestination(id: String) {
        val existed = customDestinations.any { it.id == id }
        if (!existed) return
        try {
            StreamKeyVault.clearSecret(this, customKeySlot(id))
        } catch (_: Exception) { }
        if (id == CustomDestinationPolicy.LEGACY_ID) {
            try { StreamKeyVault.clear(this) } catch (_: Exception) { }
            key = ""
        }
        val nextCustoms = CustomDestinationPolicy.remove(customDestinations, id)
        persistCustomDestinations(nextCustoms)
        val nextSelection = liveSelection.copy(customIds = liveSelection.customIds.filter { it != id })
        persistLiveSelection(nextSelection)
        destination = LiveSelectionPolicy.toLegacy(nextSelection)
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(StreamDestinationPolicy.KEY_SELECTED, destination.name)
            .apply()
        status = "Destination deleted"
    }

    /**
     * The custom records GO LIVE resolves against: the stored list, plus the
     * Manual RTMP record built from the live server field when it is valid and
     * not yet saved. Without this the Manual RTMP leg was silently dropped.
     */
    private fun liveCustomRecords(): List<CustomRtmpDestination> {
        val live = server.trim()
        if (!StreamUrlValidator.isValidRtmpServerUrl(live)) return customDestinations
        return CustomDestinationPolicy.withLiveManual(customDestinations, live)
    }

    /**
     * The GO LIVE outputs for [selection]: the YouTube and custom outputs in
     * order, plus the YouTube Dual-stream vertical feed when it is enabled.
     */
    private fun planOutputs(selection: LiveSelection): List<OutputRef> {
        val base = LiveSelectionPolicy.orderedOutputs(selection, liveCustomRecords())
        if (!selection.youtube || !YouTubeDualVerticalSettings.isEnabled(this)) return base
        return base + OutputRef(
            id = YouTubeDualVerticalSettings.OUTPUT_ID,
            label = YouTubeDualVerticalSettings.OUTPUT_LABEL,
            serverUrl = "",
            isYouTube = false
        )
    }

    /**
     * Dual-stream profiles. When the vertical feed is active the horizontal
     * YouTube feed is 2560x1440 at 60 fps and the vertical is 1080x1920 at
     * 60 fps, composed independently. Null leaves the saved profile in charge.
     */
    private fun dualProfileOverride(output: OutputRef, dualActive: Boolean): DestinationProfile? =
        when {
            output.id == YouTubeDualVerticalSettings.OUTPUT_ID ->
                YouTubeDualStreamPolicy.VERTICAL_PROFILE
            output.isYouTube && dualActive -> YouTubeDualStreamPolicy.HORIZONTAL_PROFILE
            else -> null
        }

    private fun plannedRole(output: OutputRef): PlannedEndpoint.Role = when {
        output.id == YouTubeDualVerticalSettings.OUTPUT_ID -> PlannedEndpoint.Role.DUAL_VERTICAL
        output.isYouTube -> PlannedEndpoint.Role.DIRECT_YOUTUBE
        else -> PlannedEndpoint.Role.CUSTOM
    }

    /** Full publish URL for one resolved custom output (null when keyless). */
    private fun customOutputUrl(output: OutputRef): String? {
        if (output.id == YouTubeDualVerticalSettings.OUTPUT_ID) {
            return YouTubeDualVerticalSettings.publishUrl(this)
        }
        if (output.isYouTube) return null
        // The legacy default rides the LIVE Stream-page fields (which
        // GO LIVE just validated + vaulted); every other record rides
        // its stored server + vault slot.
        if (output.id == CustomDestinationPolicy.LEGACY_ID) {
            if (key.isBlank()) return null
            return server.trimEnd('/') + "/" + key.trim()
        }
        val key = readCustomKey(output.id)?.trim().orEmpty()
        if (key.isEmpty()) return null
        return output.serverUrl.trimEnd('/') + "/" + key
    }

    /** Explicit destination save: validated server to prefs, key per the remember toggle. */
    private fun saveDestination() {
        val normalizedServer = server.trim()
        val manual = StreamDestinationPolicy.manualStatus(normalizedServer, key.isNotBlank())
        if (manual == ManualRtmpStatus.MISSING_SERVER || manual == ManualRtmpStatus.INVALID_SERVER) {
            status = StreamDestinationPolicy.goLiveBlockReason(
                StreamDestination.MANUAL_RTMP, manual
            ) ?: "Enter a valid RTMP server URL"
            return
        }
        server = normalizedServer
        key = key.trim()
        getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(StreamDestinationPolicy.KEY_SAVED_SERVER, normalizedServer)
            .apply()
        if (rememberStreamKey && key.isNotBlank()) {
            try {
                StreamKeyVault.save(this, key)
            } catch (error: Exception) {
                status = "Could not securely save the stream key: " + (error.message ?: "Android Keystore unavailable")
                return
            }
        } else if (!rememberStreamKey) {
            StreamKeyVault.clear(this)
        }
        status = if (key.isBlank()) {
            "Server saved — add your stream key to go live"
        } else {
            "Destination saved"
        }
    }

    /** Persist the picture mode; live-switch the running stream without re-consent. */
    private fun pushVisualQuality() {
        getSharedPreferences(VisualQualityPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(VisualQualityPolicy.KEY_MODE, visualMode.name)
            .putString(VisualQualityPolicy.KEY_CUSTOM, VisualQualityPolicy.encode(visualCustom))
            .apply()
        // Only a running broadcast gets the live command (prepare-time
        // application covers the next start; never wake an idle service).
        if (broadcastActive || broadcastStarting) {
            try {
                startService(
                    Intent(this, RtmpBroadcastService::class.java)
                        .setAction(RtmpBroadcastService.ACTION_SET_VISUAL_QUALITY)
                        .putExtra(RtmpBroadcastService.EXTRA_VISUAL_MODE, visualMode.name)
                        .putExtra(
                            RtmpBroadcastService.EXTRA_VISUAL_CUSTOM,
                            VisualQualityPolicy.encode(visualCustom)
                        )
                )
            } catch (_: Exception) {
            }
        }
    }

    // ---- H5 scene editor mutations (write-through to prefs) ----

    private fun persistScenes() {
        // K2 single funnel: every scene mutation rebinds placements
        // (deterministic implicit ids — no churn) and persists scenes
        // + sources together, so refs can never dangle on disk.
        val bound = SceneSourceRegistry.bindScenes(scenes, sceneSources)
        scenes = bound.scenes
        sceneSources = bound.sources
        ScenePrefsStore.save(this, scenes, activeSceneId ?: "", sceneSources, sceneThemes)
        editorState.retainScenes(scenes.map { it.id })
        persistNav()
    }

    /** Mirrors [studioNav] into composition + persists page/route/selections. */
    private fun syncSceneRoute() {
        sceneRoute = studioNav.current
        persistNav()
    }

    /** Opens the page the floating card asked for (see FloatingControlService.EXTRA_OPEN_PAGE). */
    private fun applyRequestedPage(launchIntent: Intent?) {
        val requested = launchIntent?.getStringExtra(FloatingControlService.EXTRA_OPEN_PAGE) ?: return
        if (requested in knownStudioPages) {
            page = requested
            persistNav()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyRequestedPage(intent)
    }

    private fun persistNav() {
        ScenePrefsStore.saveNav(
            this, page, studioNav.encode(),
            encodeEditorSelections(editorState.snapshot())
        )
    }

    override fun onPause() {
        super.onPause()
        // Process-death safety for the cheap nav state (scenes
        // already write through on every mutation).
        persistNav()
    }

    /**
     * K10 export: the whole studio (scenes, sources, collections,
     * themes) as one versioned exchange file. Pure encoding; the
     * activity only moves bytes into the user's chosen document.
     */
    private fun exportStudio() {
        try {
            exportPicker.launch("mobile-gaming-studio.mgs.txt")
        } catch (_: Exception) {
            sceneError = "Couldn't open the file picker for export."
        }
    }

    private fun onExportTargetPicked(uri: Uri?) {
        if (uri == null) return
        try {
            val payload = SceneExchange.exportPackage(scenes, sceneSources, sceneCollections, sceneThemes)
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            } ?: run {
                sceneError = "Couldn't write the export file."
                return
            }
            sceneError = null
        } catch (_: Exception) {
            sceneError = "Couldn't write the export file."
        }
    }

    /** K10 import step 1: pick a file; step 2 parses into a preview. */
    private fun importStudio() {
        try {
            importPicker.launch(arrayOf("text/plain"))
        } catch (_: Exception) {
            sceneError = "Couldn't open the file picker for import."
        }
    }

    private fun onImportFilePicked(uri: Uri?) {
        if (uri == null) return
        try {
            val raw = readCappedText(uri, SceneExchange.MAX_EXCHANGE_CHARS + 1)
            when (val result = SceneExchange.previewImport(raw)) {
                is SceneExchange.ImportResult.Rejected -> {
                    pendingImportPreview = null
                    sceneError = result.reason
                }
                is SceneExchange.ImportResult.Parsed -> {
                    pendingImportPreview = result.preview
                    sceneError = null
                }
            }
        } catch (_: Exception) {
            pendingImportPreview = null
            sceneError = "Couldn't read that file."
        }
    }

    /** Bounded read: never holds more than [cap] chars in memory. */
    private fun readCappedText(uri: Uri, cap: Int): String {
        val out = StringBuilder()
        contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(8_192)
            while (out.length < cap) {
                val read = stream.read(buffer)
                if (read <= 0) break
                val remaining = cap - out.length
                val chunk = String(buffer, 0, read, Charsets.UTF_8)
                out.append(if (chunk.length > remaining) chunk.take(remaining) else chunk)
            }
        }
        return out.toString()
    }

    /**
     * K10 import step 3: merge the confirmed preview (fresh ids, refs
     * rewritten, caps enforced) through the standard persist funnels —
     * the K2 bind reconciles any refs the file left dangling. Any
     * cap overflow is reported, never silent.
     */
    private fun confirmImport() {
        val preview = pendingImportPreview ?: return
        pendingImportPreview = null
        try {
            val report = SceneExchange.commit(preview, scenes, sceneSources, sceneCollections, sceneThemes)
            scenes = report.scenes
            sceneSources = report.sources
            sceneCollections = report.collections
            sceneThemes = report.themes
            persistScenes()
            persistCollections()
            val dropped = report.droppedScenes + report.droppedSources +
                report.droppedCollections + report.droppedThemes
            val imported = report.importedScenes + report.importedSources +
                report.importedCollections + report.importedThemes
            sceneError = if (dropped > 0) {
                "Imported $imported item(s); $dropped didn't fit and were skipped."
            } else {
                null
            }
        } catch (_: Exception) {
            sceneError = "Couldn't apply that import."
        }
    }

    private fun dismissImport() {
        pendingImportPreview = null
    }

    private fun persistCollections() {
        // Re-resolve through the pure save core so activity state
        // stays canonical (unknown selections fall back, never linger).
        val resolved = SceneCollectionCodec.resolveCollectionSave(
            sceneCollections, activeCollectionId, defaultCollectionId,
            scenes.map { it.id }.toSet()
        )
        sceneCollections = resolved.collections
        activeCollectionId = resolved.activeCollectionId
        defaultCollectionId = resolved.defaultCollectionId
        SceneCollectionStore(
            getSharedPreferences(ScenePrefsStore.PREFS, MODE_PRIVATE)
        ).save(sceneCollections, activeCollectionId, defaultCollectionId, scenes.map { it.id }.toSet())
    }

    /**
     * Per-scene edit history (master prompt phase 2): every committed
     * scene mutation funnels through [updateScene], so the pre-edit state
     * is captured here exactly once. Pure engine (SceneUndoRedo, bounded).
     */
    private val sceneHistory = HashMap<String, SceneUndoRedo>()

    private fun historyFor(id: String): SceneUndoRedo =
        sceneHistory.getOrPut(id) { SceneUndoRedo() }

    private fun updateScene(id: String, transform: (StreamScene) -> StreamScene) {
        scenes.firstOrNull { it.id == id }?.let { preEdit ->
            historyFor(id).commit(preEdit)
        }
        scenes = scenes.map { if (it.id == id) transform(it).normalizedZ() else it }
        persistScenes()
    }

    /** Undo the last committed edit to a scene (no-op when empty). */
    private fun undoScene(id: String) {
        val current = scenes.firstOrNull { it.id == id } ?: return
        val restored = historyFor(id).undo(current) ?: return
        scenes = scenes.map { if (it.id == id) restored.normalizedZ() else it }
        persistScenes()
    }

    /** Re-apply the last undone edit to a scene (no-op when empty). */
    private fun redoScene(id: String) {
        val current = scenes.firstOrNull { it.id == id } ?: return
        val restored = historyFor(id).redo(current) ?: return
        scenes = scenes.map { if (it.id == id) restored.normalizedZ() else it }
        persistScenes()
    }

    private fun updateLayer(
        sceneId: String,
        layerId: String,
        transform: (StreamSceneLayer) -> StreamSceneLayer
    ) {
        updateScene(sceneId) { current ->
            current.copy(
                layers = current.layers.map { if (it.id == layerId) transform(it) else it }
            )
        }
    }

    private fun newLayerText(text: String, id: String, zOrder: Int) = StreamSceneLayer(
        id = id,
        text = text,
        anchor = SceneOverlayAnchor.TOP_LEFT,
        zOrder = zOrder,
        marginPx = SceneTextLayerLayout.marginPxFor(1080),
        maxWidthPx = 1920,
        alpha = 1f
    )

    private fun createScene() {
        if (scenes.size >= MAX_STORED_SCENES) {
            sceneError = "Scene limit reached ($MAX_STORED_SCENES). Delete a scene to add another."
            return
        }
        val scene = StreamScene(
            id = SceneConfigCodec.freshSceneId(scenes),
            name = SceneConfigCodec.freshSceneName(scenes),
            layers = listOf(newLayerText("New text", "layer-1", 1))
        )
        scenes = scenes + scene
        // R2: creating opens the new scene in the editor.
        studioNav.openEditor(scene.id)
        page = "SCENES"
        sceneError = null
        persistScenes()
        syncSceneRoute()
    }

    /**
     * K7 template instantiation: the template builds a real-model
     * scene (fresh scene id/name from the same helpers as blank
     * create); unknown ids report instead of guessing.
     */
    private fun createSceneFromTemplate(templateId: String) {
        if (scenes.size >= MAX_STORED_SCENES) {
            sceneError = "Scene limit reached ($MAX_STORED_SCENES). Delete a scene to add another."
            return
        }
        val scene = SceneTemplates.instantiate(
            templateId,
            SceneConfigCodec.freshSceneId(scenes),
            SceneConfigCodec.freshSceneName(scenes)
        )
        if (scene == null) {
            sceneError = "Unknown scene template."
            return
        }
        scenes = scenes + scene
        // R2: creating opens the new scene in the editor.
        studioNav.openEditor(scene.id)
        page = "SCENES"
        sceneError = null
        persistScenes()
        syncSceneRoute()
    }

    /**
     * K7 theme application: styles every layer of one scene
     * through the tested policy (identity/geometry/sources
     * untouched). Unknown ids are silent no-ops (stale UI).
     */
    private fun applyThemeToScene(sceneId: String, themeId: String) {
        val theme = sceneThemes.firstOrNull { it.id == themeId } ?: return
        if (scenes.none { it.id == sceneId }) return
        updateScene(sceneId) { current ->
            current.copy(layers = SceneThemes.applyToLayers(current.layers, theme))
        }
        sceneError = null
    }

    /**
     * K7 theme capture: snapshots one layer's style as a new
     * library theme (the donor keeps its style). Reports at the
     * cap; confirms through the banner (the picker's closed).
     */
    private fun captureThemeFromLayer(sceneId: String, layerId: String) {
        val layer = scenes.firstOrNull { it.id == sceneId }?.layers?.firstOrNull { it.id == layerId }
            ?: return
        val captured = SceneThemes.captureTheme(
            sceneThemes, SceneThemes.freshThemeName(sceneThemes), listOf(layer)
        )
        if (captured == null) {
            sceneError = "Theme limit reached ($MAX_STORED_THEMES). Delete a theme to add another."
            return
        }
        sceneThemes = captured
        sceneError = "Saved theme \"" + captured.last().name + "\" — apply it from THEME."
        persistScenes()
    }

    private fun renameTheme(id: String, name: String) {
        sceneThemes = SceneThemes.renameTheme(sceneThemes, id, name)
        persistScenes()
    }

    private fun deleteTheme(id: String) {
        // Themes apply by value copy — nothing references them, so
        // deletion needs no confirm and orphans nothing.
        sceneThemes = SceneThemes.deleteTheme(sceneThemes, id)
        persistScenes()
    }

    /**
     * K8 staged push: the SOLE sender through which staged edits
     * reach the live stream (the H8 switch path is the only other
     * sender, and only for scene switches). Guards: the edited
     * scene must be the active one, the session must be live, and
     * the staged encoding must differ from the last push while
     * staying streamable — STAGED_INVALID keeps the last-good
     * stream instead of blanking it with a null push.
     */
    private fun applyStagedSceneToLive(sceneId: String) {
        if (sceneId != activeSceneId || !broadcastActive) return
        if (pushLiveInFlight) return
        val staged = SceneConfigCodec.activeSceneEncoding(
            scenes, activeSceneId, sceneSources,
            designOrientationForOutputToken(orientation)
        )
        // R9: the outcome rides along (FAILED re-arms the same bytes);
        // the push records a flight — the ack confirms the truth.
        val sendable = SceneLiveApply.pushEncoding(
            staged,
            SceneLiveApply.statusFor(
                true, true, staged, liveSceneEncoding,
                lastPushOutcome, lastPushOutcomeEncoding
            )
        )
        if (sendable == null) {
            if (staged == null) {
                sceneError = "Staged scene has no streamable layers — keeping the last-good stream."
            }
            return
        }
        RtmpBroadcastService.requestSceneUpdate(this, sendable, sceneTransition.encode())
        pushLiveInFlight = true
        pendingPushEncoding = sendable
        lastPushOutcome = null
        lastPushOutcomeEncoding = null
        sceneError = null
    }

    private fun duplicateScene(id: String) {
        val source = scenes.firstOrNull { it.id == id } ?: return
        if (scenes.size >= MAX_STORED_SCENES) {
            sceneError = "Scene limit reached ($MAX_STORED_SCENES). Delete a scene to add another."
            return
        }
        // K2: the copy keeps EXPLICIT refs (edits land in overrides,
        // so sharing is safe and visible) but sheds implicit ones (a
        // shared private source would be silent cross-scene mutation);
        // the rebind on persist mints fresh private slots.
        val copy = source.copy(
            id = SceneConfigCodec.freshSceneId(scenes),
            name = SceneConfigCodec.duplicateName(scenes, source.name),
            layers = SceneSourceRegistry.detachImplicitRefs(source.layers, sceneSources)
        )
        scenes = scenes + copy
        sceneError = null
        persistScenes()
    }

    private fun confirmDeleteScene() {
        val id = sceneDeleteTargetId ?: return
        sceneDeleteTargetId = null
        var remaining = scenes.filterNot { it.id == id }
        if (remaining.isEmpty()) remaining = listOf(SceneConfigCodec.defaultScene())
        scenes = remaining
        if (remaining.none { it.id == activeSceneId }) activeSceneId = remaining.first().id
        // R1: a deleted editor target returns Home (never a ghost).
        studioNav.onScenesChanged(remaining.map { it.id })
        editorState.clearScene(id)
        editorState.retainScenes(remaining.map { it.id })
        syncSceneRoute()
        // K1: the deleted scene's id leaves every collection (no
        // dangling refs); other scenes and collections are untouched.
        sceneCollections = SceneCollectionCodec.pruneScene(sceneCollections, id)
        persistScenes()
        persistCollections()
    }

    private fun renameScene(id: String, name: String) {
        // Raw transient text (blank allowed while typing); the codec
        // repairs names on persist/delivery, so stored form is valid.
        scenes = scenes.map {
            if (it.id == id) it.copy(name = name.take(MAX_SCENE_NAME_CHARS)) else it
        }
        persistScenes()
    }

    // ---- K1 scene collections (views over global scenes) ----

    private fun selectCollection(id: String) {
        // View switch only: the live scene is never touched here (no
        // scene update is pushed, the service is never contacted).
        activeCollectionId = SceneCollectionCodec.resolveActiveCollection(
            id, defaultCollectionId, sceneCollections
        )
        persistCollections()
    }

    private fun createCollection() {
        val created = SceneCollectionCodec.createCollection(
            sceneCollections,
            SceneCollectionCodec.freshCollectionName(sceneCollections)
        )
        if (created == null) {
            sceneError = "Collection limit reached ($MAX_STORED_COLLECTIONS). Delete a collection to add another."
            return
        }
        sceneCollections = created
        sceneError = null
        persistCollections()
    }

    private fun renameCollection(id: String, name: String) {
        // Raw transient text (blank allowed while typing); the codec
        // repairs names on persist, so stored form is valid.
        sceneCollections = sceneCollections.map {
            if (it.id == id) it.copy(name = name.take(MAX_COLLECTION_NAME_CHARS)) else it
        }
        persistCollections()
    }

    private fun confirmDeleteCollection() {
        // Reference lists only: deleting a collection NEVER deletes
        // scenes — the scene store is untouched here.
        val id = collectionDeleteTargetId ?: return
        collectionDeleteTargetId = null
        if (id == ALL_SCENES_COLLECTION_ID) return
        sceneCollections = sceneCollections.filterNot { it.id == id }
        persistCollections()
    }

    private fun addSceneToActiveCollection(sceneId: String) {
        if (activeCollectionId == ALL_SCENES_COLLECTION_ID) return
        sceneCollections = SceneCollectionCodec.addSceneToCollection(
            sceneCollections, activeCollectionId, sceneId, scenes.map { it.id }.toSet()
        )
        persistCollections()
    }

    private fun removeSceneFromActiveCollection(sceneId: String) {
        if (activeCollectionId == ALL_SCENES_COLLECTION_ID) return
        sceneCollections = SceneCollectionCodec.removeSceneFromCollection(
            sceneCollections, activeCollectionId, sceneId
        )
        persistCollections()
    }

    // ---- K2 reusable sources (global content, scene-local placements) ----

    private fun createSource(kind: SceneLayerKind) {
        // Media kinds need a picked URI first; the picker result
        // completes creation (pendingCreateSourceKind).
        if (kind == SceneLayerKind.IMAGE) {
            pendingCreateSourceKind = kind
            imagePicker.launch(arrayOf("image/*"))
            return
        }
        if (kind == SceneLayerKind.VIDEO) {
            pendingCreateSourceKind = kind
            videoPicker.launch(arrayOf("video/*"))
            return
        }
        val text = if (kind == SceneLayerKind.TEXT) "New source text" else ""
        val created = SceneSourceRegistry.createSource(
            sceneSources, kind, SceneSourceRegistry.freshSourceName(sceneSources), text
        )
        if (created == null) {
            sceneError = SourcePickerPolicy.sourceCapNote()
            return
        }
        sceneSources = created
        sceneError = null
        persistScenes()
    }

    private fun createImageSource(imageUri: String) {
        createMediaSource(SceneLayerKind.IMAGE, imageUri)
    }

    private fun createVideoSource(videoUri: String) {
        createMediaSource(SceneLayerKind.VIDEO, videoUri)
    }

    private fun createMediaSource(kind: SceneLayerKind, uri: String) {
        val created = SceneSourceRegistry.createSource(
            sceneSources, kind, SceneSourceRegistry.freshSourceName(sceneSources), mediaUri = uri
        )
        if (created == null) {
            sceneError = SourcePickerPolicy.sourceCapNote()
            return
        }
        sceneSources = created
        sceneError = null
        persistScenes()
    }

    private fun renameSource(id: String, name: String) {
        sceneSources = SceneSourceRegistry.renameSource(sceneSources, id, name)
        persistScenes()
    }

    private fun updateSourceText(id: String, text: String) {
        // Explicit global edit: every inheriting placement follows.
        sceneSources = SceneSourceRegistry.updateSourceText(sceneSources, id, text)
        persistScenes()
    }

    private fun launchSourceMediaPicker(id: String) {
        val source = sceneSources.firstOrNull { it.id == id } ?: return
        pendingSourceMediaId = id
        if (source.kind == SceneLayerKind.VIDEO) {
            videoPicker.launch(arrayOf("video/*"))
        } else {
            imagePicker.launch(arrayOf("image/*"))
        }
    }

    private fun retargetSourceMedia(id: String, uri: String) {
        // Explicit global retarget; invalid URIs keep the previous media.
        sceneSources = SceneSourceRegistry.updateSourceMedia(sceneSources, id, uri)
        sceneError = null
        persistScenes()
    }

    private fun confirmDeleteSource() {
        val id = sourceDeleteTargetId ?: return
        sourceDeleteTargetId = null
        // Refused while referenced (the arm step already checked, but
        // the registry rule is authoritative — never trust the UI).
        val deleted = SceneSourceRegistry.deleteSource(sceneSources, scenes, id) ?: return
        sceneSources = deleted
        persistScenes()
    }

    private fun placeSourceInScene(sourceId: String) {
        val source = sceneSources.firstOrNull { it.id == sourceId } ?: return
        val targetId = (studioNav.current as? SceneStudioRoute.Editor)?.sceneId
            ?: activeSceneId ?: scenes.firstOrNull()?.id ?: return
        val target = scenes.firstOrNull { it.id == targetId } ?: return
        if (target.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        // Reuse claims library membership (an AUTO source turned shared).
        sceneSources = sceneSources.map {
            if (it.id == sourceId) it.copy(implicit = false) else it
        }
        updateScene(targetId) { current ->
            current.copy(
                layers = current.layers + StreamSceneLayer(
                    id = SceneConfigCodec.freshLayerId(current),
                    text = if (source.kind == SceneLayerKind.TEXT) source.text else "",
                    anchor = SceneOverlayAnchor.TOP_LEFT,
                    zOrder = current.layers.size + 1,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = if (source.kind == SceneLayerKind.TEXT) 1920
                    else SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX,
                    alpha = 1f,
                    kind = source.kind,
                    imageUri = if (source.kind == SceneLayerKind.IMAGE ||
                        source.kind == SceneLayerKind.VIDEO
                    ) {
                        source.mediaUri
                    } else {
                        null
                    },
                    sourceId = source.id
                )
            )
        }
        sceneError = null
    }

    private fun linkLayerToSource(sceneId: String, layerId: String, sourceId: String) {
        val source = sceneSources.firstOrNull { it.id == sourceId } ?: return
        val layer = scenes.firstOrNull { it.id == sceneId }?.layers?.firstOrNull { it.id == layerId }
            ?: return
        if (layer.kind != source.kind) {
            sceneError = "That source is ${source.kind.name.lowercase()}; this layer needs ${layer.kind.name.lowercase()}."
            return
        }
        // Fresh link: adopt the source (claimed shared), clear stale
        // overrides, keep the layer's embedded content as the fallback.
        // The orphaned prior implicit source is collected on persist.
        sceneSources = sceneSources.map {
            if (it.id == source.id) it.copy(implicit = false) else it
        }
        updateLayer(sceneId, layerId) {
            it.copy(sourceId = source.id, overrideText = null, overrideUri = null)
        }
        sceneError = null
    }

    private fun unlinkLayer(sceneId: String, layerId: String) {
        // K2: the pure helper detaches into a private copy (tested).
        val layer = scenes.firstOrNull { it.id == sceneId }?.layers?.firstOrNull { it.id == layerId }
            ?: return
        val edited = SceneSourceRegistry.unlinkPlacement(layer, sceneSources)
        sceneSources = edited.sources
        updateLayer(sceneId, layerId) { edited.layer }
    }

    private fun clearLayerOverride(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) { it.copy(overrideText = null, overrideUri = null) }
    }

    private fun addLayer(sceneId: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        updateScene(sceneId) { current ->
            current.copy(
                layers = current.layers + newLayerText(
                    "New text",
                    SceneConfigCodec.freshLayerId(current),
                    current.layers.size + 1
                )
            )
        }
        sceneError = null
    }

    private fun launchImagePicker(sceneId: String, replaceLayerId: String?) {
        pendingImageSceneId = sceneId
        pendingImageReplaceLayerId = replaceLayerId
        imagePicker.launch(arrayOf("image/*"))
    }

    private fun onImagePicked(uri: Uri?) {
        val sceneId = pendingImageSceneId
        pendingImageSceneId = null
        val replaceLayerId = pendingImageReplaceLayerId
        pendingImageReplaceLayerId = null
        val createKind = pendingCreateSourceKind
        pendingCreateSourceKind = null
        val sourceMediaId = pendingSourceMediaId
        pendingSourceMediaId = null
        if (uri == null) return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            sceneError = "Couldn't keep access to that image. Pick it again."
            return
        }
        // K2 source flows (no scene involved) resolve before the layer flow.
        if (createKind == SceneLayerKind.IMAGE) {
            createImageSource(uri.toString())
            return
        }
        if (sourceMediaId != null) {
            retargetSourceMedia(sourceMediaId, uri.toString())
            return
        }
        if (sceneId == null) return
        if (replaceLayerId != null) {
            updateLayerMedia(sceneId, replaceLayerId, uri.toString())
        } else {
            addImageLayer(sceneId, uri.toString())
        }
        sceneError = null
    }

    private fun addImageLayer(sceneId: String, imageUri: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        updateScene(sceneId) { current ->
            current.copy(
                layers = current.layers + StreamSceneLayer(
                    id = SceneConfigCodec.freshLayerId(current),
                    text = "",
                    anchor = SceneOverlayAnchor.TOP_LEFT,
                    zOrder = current.layers.size + 1,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX,
                    alpha = 1f,
                    kind = SceneLayerKind.IMAGE,
                    imageUri = imageUri
                )
            )
        }
        sceneError = null
    }

    private fun launchVideoPicker(sceneId: String, replaceLayerId: String?) {
        pendingVideoSceneId = sceneId
        pendingVideoReplaceLayerId = replaceLayerId
        videoPicker.launch(arrayOf("video/*"))
    }

    private fun onVideoPicked(uri: Uri?) {
        val sceneId = pendingVideoSceneId
        pendingVideoSceneId = null
        val replaceLayerId = pendingVideoReplaceLayerId
        pendingVideoReplaceLayerId = null
        val createKind = pendingCreateSourceKind
        pendingCreateSourceKind = null
        val sourceMediaId = pendingSourceMediaId
        pendingSourceMediaId = null
        if (uri == null) return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            sceneError = "Couldn't keep access to that video. Pick it again."
            return
        }
        // K2 source flows (no scene involved) resolve before the layer flow.
        if (createKind == SceneLayerKind.VIDEO) {
            createVideoSource(uri.toString())
            return
        }
        if (sourceMediaId != null) {
            retargetSourceMedia(sourceMediaId, uri.toString())
            return
        }
        if (sceneId == null) return
        if (replaceLayerId != null) {
            updateLayerMedia(sceneId, replaceLayerId, uri.toString())
        } else {
            addVideoLayer(sceneId, uri.toString())
        }
        sceneError = null
    }

    private fun addVideoLayer(sceneId: String, videoUri: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        updateScene(sceneId) { current ->
            current.copy(
                layers = current.layers + StreamSceneLayer(
                    id = SceneConfigCodec.freshLayerId(current),
                    text = "",
                    anchor = SceneOverlayAnchor.TOP_LEFT,
                    zOrder = current.layers.size + 1,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = SCENE_IMAGE_DEFAULT_MAX_WIDTH_PX,
                    alpha = 1f,
                    kind = SceneLayerKind.VIDEO,
                    imageUri = videoUri
                )
            )
        }
        sceneError = null
    }

    private fun addClockLayer(sceneId: String) {
        addWidgetLayer(sceneId, SceneLayerKind.CLOCK)
    }

    private fun addTimerLayer(sceneId: String) {
        addWidgetLayer(sceneId, SceneLayerKind.TIMER)
    }

    private fun addViewersLayer(sceneId: String) {
        addWidgetLayer(sceneId, SceneLayerKind.VIEWERS)
    }

    private fun addStatusLayer(sceneId: String) {
        addWidgetLayer(sceneId, SceneLayerKind.STATUS)
    }

    private fun addWidgetLayer(sceneId: String, kind: SceneLayerKind) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        updateScene(sceneId) { current ->
            current.copy(
                layers = current.layers + StreamSceneLayer(
                    id = SceneConfigCodec.freshLayerId(current),
                    text = "",
                    anchor = SceneOverlayAnchor.TOP_LEFT,
                    zOrder = current.layers.size + 1,
                    marginPx = SceneTextLayerLayout.marginPxFor(1080),
                    maxWidthPx = 1920,
                    alpha = 1f,
                    kind = kind
                )
            )
        }
        sceneError = null
    }

    private fun removeLayer(sceneId: String, layerId: String) {
        updateScene(sceneId) { current ->
            current.copy(layers = current.layers.filterNot { it.id == layerId })
        }
    }

    private fun moveLayer(sceneId: String, layerId: String, towardFront: Boolean) {
        // K5: same rule, now pure + tested (edges/unknown are no-ops
        // that persist identical bytes — behaviorally invisible).
        updateScene(sceneId) { current ->
            current.copy(layers = SceneLayerOrg.moveLayer(current.layers, layerId, towardFront))
        }
    }

    /**
     * K5 duplicate placement: fresh id, K2-detached refs, inserted
     * after the original; cap-guarded like addLayer. The persist
     * rebind mints fresh private slots for shed refs.
     */
    private fun duplicateLayer(sceneId: String, layerId: String) {
        val scene = scenes.firstOrNull { it.id == sceneId } ?: return
        if (scene.layers.size >= MAX_STATIC_OVERLAY_LAYERS) {
            sceneError = "Layer limit reached ($MAX_STATIC_OVERLAY_LAYERS per scene)."
            return
        }
        val original = scene.layers.firstOrNull { it.id == layerId } ?: return
        updateScene(sceneId) { current ->
            val dup = SceneLayerOrg.duplicateLayer(
                original, SceneConfigCodec.freshLayerId(current), sceneSources
            )
            current.copy(layers = SceneLayerOrg.insertAfter(current.layers, layerId, dup))
        }
        sceneError = null
    }

    private fun toggleLayerLock(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) { SceneLayerOrg.toggleLock(it) }
    }

    private fun moveLayerToEdge(sceneId: String, layerId: String, toFront: Boolean) {
        updateScene(sceneId) { current ->
            current.copy(layers = SceneLayerOrg.moveLayerToEdge(current.layers, layerId, toFront))
        }
    }

    /**
     * R6 drag-reorder landing: [toDisplayIndex] is a front-first
     * display index (the policy clamps); same normalizedZ +
     * persist funnel as every other structural edit.
     */
    private fun moveLayerToIndex(sceneId: String, layerId: String, toDisplayIndex: Int) {
        updateScene(sceneId) { current ->
            current.copy(
                layers = LayerManagerPolicy.moveLayerToIndex(
                    current.layers, layerId, toDisplayIndex
                )
            )
        }
    }

    private fun toggleLayer(sceneId: String, layerId: String) {
        updateLayer(sceneId, layerId) { it.copy(enabled = !it.enabled) }
    }

    /**
     * K3 canvas geometry write: per-field clamped (a drag past the
     * boundary stops at the edge — never resets the transform).
     * Placement-local: sources own content only. Persists through the
     * standard funnel; no live push (layer edits never push — H8
     * switch-only; K8 owns live-apply).
     */
    private fun updateLayerTransform(
        sceneId: String,
        layerId: String,
        newTransform: SceneLayerTransform
    ) {
        val clean = newTransform.clamped()
        updateLayer(sceneId, layerId) { it.copy(transform = clean) }
    }

    private fun updateLayerText(sceneId: String, layerId: String, text: String) {
        // Raw transient text (blank allowed while typing); blank/invalid
        // layers are dropped from streaming and flagged in the preview.
        // K2: the pure helper routes the keystroke (private source /
        // explicit override / embedded fallback — tested).
        val layer = scenes.firstOrNull { it.id == sceneId }?.layers?.firstOrNull { it.id == layerId }
            ?: return
        val edited = SceneSourceRegistry.editPlacementText(layer, sceneSources, text)
        sceneSources = edited.sources
        updateLayer(sceneId, layerId) { edited.layer }
    }

    private fun updateLayerMedia(sceneId: String, layerId: String, uri: String) {
        // K2 media twin of updateLayerText (pure routing, tested).
        val layer = scenes.firstOrNull { it.id == sceneId }?.layers?.firstOrNull { it.id == layerId }
            ?: return
        val edited = SceneSourceRegistry.editPlacementMedia(layer, sceneSources, uri)
        sceneSources = edited.sources
        updateLayer(sceneId, layerId) { edited.layer }
    }

    /**
     * Device ask: the floating control must be available automatically
     * when a stream starts. At GO LIVE: if the overlay permission is
     * already granted, pre-arm the service (it shows the dashboard on
     * first confirmed delivery — N5); if it is missing, ask ONCE with an
     * explanation and CONTINUE the broadcast either way — streaming is
     * never blocked by an optional overlay, and we never loop the
     * settings screen (the user returns; onResume evaluates the grant).
     */
    private var floatingAskedThisGoLive = false
    private fun prepareFloatingForGoLive() {
        if (floatingAskedThisGoLive) return
        floatingAskedThisGoLive = true
        // URGENT regression fix: the overlay is OPTIONAL. The decision is
        // pure (FloatingAskPolicy): ARM when granted; while the startup
        // flow is mid-flight, DEFER (no settings launch, NO status write —
        // the primary YouTube stage owns the status line); only an IDLE
        // GO LIVE may open the settings screen.
        val pending = provisioning || broadcastStarting || pendingLive ||
            awaitingYouTubeGrant || pendingReauth
        val decision = FloatingAskPolicy.decideAtGoLive(
            overlayGranted = Settings.canDrawOverlays(this),
            startupPending = pending
        )
        decision.crumb?.let { CrashCapture.crumb(this, it) }
        when (decision.action) {
            FloatingAskPolicy.Action.ARM -> {
                waitingForOverlayPermission = false
                try {
                    startService(
                        Intent(this, FloatingControlService::class.java)
                            .setAction(FloatingControlService.ACTION_ARM)
                    )
                } catch (_: Exception) {
                }
            }
            FloatingAskPolicy.Action.DEFER -> {
                waitingForOverlayPermission = true
                floatingAskDeferred = true
                // The status line is intentionally NOT touched here.
            }
            FloatingAskPolicy.Action.ASK -> {
                waitingForOverlayPermission = true
                status = "Allow \"Display over other apps\" to see the floating " +
                    "controls over your game — the stream continues without them."
                try {
                    startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun enableFloatingControls() {
        if (Settings.canDrawOverlays(this)) {
            startService(
                Intent(this, FloatingControlService::class.java)
                    .setAction(FloatingControlService.ACTION_SHOW)
            )
            status = "Floating controls are visible over other apps"
        } else {
            waitingForOverlayPermission = true
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            status = "Allow Display over other apps, then return to enable the floating bubble"
        }
    }

    private fun requestProjection() {
        // Android requires RECORD_AUDIO for AudioPlaybackCapture as well as microphone input.
        // GAME mode does not start the microphone foreground-service type.
        if ((pendingLive || pendingReauth) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        launchProjectionConsent()
    }

    private fun reconnectCapture() {
        if (!broadcastActive || pendingReauth) return
        pendingReauth = true
        requestProjection()
    }

    /** M3: profile-default bitrate in Mbps for a (quality, fps) pair. */
    private fun profileDefaultMbps(qualityValue: String, fpsValue: String): String {
        return try {
            (BitratePolicy.defaultBitrate(qualityValue, fpsValue.toIntOrNull() ?: 30) / 1_000_000).toString()
        } catch (_: Exception) {
            "8"
        }
    }

    /**
     * M2: pre-flight encoder probe on a background thread (the
     * MediaCodecList query can take tens of ms). Fail-open: any error
     * keeps the current map, and the prepare ladder stays authoritative.
     */
    private fun refreshEncoderSupport() {
        val portrait = orientation == "PORTRAIT"
        Thread({
            val states = try {
                EncoderCapabilityProbe.probeStates(portrait)
            } catch (_: Exception) {
                null
            } ?: return@Thread
            try {
                runOnUiThread {
                    profileStates = states
                    profileSupport = states.mapValues { it.value != CapabilityState.UNSUPPORTED }
                }
            } catch (_: Exception) {
            }
        }, "MGS-EncoderProbe").apply { isDaemon = true; start() }
    }

    private fun launchProjectionConsent() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // P0-C: both capture modes stay available — the Android picker
        // owns the choice (see capture/CaptureConsent.kt). The app never
        // restricts the scope and never reads back which scope was picked.
        status = "Choose Share One App or Share Entire Screen in the Android picker, then confirm"
        projectionPermission.launch(CaptureConsent.consentIntent(manager))
    }
}
