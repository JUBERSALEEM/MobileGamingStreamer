package com.jubersaleem.mobilegamingstreamer

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import com.jubersaleem.mobilegamingstreamer.capture.StreamingProfileSelector
import com.jubersaleem.mobilegamingstreamer.capture.StartupProfileFence
import com.jubersaleem.mobilegamingstreamer.capture.StartupPreflightConditions
import com.jubersaleem.mobilegamingstreamer.capture.StartupReviewInputs
import com.jubersaleem.mobilegamingstreamer.capture.StartupReviewOutputInput
import com.jubersaleem.mobilegamingstreamer.capture.StartupReviewTransaction
import com.jubersaleem.mobilegamingstreamer.capture.StartupReviewTransactionPolicy
import com.jubersaleem.mobilegamingstreamer.capture.StartupSessionSettings
import com.jubersaleem.mobilegamingstreamer.capture.StartupUploadCapacityPolicy
import com.jubersaleem.mobilegamingstreamer.capture.StartupNetworkEvidence
import com.jubersaleem.mobilegamingstreamer.capture.StartupNetworkGenerationTracker
import com.jubersaleem.mobilegamingstreamer.capture.EncoderConfig
import com.jubersaleem.mobilegamingstreamer.capture.MgsMicAccessibilityService
import com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService
import com.jubersaleem.mobilegamingstreamer.capture.ScreenCaptureService
import com.jubersaleem.mobilegamingstreamer.capture.StartupPipeline
import com.jubersaleem.mobilegamingstreamer.capture.StartupSessionGate
import com.jubersaleem.mobilegamingstreamer.capture.VideoSourcePolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityMode
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualityPolicy
import com.jubersaleem.mobilegamingstreamer.capture.VisualQualitySettings
import com.jubersaleem.mobilegamingstreamer.capture.StreamHealth
import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState
import com.jubersaleem.mobilegamingstreamer.capture.CapabilityRules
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
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeDirectApi
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlan
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlanCodec
import com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation
import com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderResolver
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
    /** Visible beside the orientation lanes when a per-destination orientation edit is refused. */
    private var orientationSaveError by mutableStateOf<String?>(null)
    private var liveBitrate by mutableStateOf(0L)
    private var page by mutableStateOf("STREAM")
    private var themeMode by mutableStateOf(ThemeMode.DARK)
    private var materialStyle by mutableStateOf(MgsMaterial.CLAY)
    private var studioPalette by mutableStateOf(StudioPalette.MATTE_BLACK)
    private var styleSettings by mutableStateOf(MgsStyleSettings())
    private var broadcastMetadata by mutableStateOf(BroadcastMetadata())
    private var metadataPresets by mutableStateOf<List<MetadataPreset>>(emptyList())
    private var showStreamKeyDialog by mutableStateOf(false)
    private var captureActive by mutableStateOf(false)
    private var displayedControlAttempt: String? = null
    private var displayedAsiControlSession: Long? = null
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
    private var resumeAfterMicrophoneDisclosure = false
    private var broadcastConsentSummary by mutableStateOf<String?>(null)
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
    private var fps by mutableStateOf("30")
    private var orientation by mutableStateOf("LANDSCAPE")
    // M2–M7 Phase M workspace state: manual bitrate (profile default
    // until the user picks), I-frame interval, pre-flight support
    // (fail-open until the probe reports), and live telemetry.
    private var streamBitrateMbps by mutableStateOf("8")
    /** Step 2 streaming mode. AUTO by default; read at GO LIVE, never while live. */
    private var streamingMode by mutableStateOf(StreamingMode.AUTO)
    /** Selected configuration per destination for the GO LIVE being resolved. */
    private var liveSelectedProfiles: Map<String, DestinationProfile> = emptyMap()
    /** Latest completed background platform query; missing evidence is UNKNOWN. */
    private var encoderEvidence by mutableStateOf(DeviceEncoderEvidence(false, emptyList()))
    private var encoderProbeInFlight by mutableStateOf(false)
    private var encoderEvidenceGeneration = 0L
    /** A transient, bounded upload sample; network identity/evidence is never persisted or logged. */
    private var startupUploadProbeState by mutableStateOf("NOT_STARTED")
    private var startupUploadEvidence by mutableStateOf<com.jubersaleem.mobilegamingstreamer.capture.StartupUploadCapacityPolicy.Evidence?>(null)
    private var startupUploadProbeGeneration = 0L
    private var lastStartupUploadProbeNetworkId: Long? = null
    private var lastStartupUploadProbeNetworkGeneration: Long? = null
    private var startupUploadProbeNetworkId: Long? = null
    private var startupUploadProbeNetworkGeneration: Long? = null
    private var lastStartupUploadProbeAtElapsedMs = Long.MIN_VALUE / 2
    private val startupUploadProbe by lazy { com.jubersaleem.mobilegamingstreamer.capture.StartupUploadCapacityProbe() }
    private val startupNetworkGenerationTracker = StartupNetworkGenerationTracker()
    private var startupConnectivityManager: android.net.ConnectivityManager? = null
    private var startupNetworkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    private data class StartupNetworkSnapshot(
        val identity: Long?,
        val uploadIdentity: Long?,
        val generation: Long,
        val state: StartupNetworkEvidence.State,
        val metered: Boolean?,
        val internet: Boolean,
        val validated: Boolean,
        val captive: Boolean,
        val notMeteredCapability: Boolean,
        val transport: String
    ) {
        fun fingerprintState(): String = listOf(
            state.name,
            "generation=$generation",
            "metered=${metered?.toString() ?: "unknown"}",
            "internet=$internet",
            "validated=$validated",
            "captive=$captive",
            "notMetered=$notMeteredCapability",
            "transport=$transport"
        ).joinToString("|")
    }

    private data class StartupSceneReviewIdentity(val name: String, val displayRevision: String)

    private data class StartupReviewEnvironment(
        val outputRefs: List<OutputRef>,
        val requests: List<StreamRequest>,
        val savedProfiles: Map<String, DestinationProfile>,
        val sceneIdentities: Map<String, StartupSceneReviewIdentity>,
        val dualActive: Boolean,
        val conditions: StartupPreflightConditions,
        val network: StartupNetworkSnapshot,
        val inputs: StartupReviewInputs
    )

    private data class PreparedStartupReview(
        val outputRefs: List<OutputRef>,
        val guideReview: StartupGuideReview,
        val transaction: StartupReviewTransaction
    )

    // Phase 07: bounded, session-aware cache for the platform codec-list evidence.
    // The platform reader never runs per frame; the UI and selection paths read the cache,
    // which re-reads only on explicit refresh or session start.
    private val capabilityCache by lazy {
        com.jubersaleem.mobilegamingstreamer.capture.ProductionCapabilityCache(readEvidence = {
            try { EncoderEvidenceReader.read() } catch (_: Exception) { DeviceEncoderEvidence(false, emptyList()) }
        })
    }
    private var encoderProbeGeneration = 0L
    private var consentedRequestedProfiles: Map<String, DestinationProfile>? = null
    private var consentedOutputProfiles: Map<String, DestinationProfile>? = null
    private var consentedSessionSettings: StartupSessionSettings? = null
    /** The report and route the user actually confirmed; never reselect at handoff. */
    private var pendingStartupReviewTransaction: StartupReviewTransaction? = null
    private var acceptedStartupReviewTransaction: StartupReviewTransaction? = null
    private fun currentStartupSessionSettings() = StartupSessionSettings(
        audioMode, EncoderConfig.iframeOrDefault(iframeSeconds.toIntOrNull() ?: 0),
        visualMode.name, VisualQualityPolicy.encode(visualCustom), streamingMode.name)
    private var preflightConditionsAtMs = Long.MIN_VALUE / 2
    private var preflightConditions = com.jubersaleem.mobilegamingstreamer.capture.StartupPreflightConditions()
    private fun startupNetworkSnapshot(): StartupNetworkSnapshot {
        val manager = try { getSystemService(android.net.ConnectivityManager::class.java) }
            catch (_: RuntimeException) { null }
        val network = try { manager?.activeNetwork } catch (_: RuntimeException) { null }
        val capabilities = try { network?.let { manager?.getNetworkCapabilities(it) } }
            catch (_: RuntimeException) { null }
        val internet = try {
            capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (_: RuntimeException) { false }
        val validated = try {
            capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        } catch (_: RuntimeException) { false }
        val captive = try {
            capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
        } catch (_: RuntimeException) { false }
        val notMetered = try {
            capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
        } catch (_: RuntimeException) { false }
        val metered = try { manager?.isActiveNetworkMetered } catch (_: RuntimeException) { null }
        val stillActive = try { network != null && manager?.activeNetwork == network } catch (_: RuntimeException) { false }
        val identity = (try { network?.networkHandle } catch (_: RuntimeException) { null })
            .takeIf { stillActive }
        val state = if (!stillActive || capabilities == null) StartupNetworkEvidence.State.UNKNOWN
            else StartupNetworkEvidence.classify(stillActive, internet, validated, captive)
        val transport = capabilities?.let { startupTransport(it) } ?: "OTHER"
        val fingerprint = when {
            identity == null -> "NO_DEFAULT_NETWORK"
            capabilities == null -> "CAPABILITIES_UNKNOWN"
            else -> startupNetworkFingerprint(capabilities)
        }
        val generation = startupNetworkGenerationTracker.observeSnapshot(identity, fingerprint)
        // Metered networks are eligible: only an available, Android-validated
        // default route is required. Metering is disclosed, not treated as a
        // throughput signal or as evidence that a probe has succeeded.
        val usableIdentity = identity.takeIf { state == StartupNetworkEvidence.State.VALIDATED }
        return StartupNetworkSnapshot(
            identity, usableIdentity, generation, state, metered, internet, validated,
            captive, notMetered, transport
        )
    }

    private fun startupTransport(capabilities: android.net.NetworkCapabilities): String = when {
        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
        capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "OTHER"
    }

    private fun startupNetworkFingerprint(
        capabilities: android.net.NetworkCapabilities
    ): String {
        val internet = capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val captive = capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        val notMetered = capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return listOf(
            "internet=$internet", "validated=$validated", "captive=$captive",
            "notMetered=$notMetered", "transport=${startupTransport(capabilities)}"
        ).joinToString("|")
    }

    /** Keep a process-local generation fence current even while the guide is hidden/backgrounded. */
    private fun registerStartupNetworkCallback() {
        if (startupNetworkCallback != null) return
        val manager = try { getSystemService(android.net.ConnectivityManager::class.java) }
            catch (_: RuntimeException) { null } ?: return
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                try { startupNetworkGenerationTracker.onAvailable(network.networkHandle) }
                catch (_: RuntimeException) { }
                notifyStartupNetworkChanged()
            }

            override fun onCapabilitiesChanged(
                network: android.net.Network,
                networkCapabilities: android.net.NetworkCapabilities
            ) {
                val fingerprint = startupNetworkFingerprint(networkCapabilities)
                try {
                    startupNetworkGenerationTracker.onCapabilitiesChanged(network.networkHandle, fingerprint)
                } catch (_: RuntimeException) { }
                notifyStartupNetworkChanged()
            }

            override fun onLost(network: android.net.Network) {
                try { startupNetworkGenerationTracker.onLost(network.networkHandle) }
                catch (_: RuntimeException) { }
                notifyStartupNetworkChanged()
            }
        }
        try {
            manager.registerDefaultNetworkCallback(callback)
            startupConnectivityManager = manager
            startupNetworkCallback = callback
            startupNetworkSnapshot() // reconcile the synchronous active route with queued callbacks
        } catch (_: Exception) {
            try { manager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            startupConnectivityManager = null
            startupNetworkCallback = null
        }
    }

    private fun unregisterStartupNetworkCallback() {
        val callback = startupNetworkCallback ?: return
        try { startupConnectivityManager?.unregisterNetworkCallback(callback) }
        catch (_: Exception) { }
        startupNetworkCallback = null
        startupConnectivityManager = null
        startupNetworkGenerationTracker.observeSnapshot(null, "NO_DEFAULT_NETWORK")
    }

    private fun notifyStartupNetworkChanged() {
        try {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val current = startupNetworkSnapshot()
                if (startupUploadProbeState == "CHECKING" &&
                    (current.identity != startupUploadProbeNetworkId ||
                        current.generation != startupUploadProbeNetworkGeneration ||
                        current.state != StartupNetworkEvidence.State.VALIDATED)) {
                    cancelStartupUploadPreflight(
                        reason = StartupUploadCapacityPolicy.State.NETWORK_CHANGED,
                        metered = current.metered,
                        transport = current.transport
                    )
                }
                preflightConditionsAtMs = Long.MIN_VALUE / 2
                authGateTick += 1
            }
        } catch (_: Exception) { }
    }

    /** Avoid repeated ActivityManager calls during Compose recomposition. */
    private fun startupConditions(
        network: StartupNetworkSnapshot = startupNetworkSnapshot()
    ): StartupPreflightConditions {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - preflightConditionsAtMs >= 5_000) {
            preflightConditions = com.jubersaleem.mobilegamingstreamer.capture.DeviceVitals.readStartupConditions(this)
            preflightConditionsAtMs = now
        }
        val measuredUpload = StartupUploadCapacityPolicy.usableEstimateBps(
            startupUploadEvidence, network.uploadIdentity, network.generation, now)
        return preflightConditions.copy(
            estimatedUploadBps = measuredUpload,
            conservativeWhenUploadUnknown = true
        )
    }

    private fun startStartupUploadPreflight() {
        if (streamingMode != StreamingMode.AUTO || currentLiveSelection().isEmpty() ||
            computeGoLiveBlockReason() != null || startupUploadProbeState == "CHECKING") return
        val now = android.os.SystemClock.elapsedRealtime()
        val network = startupNetworkSnapshot()
        val networkId = network.identity
        val networkGeneration = network.generation
        val usableNetworkId = network.uploadIdentity
        val reusable = StartupUploadCapacityPolicy.usableEstimateBps(
            startupUploadEvidence, usableNetworkId, networkGeneration, now)
        if (reusable != null) {
            startupUploadProbeState = "COMPLETE"
            return
        }
        if (network.state != StartupNetworkEvidence.State.VALIDATED || usableNetworkId == null) {
            startupUploadEvidence = StartupUploadCapacityPolicy.unknown(
                state = if (network.state == StartupNetworkEvidence.State.UNKNOWN)
                    StartupUploadCapacityPolicy.State.UNKNOWN else StartupUploadCapacityPolicy.State.UNVALIDATED,
                networkIdentity = networkId,
                networkGeneration = networkGeneration,
                measuredAtElapsedMs = now,
                metered = network.metered,
                networkTransport = network.transport
            )
            startupUploadProbeState = "COMPLETE"
            return
        }
        if (startupNetworkCallback == null) {
            // Without the default-network callback there is no reliable way to
            // advance the generation across a transient route switch. Fail closed.
            startupUploadEvidence = StartupUploadCapacityPolicy.unknown(
                state = StartupUploadCapacityPolicy.State.UNKNOWN,
                networkIdentity = networkId,
                networkGeneration = networkGeneration,
                measuredAtElapsedMs = now,
                metered = network.metered,
                networkTransport = network.transport
            )
            startupUploadProbeState = "COMPLETE"
            return
        }
        val priorAge = now - lastStartupUploadProbeAtElapsedMs
        if (lastStartupUploadProbeNetworkId == networkId &&
            lastStartupUploadProbeNetworkGeneration == networkGeneration &&
            priorAge in 0..StartupUploadCapacityPolicy.MAX_AGE_MS) {
            // Do not repeat a small test merely because the user reopened the
            // guide. A recent failed/unknown result remains UNKNOWN, with no
            // additional data sent on this network generation.
            startupUploadProbeState = "COMPLETE"
            return
        }
        startupUploadProbeState = "CHECKING"
        startupUploadEvidence = null
        startupUploadProbeNetworkId = networkId
        startupUploadProbeNetworkGeneration = networkGeneration
        lastStartupUploadProbeNetworkId = networkId
        lastStartupUploadProbeNetworkGeneration = networkGeneration
        lastStartupUploadProbeAtElapsedMs = now
        val ticket = ++startupUploadProbeGeneration
        startupUploadProbe.start(
            context = this,
            expectedNetworkIdentity = usableNetworkId,
            expectedNetworkGeneration = networkGeneration,
            currentNetworkGeneration = { startupNetworkGenerationTracker.currentGeneration() }
        ) { result ->
            try {
                runOnUiThread {
                    if (ticket == startupUploadProbeGeneration && !isFinishing && !isDestroyed) {
                        val current = startupNetworkSnapshot()
                        startupUploadEvidence = if (current.identity == result.networkIdentity &&
                            current.generation == result.networkGeneration &&
                            current.state == StartupNetworkEvidence.State.VALIDATED) {
                            result
                        } else {
                            StartupUploadCapacityPolicy.unknown(
                                state = StartupUploadCapacityPolicy.State.NETWORK_CHANGED,
                                networkIdentity = result.networkIdentity,
                                networkGeneration = result.networkGeneration,
                                measuredAtElapsedMs = android.os.SystemClock.elapsedRealtime(),
                                metered = result.metered,
                                networkTransport = result.networkTransport,
                                bytesSent = result.bytesSent,
                                sampleCount = result.sampleCount
                            )
                        }
                        startupUploadProbeNetworkId = null
                        startupUploadProbeNetworkGeneration = null
                        startupUploadProbeState = "COMPLETE"
                        authGateTick += 1
                        // The review is Compose state: after completion it is recomputed
                        // from this result, including the UNKNOWN fallback when no safe
                        // measurement was available.
                    }
                }
            } catch (_: Exception) { }
        }
    }

    private fun cancelStartupUploadPreflight(
        reason: StartupUploadCapacityPolicy.State = StartupUploadCapacityPolicy.State.CANCELLED,
        metered: Boolean? = null,
        transport: String? = null
    ) {
        startupUploadProbeGeneration += 1L
        val progress = startupUploadProbe.cancel()
        if (startupUploadProbeState == "CHECKING") {
            startupUploadEvidence = StartupUploadCapacityPolicy.unknown(
                state = reason,
                networkIdentity = startupUploadProbeNetworkId,
                networkGeneration = startupUploadProbeNetworkGeneration,
                measuredAtElapsedMs = android.os.SystemClock.elapsedRealtime(),
                metered = metered,
                networkTransport = transport,
                bytesSent = progress.bytesSent,
                sampleCount = progress.completedSamples
            )
            startupUploadProbeState = if (reason == StartupUploadCapacityPolicy.State.NETWORK_CHANGED ||
                reason == StartupUploadCapacityPolicy.State.SKIPPED) "COMPLETE" else "CANCELLED"
        }
        startupUploadProbeNetworkId = null
        startupUploadProbeNetworkGeneration = null
    }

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
    private var abrProof by mutableStateOf("")
    private var micMuted by mutableStateOf(false)
    private var outputFps by mutableStateOf(0)
    private var sessionWallStart by mutableStateOf(0L)
    private var statsConcurrent by mutableStateOf(-1L)
    private var statsTotal by mutableStateOf(-1L)
    private var statsAt by mutableStateOf(0L)
    private var directPhase by mutableStateOf(com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE)
    private var directPhaseDetail by mutableStateOf("")
    private var directLiveConfirmed by mutableStateOf(false)
    private var sessionChatYt by mutableStateOf(0L)
    private var sessionChatTw by mutableStateOf(0L)
    // N3 provisioning state (per GO LIVE; the RTMP key inside
    // [provisioned] is memory-only and cleared after handoff).
    // UI acknowledgement precedes preflight/Keystore work and system popups.
    private var goLiveTapPending by mutableStateOf(false)
    private var goLiveTapGeneration = 0L
    private var provisioning by mutableStateOf(false)
    private var directTitle by mutableStateOf("Mobile Gaming Streamer")
    private var directPrivacy by mutableStateOf("public")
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
    private var startupGuideVisible by mutableStateOf(false)
    private var startupStage by mutableStateOf("DESTINATIONS")
    private var startupEncoderReport by mutableStateOf<String?>(null)
    private var startupDetail by mutableStateOf("Select every destination you want this stream to reach.")
    private var startupAttemptId = ""
    private var startupStageSince = android.os.SystemClock.elapsedRealtime()

    private fun showStartupStage(stage: String, detail: String) {
        if (startupStage != stage) startupStageSince = android.os.SystemClock.elapsedRealtime()
        val newFailure = stage == "ERROR" && (startupStage != stage || startupDetail != detail)
        startupStage = stage
        startupDetail = detail
        if (newFailure) startupGuideVisible = true
    }

    private fun clearStartupReviewTransactions() {
        pendingStartupReviewTransaction = null
        acceptedStartupReviewTransaction = null
        consentedRequestedProfiles = null
        consentedOutputProfiles = null
        consentedSessionSettings = null
    }

    /** A stale consent snapshot must fail closed before any external side effect. */
    private fun ensureAcceptedStartupReviewCurrent(): Boolean {
        val transaction = acceptedStartupReviewTransaction
        val current = if (transaction == null) null else
            runCatching { currentStartupReviewInputs() }.getOrNull()
        val maxAgeMs = if (awaitingYouTubeGrant)
            StartupReviewTransactionPolicy.MAX_AUTH_WAIT_REVIEW_AGE_MS
        else StartupReviewTransactionPolicy.MAX_REVIEW_AGE_MS
        if (transaction != null && current != null && StartupReviewTransactionPolicy.isCurrent(
                transaction, current, android.os.SystemClock.elapsedRealtime(), maxAgeMs)) return true

        clearStartupReviewTransactions()
        consentedRequestedProfiles = null
        consentedOutputProfiles = null
        consentedSessionSettings = null
        provisionCancelled = true
        provisioning = false
        pendingLive = false
        broadcastStarting = false
        provisioned = null
        startupGate.cancel()
        status = when {
            transaction == null ->
                "The confirmed review is no longer available. Review the plan again before starting."
            awaitingYouTubeGrant ->
                "Google sign-in took too long. Your setup was unchanged — tap RETRY SETUP and sign in again."
            else -> "Stream setup changed or the review expired before startup completed. Review the plan again before starting."
        }
        showStartupStage("ERROR", status)
        applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
            "FAILED", status, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.OUTPUT_ROUTING))
        return false
    }

    private fun failStartup(message: String) {
        // Retire permission/worker ownership before showing a recoverable error.
        cancelStartupUploadPreflight()
        clearStartupReviewTransactions()
        startupGate.cancel()
        consentedOutputProfiles = null
        consentedRequestedProfiles = null
        consentedSessionSettings = null
        provisionCancelled = true
        provisioning = false
        pendingLive = false
        pendingReauth = false
        pendingReauthAttempt = null
        captureRequestDeferred = false
        captureTestRequested = false
        provisioned = null
        broadcastStarting = false
        if (lastGoLiveStartDispatched) {
            val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
            prefs.edit().putString(StartupPipeline.CANCELLED, startupAttemptId).apply()
            // A missing acknowledgement must not stop a different running attempt.
            if (StartupPipeline.acceptsAttempt(startupAttemptId, prefs.getString(StartupPipeline.ATTEMPT, null))) {
                RtmpBroadcastService.requestStopForAttempt(this, startupAttemptId)
            }
        }
        status = message
        showStartupStage("ERROR", message)
        applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
            "FAILED", message, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.START_DISPATCH))
        lastGoLiveStartDispatched = false
    }

    private fun pollStartupProgress() {
        if (startupAttemptId.isNotBlank() && lastGoLiveStartDispatched) {
            val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
            if (StartupPipeline.acceptsAttempt(startupAttemptId, prefs.getString(StartupPipeline.ATTEMPT, null))) {
                val stage = prefs.getString(StartupPipeline.STAGE, null)
                val detail = prefs.getString(StartupPipeline.DETAIL, null)
                if (stage != null && detail != null) {
                    showStartupStage(stage, detail)
                    startupEncoderReport = prefs.getString(StartupPipeline.ENCODER_REPORT, null)
                    if (stage in listOf("ERROR", "STOPPED")) {
                        broadcastStarting = false
                        status = detail
                    }
                }
            }
        }
        val reachedLive = StartupPipeline.acceptsAttempt(startupAttemptId,
            getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
                .getString(StartupPipeline.REACHED_LIVE_ATTEMPT, null))
        StartupPipeline.timeoutMessage(startupStage,
            android.os.SystemClock.elapsedRealtime() - startupStageSince, reachedLive)?.let { failStartup(it) }
        if (startupGuideVisible && !StartupGuide.isSetup(startupStage) && startupStage !in listOf("REVIEW", "ERROR", "LIVE", "PARTIAL", "STOPPED") &&
            !broadcastStarting && !pendingLive && !provisioning && !awaitingYouTubeGrant && !broadcastActive && !lastGoLiveStartDispatched) {
            showStartupStage("ERROR", status)
        }
    }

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
    // Captured before launching Android's picker; never retarget its result.
    private var pendingReauthAttempt: String? = null
    // Provisioning may complete while Android/auth UI has this Activity paused.
    private var captureTestRequested = false
    private var captureRequestDeferred = false
    private var capturePermissionInFlight = false
    private var captureTestAttempt: String? = null
    private var launchedPicker: com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Ticket? = null
    private var launchedAudioPermission: com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Ticket? = null
    private fun currentPickerTicket(): com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Ticket? {
        val fence = com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence
        return when {
            pendingReauth -> fence.ticket(com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Kind.REAUTH, pendingReauthAttempt)
            pendingLive -> fence.ticket(com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Kind.START, startupAttemptId)
            captureTestRequested -> fence.ticket(com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Kind.TEST, captureTestAttempt)
            else -> null
        }
    }
    private var capturePhase by mutableStateOf(CapturePhase.NOT_STARTED.name)
    private var waitingForOverlayPermission = false
    private var lastAnnouncedKind = BroadcastStatusKind.STANDBY
    private var scenes by mutableStateOf(listOf<StreamScene>())
    private var sceneTransition by mutableStateOf(SceneTransition.DEFAULT)
    private var activeSceneId by mutableStateOf<String?>(null)
    // R1: the studio route is the single source of editing truth
    // (see docs/SCENE_STUDIO_FILE_ARCHITECTURE.md).
    private var studioNav = SceneStudioNavState()
    private var sceneRoute by mutableStateOf<SceneStudioRoute>(SceneStudioRoute.Home)
    private val editorState = SceneEditorState()
    /** Dock + legal pages restorable across process death. */
    private val knownStudioPages = setOf(
        "STUDIO", "STREAM", "SCENES", "AUDIO", "TOOLS", "SETTINGS",
        "ABOUT", "TERMS", "PRIVACY", "ACCOUNTS", SettingsRoutes.ASI_CONTROL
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

    // Keep startup cancellation reachable while this Activity is backgrounded
    // and no foreground broadcast service exists yet.
    private val startupStopReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == RtmpBroadcastService.ACTION_STOP &&
                com.jubersaleem.mobilegamingstreamer.capture.StopRequestGate.accepts(
                    intent.hasExtra(StartupPipeline.EXTRA_ATTEMPT),
                    intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT), startupAttemptId) &&
                (provisioning || pendingLive || awaitingYouTubeGrant || (broadcastStarting && !broadcastActive))) onStopLive()
        }
    }

    private var lastAcceptedStatusOwner: String? = null

    private val broadcastStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != RtmpBroadcastService.ACTION_STATUS) return
            // Activity provisioning broadcasts are partial patches. Never let
            // them erase the active service snapshot during delayed delivery.
            if (!intent.hasExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START) &&
                (broadcastActive || com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
                    com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST)) return
            if (intent.hasExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START)) {
                val currentOwner = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId
                val observedOwner = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OWNER)
                val incomingWallStart = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START, 0L)
                val incomingActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
                val broadcastOwnsCapture = com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
                    com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST
                if (lastAcceptedStatusOwner != null && lastAcceptedStatusOwner != currentOwner) {
                    outputFps = 0
                }
                if (!com.jubersaleem.mobilegamingstreamer.capture.StatusObservationFence.acceptsBroadcast(
                        hasOwnerExtra = intent.hasExtra(RtmpBroadcastService.EXTRA_STATUS_OWNER),
                        observedOwner = observedOwner,
                        currentOwner = currentOwner,
                        lastAcceptedOwner = lastAcceptedStatusOwner,
                        incomingWallStart = incomingWallStart,
                        currentWallStart = sessionWallStart,
                        incomingActive = incomingActive,
                        currentActive = broadcastActive || directLiveConfirmed,
                        broadcastOwnsCapture = broadcastOwnsCapture)) return
                if (com.jubersaleem.mobilegamingstreamer.capture.StatusObservationFence.current(observedOwner, currentOwner)) {
                    lastAcceptedStatusOwner = currentOwner
                }
                val reportedAttempt = intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT)?.takeIf { it.isNotBlank() }
                if (displayedControlAttempt != null && displayedControlAttempt != reportedAttempt && pushLiveInFlight) {
                    pushLiveInFlight = false; pendingPushEncoding = null
                    lastPushOutcome = DeliveryOutcome.FAILED; lastPushOutcomeEncoding = null
                }
                displayedControlAttempt = reportedAttempt
                displayedAsiControlSession = intent.getLongExtra(RtmpBroadcastService.EXTRA_ASI_SESSION, -1L).takeIf { it > 0 }
            }
            pendingCrashReport = CrashCapture.pendingReport(this@MainActivity)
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
            outputsLine = com.jubersaleem.mobilegamingstreamer.capture.OutputStatusCodec.displayLine(
                intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_CODEC),
                intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_LINE) ?: outputsLine
            )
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
            // Activity-owned startup cannot be cleared by our own phase mirror
            // or an idle service snapshot before ACTION_START has been dispatched.
            broadcastStarting = !broadcastActive && (provisioning || pendingLive ||
                awaitingYouTubeGrant || isStartingBroadcastMessage(status))
            if (StartupPipeline.acceptsAttempt(startupAttemptId, intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT))) {
                val checkpoint = intent.getStringExtra(StartupPipeline.EXTRA_STAGE)
                if (checkpoint != null) showStartupStage(checkpoint, status)
                if (checkpoint == "ERROR" || checkpoint == "STOPPED") broadcastStarting = false
            }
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
        val observation = com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.assess(
            savedActive, heartbeat, System.currentTimeMillis())
        broadcastActive = observation == com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.State.ACTIVE
        broadcastStarting = false
        displayedControlAttempt = if (broadcastActive) prefs.getString(StartupPipeline.ATTEMPT, null)?.takeIf { it.isNotBlank() } else null
        displayedAsiControlSession = if (broadcastActive) com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asiControl.value.plan
            ?.takeIf { it.sessionId == com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.currentSessionId() }
            ?.sessionId else null
        status = if (observation == com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.State.UNKNOWN) {
            // A delayed heartbeat cannot authorize an Activity to rewrite service truth.
            "Broadcast status unavailable; waiting for service update"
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
        outputsLine = if (broadcastActive) {
            com.jubersaleem.mobilegamingstreamer.capture.OutputStatusCodec.displayLine(
                prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_CODEC, null),
                prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_LINE, "").orEmpty()
            )
        } else ""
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
        if (!broadcastActive && directPhase == "PROVISIONING" && !provisioning && !pendingLive) {
            status = "Startup was interrupted before screen sharing. Tap GO LIVE to start a fresh attempt."
            applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
                "FAILED", status, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.CONSENT))
        }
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
        statsAt = if (broadcastActive) prefs.getLong(RtmpBroadcastService.KEY_STATS_AT, 0L) else 0L
        // Seed the announcement tracker silently so a cold start never speaks.
        lastAnnouncedKind = classifyBroadcastStatus(status, broadcastActive, broadcastStarting)
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    override fun onStart() {
        super.onStart()
        // Returning from the system picker/auth must not overwrite the live
        // Activity-owned attempt with the service's previous idle snapshot.
        if (!provisioning && !pendingLive && !awaitingYouTubeGrant && !goLiveTapPending && !pendingReauth) {
            restoreBroadcastState()
        }
        val filter = IntentFilter(RtmpBroadcastService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(broadcastStatusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(broadcastStatusReceiver, filter, packageName + ".permission.INTERNAL_CONTROL", null)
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
                            pollStartupProgress()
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
        try { unregisterReceiver(startupStopReceiver) } catch (_: IllegalArgumentException) { }
        unregisterStartupNetworkCallback()
        // A provisioning round must never outlive the activity: cancel
        // it so no stale handoff can fire after recreation.
        startupGate.cancel()
        cancelStartupUploadPreflight()
        clearStartupReviewTransactions()
        consentedOutputProfiles = null
        consentedRequestedProfiles = null
        consentedSessionSettings = null
        encoderProbeGeneration++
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
                android.content.ClipData.newPlainText("MGS diagnostic report", report)
            )
            status = "Diagnostic logs copied — review before sharing"
        } catch (_: Exception) {
            status = "Couldn't copy diagnostic logs"
        }
    }

    /**
     * P1 STOP-before-service: cancel the startup generation FIRST so
     * late provisioning/consent completions are ignored, sink the
     * startup state, then stop any live session. Works while
     * provisioning, while the consent picker is open, and mid-session.
     */
    private fun onStopLive() {
        goLiveTapPending = false
        goLiveTapGeneration += 1L
        broadcastConsentSummary = null
        clearStartupReviewTransactions()
        consentedOutputProfiles = null
        consentedRequestedProfiles = null
        consentedSessionSettings = null
        resumeAfterMicrophoneDisclosure = false
        CrashCapture.crumb(this, "stop requested")
        // Clear the pre-service grant wait before broadcasting STOP, so the
        // startup receiver cannot re-enter cancellation on its own echo.
        awaitingYouTubeGrant = false
        goLiveResumeArmed = false
        pendingReauth = false
        pendingReauthAttempt = null
        startupGate.cancel()
        cancelStartupUploadPreflight()
        provisionCancelled = true
        try {
            provisionThread?.interrupt()
        } catch (_: Exception) { }
        provisionThread = null
        provisioned = null
        provisioning = false
        pendingLive = false
        captureRequestDeferred = false
        captureTestRequested = false
        broadcastStarting = false
        // P0 (dev gap closed): a STOP while the startup flow is still
        // pre-service must land in the policy too — PROVISIONING/STARTING
        // becomes COMPLETED ("Stopped before the stream started") instead
        // of lingering as a phantom in-flight phase. FAILED/COMPLETED/IDLE
        // are policy-unchanged (a FAILED record is evidence, never decayed
        // by a stop).
        applyDirectPhase(
            com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.StoppedBeforeStart
            )
        )
        val attemptToStop = startupAttemptId.takeIf { it.isNotBlank() }
            ?: getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
                .getString(StartupPipeline.ATTEMPT, null)?.takeIf { it.isNotBlank() }
        if (attemptToStop != null) {
            // A foreground-service start can still be queued while STOP arrives.
            if (lastGoLiveStartDispatched) getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
                .edit().putString(StartupPipeline.CANCELLED, attemptToStop).apply()
            RtmpBroadcastService.requestStopForAttempt(this, attemptToStop)
        } else {
            // Legacy sessions without attempt identities retain a manual stop.
            RtmpBroadcastService.requestStop(this)
        }
        lastGoLiveStartDispatched = false
        startupAttemptId = ""
        showStartupStage("STOPPED", "Startup/stream stopped. Tap Start again to review a fresh attempt.")
        status = BroadcastStatusMessages.STOPPED
    }

    override fun onResume() {
        super.onResume()
        pendingCrashReport = CrashCapture.pendingReport(this)
        accessibilityMicEnabled = MgsMicAccessibilityService.isEnabled(this)
        if (intent?.getBooleanExtra(EXTRA_AUTO_RECONNECT_CAPTURE, false) == true) {
            intent.removeExtra(EXTRA_AUTO_RECONNECT_CAPTURE)
            window.decorView.post { reconnectCapture() }
        }
        resumeProvisioningIfGrantArrived()
        if (waitingForOverlayPermission) {
            waitingForOverlayPermission = false
            if (Settings.canDrawOverlays(this)) {
                startService(Intent(this, FloatingControlService::class.java).setAction(FloatingControlService.ACTION_SHOW))
                status = "Floating controls enabled"
            } else {
                status = "Floating bubble permission was not granted"
            }
        }
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = it
    }

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        capturePermissionInFlight = false
        val ticket = launchedAudioPermission
        launchedAudioPermission = null
        if (!com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.accepts(ticket, currentPickerTicket())) {
            if (pendingLive || pendingReauth || captureTestRequested) requestProjection()
            return@registerForActivityResult
        }
        if (!pendingLive && !pendingReauth) return@registerForActivityResult
        if (granted) requestProjection()
        else {
            if (pendingReauth) {
                val attempt = pendingReauthAttempt
                pendingReauth = false; pendingReauthAttempt = null
                status = CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE
                if (attempt != null) RtmpBroadcastService.notifyCaptureReauthDeniedForAttempt(this, attempt)
                return@registerForActivityResult
            }
            clearStartupReviewTransactions()
            startupGate.cancel()
            consentedOutputProfiles = null
            consentedRequestedProfiles = null
            consentedSessionSettings = null
            pendingLive = false
            broadcastStarting = false
            provisioned = null
            status = "Audio permission is required for microphone or eligible game-audio capture"
            showStartupStage("ERROR", status)
            // P0: the Direct phase must record the failure — the old
            // code left a YouTube GO LIVE showing PROVISIONING forever.
            applyDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                    directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.MicDenied
                )
            )
        }
    }

    private var designerHandoff = false

    private val projectionPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        try {
        capturePermissionInFlight = false
        val ticket = launchedPicker
        launchedPicker = null
        if (!com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.accepts(ticket, currentPickerTicket())) {
            // A newer request can be waiting behind this picker. Never retarget
            // the old consent or denial; explicitly launch the new picker instead.
            if (pendingLive || pendingReauth || captureTestRequested) requestProjection()
            return@registerForActivityResult
        }
        val data = result.data
        // A late result after CANCEL must not launch the unrelated capture test.
        if (!pendingLive && !pendingReauth && !captureTestRequested) return@registerForActivityResult
        captureTestRequested = false
        if (result.resultCode != RESULT_OK || data == null) {
            if (pendingReauth) {
                // Denied reauth: the service sticks the need-for-action
                // state (same string — the broadcast confirms it); the
                // local set covers the stop-raced-denial window.
                val attempt = pendingReauthAttempt
                pendingReauth = false; pendingReauthAttempt = null
                status = CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE
                if (attempt != null) RtmpBroadcastService.notifyCaptureReauthDeniedForAttempt(this, attempt)
            } else {
                status = "Screen sharing permission was not granted"
                showStartupStage("ERROR", status + ". Tap Start again and confirm Android screen sharing.")
                CrashCapture.crumb(this, "consent denied")
                clearStartupReviewTransactions()
                startupGate.cancel()
                consentedOutputProfiles = null
                consentedRequestedProfiles = null
                consentedSessionSettings = null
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
            val attempt = pendingReauthAttempt
            pendingReauth = false; pendingReauthAttempt = null
            if (attempt.isNullOrBlank()) {
                status = "Capture session identity unavailable; reconnect screen capture again"
                return@registerForActivityResult
            }
            status = CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE
            RtmpBroadcastService.requestCaptureReauthForAttempt(this, result.resultCode, data, attempt)
        } else if (pendingLive) {
            // P1: a STOP that raced consent sinks this completion —
            // no session may launch after the user cancelled.
            if (!startupGate.isCurrent(startupToken)) {
                clearStartupReviewTransactions()
                consentedOutputProfiles = null
                consentedRequestedProfiles = null
                consentedSessionSettings = null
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
            if (!ensureAcceptedStartupReviewCurrent()) return@registerForActivityResult
            showStartupStage("VALIDATING", "Screen sharing approved. Validating destination keys and output plan.")
            CrashCapture.crumb(this, "consent granted")
            // N3/N4/Part E handoff: the YouTube leg (when selected)
            // travels on the provisioned endpoint (memory-only; the
            // field clears the moment the intent is built), custom
            // legs on their server + vault key. Ordered outputs map
            // to primary/secondary/extras; single/dual selections
            // reproduce the historical handoff exactly.
            val selection = currentLiveSelection()
            // Keys/records can change in Settings while Android's picker is open.
            // Revalidate at handoff: never substitute another destination's URL.
            val handoffBlock = LiveSelectionPolicy.blockReason(
                selection, liveCustomRecords(), { hasCustomKey(it) },
                isYouTubeLinked(), isYouTubeChannelMissing()
            ) ?: if (selection.youtube && provisioned == null) {
                "YouTube preparation is no longer available. Tap GO LIVE for a fresh attempt."
            } else null
            if (handoffBlock != null) {
                clearStartupReviewTransactions()
                consentedOutputProfiles = null
                consentedRequestedProfiles = null
                consentedSessionSettings = null
                pendingLive = false
                broadcastStarting = false
                provisioned = null
                startupGate.cancel()
                status = handoffBlock
                showStartupStage("ERROR", status)
                applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
                    "FAILED", status, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.OUTPUT_ROUTING))
                return@registerForActivityResult
            }
            val outputs = planOutputs(selection)
            val direct = if (selection.youtube) provisioned else null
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
            val reviewTransaction = acceptedStartupReviewTransaction ?: run {
                failStartup("The confirmed review is no longer available. Review the plan again before starting.")
                return@registerForActivityResult
            }
            val liveRouting = resolveReviewedDestinationPlan(
                outputs = outputs,
                directRtmpUrl = direct?.rtmpUrl,
                transaction = reviewTransaction
            )
            val routed = liveRouting.routed
            routed.refusal?.let { refusal ->
                clearStartupReviewTransactions()
                consentedOutputProfiles = null
                consentedRequestedProfiles = null
                consentedSessionSettings = null
                status = refusal.describe()
                showStartupStage("ERROR", status)
                CrashCapture.crumb(this, "output routing refused")
                pendingLive = false
                provisioned = null
                broadcastStarting = false
                applyDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                        directPhase, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.RoutingRefused(status)
                    )
                )
                startupGate.cancel()
                return@registerForActivityResult
            }
            if (!StartupProfileFence.matchesBoth(consentedRequestedProfiles, consentedOutputProfiles,
                    liveRouting.requestedProfiles, liveSelectedProfiles) ||
                consentedSessionSettings != currentStartupSessionSettings()) {
                clearStartupReviewTransactions()
                consentedOutputProfiles = null
                consentedRequestedProfiles = null
                consentedSessionSettings = null
                status = "Output settings or device evidence changed after review. Review the stream again before starting."
                showStartupStage("ERROR", status)
                pendingLive = false
                provisioned = null
                broadcastStarting = false
                startupGate.cancel()
                applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
                    "FAILED", status, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.OUTPUT_ROUTING))
                return@registerForActivityResult
            }
            clearStartupReviewTransactions()
            val independent = routed.usesIndependentPipelines
            val plan: LiveOutputPlan? = if (independent) null else resolveOutputPlan(outputs)
            if (!independent && plan == null) {
                showStartupStage("ERROR", status)
                // resolveOutputPlan already set an actionable status line.
                pendingLive = false
                provisioned = null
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
            // The bounded plan is the sole endpoint resolution. Deriving the
            // compatibility scalars from its ordered rows guarantees that the
            // service's primary/secondary/extra handoff is byte-for-byte aligned.
            val planEntries = v2Plan.entries
            val primaryUrl = planEntries.firstOrNull()?.url.orEmpty().trim()
            val secondEntry = planEntries.getOrNull(1)
            val secondUrl = secondEntry?.url?.trim()
            val extraPairs = planEntries.drop(2).map { it.url.trim() to it.label }
            val liveIntent = Intent(this, RtmpBroadcastService::class.java).apply {
                action = RtmpBroadcastService.ACTION_START
                putExtra(StartupPipeline.EXTRA_ATTEMPT, startupAttemptId)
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
                    liveRouting.iframeSeconds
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
                // Optional diagnostic-only original request in v2 output order.
                // The consent fence above validates these exact profiles.
                val reviewedRequests = v2Plan.entries.mapNotNull { liveRouting.requestedProfiles[it.destinationId] }
                if (reviewedRequests.size == v2Plan.entries.size) {
                    com.jubersaleem.mobilegamingstreamer.capture.RequestedMediaEvidence.encode(reviewedRequests)?.let {
                        putExtra(RtmpBroadcastService.EXTRA_REQUESTED_MEDIA_EVIDENCE, it)
                    }
                }
                putExtra(RtmpBroadcastService.EXTRA_STREAMING_MODE, streamingMode.name)
                putExtra(RtmpBroadcastService.EXTRA_AUDIO_MODE, audioMode)
                putExtra(RtmpBroadcastService.EXTRA_VISUAL_MODE, visualMode.name)
                putExtra(RtmpBroadcastService.EXTRA_VISUAL_CUSTOM, VisualQualityPolicy.encode(visualCustom))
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
                // The reference library is loaded/frozen by the broadcast service.
                // Never attach a legacy pixel-scene payload to a new programme.
                val sceneConfig: String? = null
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
                if (secondEntry != null && secondUrl != null) {
                    putExtra(RtmpBroadcastService.EXTRA_SECONDARY_STREAM_URL, secondUrl)
                    putExtra(RtmpBroadcastService.EXTRA_SECONDARY_LABEL, secondEntry.label)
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
                    planEntries.firstOrNull()?.let { entry -> entry.label.ifBlank { entry.destinationId } }
                        ?: if (direct != null) "YouTube" else "Manual RTMP"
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
                showStartupStage("DISPATCHED", "Screen sharing approved. Waiting for Android to acknowledge the stream service.")
                startForegroundService(liveIntent)
                lastGoLiveStartDispatched = true
                // A user-initiated GO LIVE must always restore the floating controls,
                // including during encoder preparation or RTMP connection failures.
                // ACTION_SHOW clears any previous drag-to-dismiss preference.
                runCatching {
                    if (Settings.canDrawOverlays(this)) startService(
                        Intent(this, FloatingControlService::class.java).setAction(FloatingControlService.ACTION_SHOW))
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
                status = "Could not start streaming service (${error.javaClass.simpleName}). Check capture/audio permissions and retry."
                showStartupStage("ERROR", status)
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
        } catch (error: Exception) {
            failStartup("Screen sharing returned, but startup failed before handoff completed (${error.javaClass.simpleName}). Review destinations and retry.")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Progress identity is safe to retain; projection consent/endpoints are not.
        outState.putString("startup_attempt_ui", startupAttemptId)
        launchedPicker?.let {
            outState.putString("projection_picker_kind_ui", it.kind.name)
            outState.putString("projection_picker_attempt_ui", it.attempt)
        }
        launchedAudioPermission?.let {
            outState.putString("audio_permission_kind_ui", it.kind.name)
            outState.putString("audio_permission_attempt_ui", it.attempt)
        }
        if (pendingReauth) {
            outState.putString("capture_reauth_attempt_ui", pendingReauthAttempt)
            outState.putBoolean("capture_reauth_deferred_ui", captureRequestDeferred)
        }
        outState.putBoolean("startup_dispatched_ui", lastGoLiveStartDispatched)
        outState.putBoolean("startup_guide_ui", startupGuideVisible)
        outState.putString("startup_stage_ui", startupStage)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerStartupNetworkCallback()
        if (savedInstanceState != null) {
            startupAttemptId = savedInstanceState.getString("startup_attempt_ui").orEmpty()
            val pickerKind = com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Kind.entries
                .firstOrNull { it.name == savedInstanceState.getString("projection_picker_kind_ui") }
            launchedPicker = pickerKind?.let { com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.ticket(
                it, savedInstanceState.getString("projection_picker_attempt_ui")) }
            val audioKind = com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.Kind.entries
                .firstOrNull { it.name == savedInstanceState.getString("audio_permission_kind_ui") }
            launchedAudioPermission = audioKind?.let { com.jubersaleem.mobilegamingstreamer.capture.ProjectionPickerFence.ticket(
                it, savedInstanceState.getString("audio_permission_attempt_ui")) }
            capturePermissionInFlight = launchedPicker != null || launchedAudioPermission != null
            pendingReauthAttempt = savedInstanceState.getString("capture_reauth_attempt_ui")?.takeIf { it.isNotBlank() }
            pendingReauth = pendingReauthAttempt != null
            captureRequestDeferred = pendingReauth && savedInstanceState.getBoolean("capture_reauth_deferred_ui", false)
            lastGoLiveStartDispatched = savedInstanceState.getBoolean("startup_dispatched_ui", false)
            startupGuideVisible = savedInstanceState.getBoolean("startup_guide_ui", false)
            val previous = savedInstanceState.getString("startup_stage_ui", "DESTINATIONS")
            if (lastGoLiveStartDispatched) {
                showStartupStage("DISPATCHED", "Restoring progress for the dispatched service. Screen-sharing consent is not reused.")
                pollStartupProgress()
            } else if (previous !in listOf("DESTINATIONS", "OUTPUT", "STOPPED", "LIVE")) {
                showStartupStage("ERROR", "Startup was interrupted before service handoff. Start again and approve fresh Android screen sharing.")
            }
        }
        val startupCommands = IntentFilter(RtmpBroadcastService.ACTION_STOP)
        androidx.core.content.ContextCompat.registerReceiver(
            this, startupStopReceiver, startupCommands,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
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
        directTitle = appPreferences.getString("direct_title", "Mobile Gaming Streamer")
            ?.ifBlank { "Mobile Gaming Streamer" } ?: "Mobile Gaming Streamer"
        directPrivacy = appPreferences.getString("direct_privacy", "public")
            ?.takeIf { YouTubeDirectApi.Privacy.isValid(it) }
            ?: "public"
        // Appearance + broadcast metadata (persistent, local-only).
        themeMode = ThemePrefs.decode(
            appPreferences.getString(ThemePrefs.KEY_THEME_MODE, null)
        )
        materialStyle = ThemePrefs.decodeMaterial(
            appPreferences.getString(ThemePrefs.KEY_THEME_MATERIAL, null)
        )
        styleSettings = MgsStyleSettings(
            plateRichness = ThemePrefs.decodeRichness(appPreferences.getString(ThemePrefs.KEY_THEME_RICHNESS, null)),
            gradient = ThemePrefs.decodeGradient(appPreferences.getString(ThemePrefs.KEY_THEME_GRADIENT, null)),
            wallpaper = ThemePrefs.decodeWallpaper(
                appPreferences.getString(ThemePrefs.KEY_THEME_WALLPAPER, null)
            ),
            frostBlurDp = ThemePrefs.decodeFrost(
                appPreferences.getString(ThemePrefs.KEY_THEME_FROST, null)
            ),
            neuExtrude = ThemePrefs.decodeExtrude(
                appPreferences.getString(ThemePrefs.KEY_THEME_EXTRUDE, null)
            )
        )
        studioPalette = ThemePrefs.decodePalette(
            appPreferences.getString(ThemePrefs.KEY_THEME_PALETTE, null)
        )
        val (loadedMeta, loadedPresets) = BroadcastMetadataCodec.decode(
            appPreferences.getString(BroadcastMetadataCodec.PREFS_KEY, null)
        )
        broadcastMetadata = loadedMeta.copy(
            title = directTitle,
            privacy = directPrivacy
        )
        metadataPresets = loadedPresets
        // M2: pre-flight encoder support (background; UI fail-open).
        refreshEncoderSupport()
        setContent {
            MgsTheme(
                darkTheme = ThemePrefs.isDark(
                    themeMode,
                    androidx.compose.foundation.isSystemInDarkTheme()
                ),
                material = materialStyle,
                studio = studioPalette,
                style = styleSettings
            ) {
                BackHandler(enabled = page != "STREAM") {
                    // R1 back order: editor -> Scenes Home -> Stream
                    // (R6-R8 sheets plug in before the editor step).
                    if (page == "SCENES" && studioNav.handleBack()) {
                        syncSceneRoute()
                    } else {
                        page = when (page) {
                            "ABOUT", "TERMS", "PRIVACY", "ACCOUNTS" -> "SETTINGS"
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
                        broadcastStarting = broadcastStarting || goLiveTapPending,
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
                        customDestinationKeys = liveCustomRecords().associate { it.id to hasCustomKey(it.id) },
                        outputDestinations = authGateTick.let { buildOutputLayoutDestinations() },
                        youTubeDualVertical = dualVerticalTick.let {
                            YouTubeDualVerticalSettings.read(this@MainActivity)
                        },
                        // Stage 0: the per-destination profiles the editor
                        // edits, and the pre-GO-LIVE compatibility line
                        // computed from the same plan GO LIVE builds.
                        destinationProfiles = authGateTick.let { editableDestinationProfiles() },
                        outputPlanLine = authGateTick.let { outputPlanPreview() },
                        orientationSaveError = orientationSaveError,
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
                        broadcastConsentSummary = broadcastConsentSummary,
                        startupGuideVisible = startupGuideVisible,
                        startupStage = startupStage,
                        startupDetail = startupDetail,
                        startupReview = if (startupGuideVisible || broadcastConsentSummary != null) startupReviewPlan() else StartupGuideReview(),
                        startupEncoderReport = startupEncoderReport,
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
                        materialStyle = materialStyle,
                        studioPalette = studioPalette,
                        styleSettings = styleSettings,
                        broadcastMetadata = broadcastMetadata,
                        metadataPresets = metadataPresets,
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
                        onGoLive = {
                            if (!broadcastActive && !broadcastStarting && !pendingLive) refreshEncoderSupport()
                            startupGuideVisible = true
                            showStartupStage("DESTINATIONS", "Review platforms, each output layout and scene before publication.")
                        },
                        onOpenStartupGuide = {
                            if (!broadcastActive && !broadcastStarting && !pendingLive) refreshEncoderSupport()
                            startupGuideVisible = true
                            if (broadcastActive) {
                                showStartupStage("LIVE", status)
                            } else if (status.startsWith(BroadcastStatusMessages.PARTLY_LIVE_PREFIX)) {
                                showStartupStage("PARTIAL", status)
                            } else if (!broadcastStarting && !provisioning && !pendingLive && !lastGoLiveStartDispatched && startupStage !in listOf("ERROR", "STOPPED")) {
                                showStartupStage("DESTINATIONS", "Turn on each platform you intend to publish to. Add or edit destinations on Stream if anything is missing.")
                            }
                        },
                        onDismissStartupGuide = {
                            if (broadcastConsentSummary == null && !pendingLive && !provisioning && !broadcastActive)
                                cancelStartupUploadPreflight(reason = StartupUploadCapacityPolicy.State.SKIPPED)
                            startupGuideVisible = false
                        },
                        onContinueStartupGuide = {
                            when {
                                startupStage == "OUTPUT" -> {
                                    val reason = computeGoLiveBlockReason() ?: BroadcastMetadata.validate(broadcastMetadata) ?: startupReviewPlan().let { it.blockReason ?: it.pictureBlock(visualMode, visualCustom) }
                                    if (reason != null) status = reason else acknowledgeGoLiveTap()
                                }
                                startupStage == "SCENES" && startupReviewPlan().sceneBlockReason != null -> {
                                    status = startupReviewPlan().sceneBlockReason.orEmpty()
                                }
                                StartupGuide.next(startupStage, streamingMode) != null -> {
                                    val next = StartupGuide.next(startupStage, streamingMode)!!
                                    if (next == "OUTPUT") {
                                        if (streamingMode == StreamingMode.AUTO) startStartupUploadPreflight()
                                        else if (startupUploadProbeState == "CHECKING") cancelStartupUploadPreflight()
                                    }
                                    showStartupStage(next, "Review each named platform. Controls save immediately; verify the selected plan before publishing.")
                                }
                                startupStage in listOf("ERROR", "STOPPED") -> {
                                    startupAttemptId = ""
                                    startupEncoderReport = null
                                    lastGoLiveStartDispatched = false
                                    showStartupStage("DESTINATIONS", "Review destinations before a fresh attempt. No capture consent is reused.")
                                }
                            }
                        },
                        onBackStartupGuide = {
                            StartupGuide.previous(startupStage, streamingMode)?.let { showStartupStage(it, "Review saved settings for each selected platform.") }
                        },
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
                                captureTestAttempt = java.util.UUID.randomUUID().toString()
                                captureTestRequested = true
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
                        onDismissAccessibility = {
                            showAccessibilityDisclosure = false
                            resumeAfterMicrophoneDisclosure = false
                        },
                        onDismissBroadcastConsent = {
                            broadcastConsentSummary = null
                            clearStartupReviewTransactions()
                            startupGuideVisible = true
                            showStartupStage("OUTPUT", "Publication review was cancelled. Check outputs, then continue only when you are ready to publish.")
                        },
                        onConfirmBroadcastConsent = { acknowledgeGoLiveTap(confirmed = true) },
                        onConfirmAccessibility = {
                            // Record only the explicit in-app affirmative action.
                            // Android Settings and runtime permissions remain separate.
                            getSharedPreferences("mgs_preferences", MODE_PRIVATE).edit()
                                .putInt(PermissionDisclosures.MICROPHONE_CONSENT_VERSION_KEY, PermissionDisclosures.MICROPHONE_VERSION)
                                .putLong(PermissionDisclosures.MICROPHONE_CONSENT_TIME_KEY, System.currentTimeMillis())
                                .apply()
                            showAccessibilityDisclosure = false
                            val resumeStartup = resumeAfterMicrophoneDisclosure
                            resumeAfterMicrophoneDisclosure = false
                            if (resumeStartup) acknowledgeGoLiveTap()
                            else startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onDismissStreamKey = { showStreamKeyDialog = false },
                        onCopyCrashReport = { copyCrashReport() },
                        onClearLocalCrashHistory = {
                            CrashCapture.clearLocalHistory(this@MainActivity).also { cleared ->
                                if (cleared) pendingCrashReport = null
                            }
                        },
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
                        onQualityChange = { updateSelectedVideo(qualityValue = it) },
                        onFpsChange = { updateSelectedVideo(fpsValue = it.toIntOrNull()) },
                        onOrientationChange = {
                            orientation = it
                            refreshEncoderSupport()
                        },
                        onIframeChange = { iframeSeconds = it },
                        // N3/N6: governor + Direct metadata (persisted) +
                        // the independent mic mute (service-owned).
                        onAbrChange = {
                            abrEnabled = it
                            appPreferences.edit().putBoolean("abr_enabled", it).apply()
                            if (broadcastActive || broadcastStarting) displayedAsiControlSession?.let { session ->
                                RtmpBroadcastService.requestAutoBitrateForSession(this@MainActivity, it, session)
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
                            displayedControlAttempt?.let { attempt ->
                                RtmpBroadcastService.requestMicMutedForAttempt(this@MainActivity, it, attempt)
                            }
                        },
                        onDestinationChange = { setLegacyDestination(it) },
                        onSaveDestination = { saveDestination() },
                        onAddCustomDestination = { name, server, key ->
                            addCustomDestination(name, server, key)
                        },
                        onUpdateCustomDestination = { id, name, server, key ->
                            updateCustomDestination(id, name, server, key)
                        },
                        onDeleteCustomDestination = { id -> deleteCustomDestination(id) },
                        onToggleCustomDestination = { id, selected ->
                            toggleCustomDestinationSelection(id, selected)
                        },
                        onToggleYouTubeSelection = { selected -> toggleYouTubeSelection(selected) },
                        onYouTubeSignIn = {
                            // The settings page's Sign In button must ask
                            // for the login directly — same flow the GO
                            // LIVE gate uses (arm the provider, open the
                            // real Google account chooser).
                            try {
                                val manager = ChatManagerHolder.get(this)
                                manager.setEnabled(ChatProviderId.YOUTUBE, true)
                                manager.beginLink(ChatProviderId.YOUTUBE)
                                if (!YouTubeAuthActivity.open(this)) {
                                    manager.unlink(ChatProviderId.YOUTUBE)
                                    status = "Couldn't open Google sign-in — try again."
                                }
                            } catch (_: Exception) {
                                status = "Couldn't start Google sign-in — try again."
                            }
                        },
                        onToggleYouTubeDualVertical = { on -> setYouTubeDualVerticalEnabled(on) },
                        onSaveYouTubeDualVertical = { server, key -> saveYouTubeDualVertical(server, key) },
                        onClearYouTubeDualKey = { clearYouTubeDualKey() },
                        onMatchSelectedOutputs = { matchSelectedOutputs() },
                        onSaveDestinationProfile = { id, profile ->
                            saveDestinationProfile(id, profile)
                        },
                        onSelectStreamingMode = { mode -> saveStreamingMode(mode) },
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
                                if (pushed != liveSceneEncoding && !pushLiveInFlight && displayedControlAttempt != null) {
                                    RtmpBroadcastService.requestSceneUpdate(
                                        this@MainActivity,
                                        pushed,
                                        sceneTransition.encode(), displayedControlAttempt
                                    )
                                    pushLiveInFlight = true
                                    pendingPushEncoding = pushed
                                    lastPushOutcome = null
                                    lastPushOutcomeEncoding = null
                                }
                            }
                        },
                        onPushLive = { id -> applyStagedSceneToLive(id) },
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
                        onSceneScreenLayout = { id, layout ->
                            updateScene(id) { it.copy(screenLayout = layout) }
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
                        onMaterialChange = { style ->
                            materialStyle = style
                            appPreferences.edit()
                                .putString(ThemePrefs.KEY_THEME_MATERIAL, ThemePrefs.encodeMaterial(style))
                                .apply()
                        },
                        onStudioPaletteChange = { palette ->
                            studioPalette = palette
                            appPreferences.edit()
                                .putString(ThemePrefs.KEY_THEME_PALETTE, ThemePrefs.encodePalette(palette))
                                .apply()
                        },
                        onStyleChange = { next ->
                            val clean = next.clamped()
                            styleSettings = clean
                            appPreferences.edit()
                                .putString(ThemePrefs.KEY_THEME_WALLPAPER, ThemePrefs.encodeWallpaper(clean.wallpaper))
                                .putString(ThemePrefs.KEY_THEME_FROST, ThemePrefs.encodeFloat(clean.frostBlurDp))
                                .putString(ThemePrefs.KEY_THEME_EXTRUDE, ThemePrefs.encodeFloat(clean.neuExtrude))
                                .putString(ThemePrefs.KEY_THEME_GRADIENT, clean.gradient.name)
                                .putString(ThemePrefs.KEY_THEME_RICHNESS, ThemePrefs.encodeFloat(clean.plateRichness))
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

    /** Render the accepted tap before preflight starts. No API work in this callback. */
    private fun acknowledgeGoLiveTap(confirmed: Boolean = false) {
        if (designerHandoff || broadcastActive || broadcastStarting) return
        if (com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST) {
            status = "Broadcast capture is still owned by the service; wait for its status or stop it explicitly."
            return
        }
        val referenceSharing = com.arcstream.studio.capture.ScreenCaptureRegistry.diagnostics.value.sessionState
        if (referenceSharing in listOf("starting", "capturing") ||
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
                com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.DESIGNER) {
            designerHandoff = true
            com.arcstream.studio.capture.ScreenCaptureService.stop(this)
            lifecycleScope.launch {
                val stopped = kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                    while (com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
                        com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.DESIGNER) kotlinx.coroutines.delay(50L)
                    true
                }
                designerHandoff = false
                if (stopped == true && com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() == null)
                    acknowledgeGoLiveTap(confirmed)
                else status = "Local preview has not released capture yet. Stop preview before GO LIVE."
            }
            return
        }
        if (goLiveTapPending || broadcastActive || broadcastStarting || provisioning) return
        if (requestMissingMicrophoneDisclosure()) return
        if (confirmed) {
            val reviewed = pendingStartupReviewTransaction
            val visibleSummary = broadcastConsentSummary
            if (reviewed == null || visibleSummary == null) {
                clearStartupReviewTransactions()
                broadcastConsentSummary = null
                status = "The reviewed plan is no longer available. Review it again before starting."
                showStartupStage("OUTPUT", status)
                return
            }
            val currentInputs = runCatching { currentStartupReviewInputs() }.getOrNull()
            if (currentInputs == null || !StartupReviewTransactionPolicy.isCurrent(
                    reviewed, currentInputs, android.os.SystemClock.elapsedRealtime())) {
                clearStartupReviewTransactions()
                broadcastConsentSummary = null
                consentedRequestedProfiles = null
                consentedOutputProfiles = null
                consentedSessionSettings = null
                status = "Stream setup changed or the review expired. Review the plan again before starting."
                showStartupStage("OUTPUT", status)
                return
            }
            val setupProblem = computeGoLiveBlockReason() ?: BroadcastMetadata.validate(broadcastMetadata)
            if (setupProblem != null) {
                clearStartupReviewTransactions()
                broadcastConsentSummary = null
                status = setupProblem
                showStartupStage("OUTPUT", status)
                return
            }
            pendingStartupReviewTransaction = null
            acceptedStartupReviewTransaction = reviewed
            consentedSessionSettings = currentStartupSessionSettings()
            consentedRequestedProfiles = reviewed.requestedProfiles
            consentedOutputProfiles = reviewed.selectedProfiles
            com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.freezeReviewedScenes(
                this, reviewed.report.selections.mapNotNull { it.selected })
            broadcastConsentSummary = null
        } else {
            val prepared = try {
                buildStartupReviewTransaction()
            } catch (_: Exception) {
                clearStartupReviewTransactions()
                broadcastConsentSummary = null
                status = "Could not build a consistent startup review. Check destinations and try again."
                showStartupStage("OUTPUT", status)
                return
            }
            val selection = currentLiveSelection()
            val vertical = YouTubeDualVerticalSettings.read(this)
            val review = prepared.guideReview
            val setupProblem = computeGoLiveBlockReason() ?: BroadcastMetadata.validate(broadcastMetadata)
                ?: review.blockReason ?: review.pictureBlock(visualMode, visualCustom)
            if (setupProblem != null) {
                clearStartupReviewTransactions()
                broadcastConsentSummary = null
                status = setupProblem
                return
            }
            val summary = BroadcastConsentText.build(
                destinationLabels = prepared.outputRefs.map { it.label },
                audioMode = audioMode,
                youtubePrivacy = if (selection.youtube) directPrivacy else null,
                plainRtmp = prepared.outputRefs.any { it.serverUrl.startsWith("rtmp://", ignoreCase = true) } ||
                    (selection.youtube && vertical.enabled && vertical.serverUrl.startsWith("rtmp://", ignoreCase = true))
            ) + review.consentDetail(broadcastMetadata,
                visualMode.name + " · " + VisualQualityPolicy.encode(visualCustom) + " · selection mode " + streamingMode.name +
                    " · keyframe interval " + prepared.transaction.report.iframeSeconds + " s")
            pendingStartupReviewTransaction = prepared.transaction
            broadcastConsentSummary = summary
            showStartupStage("REVIEW", "Review destinations, privacy, audio and publication before Android permissions.")
            return
        }
        broadcastConsentSummary = null
        goLiveTapPending = true
        startupGuideVisible = true
        showStartupStage("PREPARING", "Checking destinations, then requesting Android screen-sharing permission.")
        status = "Preparing stream… Checking destinations, then requesting screen-sharing permission."
        val generation = ++goLiveTapGeneration
        // Frame callbacks precede traversal; post the work from that callback
        // so Compose gets a frame for the busy state before preflight can run.
        window.decorView.postOnAnimation {
            window.decorView.post {
                if (!goLiveTapPending || generation != goLiveTapGeneration || isFinishing || isDestroyed) return@post
                goLiveTapPending = false
                try {
                    startBroadcastFlow()
                    if (!broadcastStarting && !provisioning && !pendingLive && !awaitingYouTubeGrant && !broadcastActive) {
                        showStartupStage("ERROR", status)
                    }
                } catch (error: Exception) {
                    failStartup("Startup preflight failed (${error.javaClass.simpleName}). Review destinations and try again.")
                }
            }
        }
    }

    /** Covers enabling the service directly in Android Settings, outside our dialog. */
    private fun requestMissingMicrophoneDisclosure(): Boolean {
        val accepted = getSharedPreferences("mgs_preferences", MODE_PRIVATE)
            .getInt(PermissionDisclosures.MICROPHONE_CONSENT_VERSION_KEY, 0)
        if (audioMode != RtmpBroadcastService.AUDIO_MODE_GAME &&
            MgsMicAccessibilityService.isEnabled(this) && accepted < PermissionDisclosures.MICROPHONE_VERSION) {
            resumeAfterMicrophoneDisclosure = true
            showAccessibilityDisclosure = true
            return true
        }
        return false
    }

    private fun startBroadcastFlow() {
        if (requestMissingMicrophoneDisclosure()) return
        if (broadcastActive || broadcastStarting) { status = "Broadcast is already running or starting"; return }
        if (provisioning) { status = "Preparing your YouTube broadcast…"; return }
        if (!ensureAcceptedStartupReviewCurrent()) return
        // P1: every GO LIVE mints a startup generation; STOP cancels
        // it so late completions below are ignored, never launched.
        startupToken = startupGate.begin()
        startupAttemptId = java.util.UUID.randomUUID().toString()
        startupEncoderReport = null
        lastGoLiveStartDispatched = false
        showStartupStage("PREPARING", "Checking selected destinations and preparing any YouTube broadcast.")
        awaitingYouTubeGrant = false
        CrashCapture.crumb(this, "go-live tapped dest=" + destination.name)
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
            clearStartupReviewTransactions()
            consentedRequestedProfiles = null
            consentedOutputProfiles = null
            consentedSessionSettings = null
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
            if (key.isBlank()) { clearStartupReviewTransactions(); showStreamKeyDialog = true; status = "Stream key required"; return }
            if (!StreamUrlValidator.isValidRtmpServerUrl(normalizedServer)) {
                clearStartupReviewTransactions()
                status = "Enter a valid RTMP server URL, such as rtmp://server.example/live"; return
            }
            server = normalizedServer
            key = key.trim()
            if (rememberStreamKey) {
                try {
                    StreamKeyVault.save(this, key)
                } catch (error: Exception) {
                    clearStartupReviewTransactions()
                    status = "Could not securely save the stream key: " + (error.message ?: "Android Keystore unavailable")
                    return
                }
            } else {
                StreamKeyVault.clear(this)
            }
        }

        // Local controls must be visible before any Google/network work.
        // Missing permission is handled by the existing explicit settings route.
        if (Settings.canDrawOverlays(this)) {
            startService(Intent(this, FloatingControlService::class.java)
                .setAction(FloatingControlService.ACTION_SHOW))
        }

        // YouTube leg (when selected): provision the bound broadcast +
        // stream first; projection follows on success.
        if (selection.youtube) {
            startProvisioning(startupToken)
            return
        }
        pendingLive = true
        broadcastStarting = true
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
                            // Re-anchor the reviewed plan's clock now that the external
                            // sign-in finished. Only device/network evidence may have
                            // drifted during OAuth; rebaseAfterAuth fails closed if any
                            // consent-meaning input changed while the user was away.
                            acceptedStartupReviewTransaction?.let { reviewed ->
                                runCatching { currentStartupReviewInputs() }.getOrNull()?.let { current ->
                                    StartupReviewTransactionPolicy.rebaseAfterAuth(
                                        reviewed, current, android.os.SystemClock.elapsedRealtime())
                                }?.let { acceptedStartupReviewTransaction = it }
                            }
                            status = "YouTube connected — continuing GO LIVE"
                            startBroadcastFlow()
                        }
                        is ChatDeviceAuth.State.Denied -> {
                            clearStartupReviewTransactions()
                            status = result.reason.ifBlank { "Google sign-in was cancelled" }
                        }
                        is ChatDeviceAuth.State.Failed -> {
                            clearStartupReviewTransactions()
                            status = result.reason.ifBlank { "Google sign-in failed" }
                        }
                        else -> {
                            clearStartupReviewTransactions()
                            status = "Google sign-in didn't finish — tap GO LIVE to try again."
                        }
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
        if (!ensureAcceptedStartupReviewCurrent()) return
        val reviewTransaction = acceptedStartupReviewTransaction ?: return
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
        val title = directTitle.ifBlank { "Mobile Gaming Streamer" }
        val privacy = directPrivacy
        val description = broadcastMetadata.description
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
        val youTubeSelected = reviewTransaction.report.selections.any {
            it.destinationId == CustomDestinationPolicy.YOUTUBE_ID
        }
        val directProfile = if (youTubeSelected) {
            reviewTransaction.report.selections.firstOrNull {
                it.destinationId == CustomDestinationPolicy.YOUTUBE_ID
            }?.selected
        } else null
        val declaredProfile = directProfile?.let {
            CdnProfile.of(it.quality, DestinationProfileRules.snapFps(it.fps))
        } ?: CdnProfile.of(quality, fps.toIntOrNull() ?: 30)
        // Dual-stream broadcasts are created with Autostart off so Studio's
        // vertical layout editor is available. The dual path then requests LIVE.
        val dualPlanned = reviewTransaction.report.selections.any {
            it.destinationId == YouTubeDualVerticalSettings.OUTPUT_ID
        }
        // Reserve the other selected YouTube ingestion keys BEFORE Direct chooses an idle stream.
        // In particular Studio's vertical key may also appear in liveStreams.list.
        val reservedYouTubeKeys = planOutputs(currentLiveSelection()).filterNot { it.isYouTube }
            .mapNotNull { customOutputUrl(it) }
            .filter { com.jubersaleem.mobilegamingstreamer.destinations.YouTubeIngest.isYouTube(
                com.jubersaleem.mobilegamingstreamer.destinations.YouTubeIngest.classify(it)) }
            .mapNotNull { com.jubersaleem.mobilegamingstreamer.destinations.YouTubeIngest.streamKeyOf(it) }
            .toSet()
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
                            var opened = false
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
                                if (YouTubeAuthActivity.open(this)) {
                                    // One-shot GO LIVE: onResume resumes the
                                    // flow once the grant lands.
                                    awaitingYouTubeGrant = true
                                    opened = true
                                }
                            } catch (_: Exception) { }
                            provisioning = false
                            broadcastStarting = false
                            status = if (awaitingYouTubeGrant) {
                                "Complete Google sign-in to connect YouTube — GO LIVE resumes automatically."
                            } else {
                                clearStartupReviewTransactions()
                                "Complete Google sign-in to connect YouTube, then tap GO LIVE again."
                            }
                            // P0: the phase records that sign-in is the
                            // stage in flight (AuthWait), or that the
                            // flow failed to open it (AuthTerminal).
                            applyDirectPhase(
                                com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.decide(
                                    directPhase,
                                    if (opened) com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.AuthWait
                                    else com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Event.AuthTerminal(status)
                                )
                            )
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
                    com.jubersaleem.mobilegamingstreamer.direct.AuthorizedYouTubeTransport(
                        UrlConnectionTransport(), token, ChatManagerHolder.directTokens(this),
                        reserveRetry = { directSpend(YouTubeDirectApi.COST_LIST) }
                    ), token, title, privacy,
                    provisioningNowIso(), profile = declaredProfile,
                    spend = ::directSpend,
                    // One startup authority for both single and dual output: the service
                    // verifies exact-bound ingest, requests the legal lifecycle transition,
                    // and confirms it with a read. Do not race YouTube auto-start against it.
                    enableAutoStart = false,
                    description = description,
                    excludedStreamKeys = reservedYouTubeKeys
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
        // Activity provisioning is no longer authoritative after the service
        // has a fresh live snapshot. Do not overwrite its lifecycle in prefs.
        val serviceState = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
        val serviceHeartbeat = serviceState.getLong(RtmpBroadcastService.KEY_HEARTBEAT, 0L)
        if (com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST ||
            com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.assess(
                serviceState.getBoolean(RtmpBroadcastService.KEY_ACTIVE, false), serviceHeartbeat,
                System.currentTimeMillis()) == com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.State.ACTIVE) return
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
                    .setPackage(packageName)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE, status)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE, outcome.phase)
                    .putExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL, outcome.detail)
                    .putExtra(StartupPipeline.EXTRA_ATTEMPT, startupAttemptId)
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
                // This completion belongs to an abandoned attempt; it must not
                // clear the busy flag of a newer attempt now owning the UI.
                return@runOnUiThread
            }
            provisioning = false
            if (failure != null || provisioned == null) {
                clearStartupReviewTransactions()
                broadcastStarting = false
                status = failure?.message ?: "YouTube provisioning failed."
                showStartupStage("ERROR", status)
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
            if (!ensureAcceptedStartupReviewCurrent()) return@runOnUiThread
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
            DirectQuota.withReservationLock {
                val prefs = getSharedPreferences(DirectQuota.PREFS, MODE_PRIVATE)
                val spent = DirectQuota.spend(
                    prefs.getString(DirectQuota.KEY_LEDGER, null),
                    System.currentTimeMillis(), cost, DirectQuota.CONTROL_CAP
                ) ?: return@withReservationLock false
                // Persist the accepted reservation before any API call. If disk write fails,
                // refuse the request instead of spending outside the device estimate.
                prefs.edit().putString(DirectQuota.KEY_LEDGER, spent.second).commit()
            }
        } catch (_: Exception) {
            false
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
        val originallyStored = stored
        val landscape = orientation != "PORTRAIT"
        // Seed every destination the user can publish to, from the
        // legacy global settings, the first time it appears. Stored
        // profiles are never overwritten by this.
        val known = customDestinations.map { it.id } +
            listOf(CustomDestinationPolicy.YOUTUBE_ID, YouTubeDualVerticalSettings.OUTPUT_ID)
        val verticalWasSaved = stored.containsKey(YouTubeDualVerticalSettings.OUTPUT_ID)
        for (id in known) {
            stored = DestinationProfileCodec.migrateLegacySession(
                stored, id, quality, fps.toIntOrNull() ?: 30, landscape
            )
        }
        if (!verticalWasSaved) stored = stored + (YouTubeDualVerticalSettings.OUTPUT_ID to YouTubeDualStreamPolicy.VERTICAL_PROFILE)
        // Never rewrite existing profiles to a release default. In particular,
        // an upgrade must not turn the user's saved 60fps into 30fps.
        val retained = DestinationProfileCodec.retainOnly(stored, known.toSet())
        if (retained != originallyStored) {
            prefs.edit().putString(DestinationProfileCodec.PREFS_KEY, DestinationProfileCodec.encode(retained)).apply()
        }
        return retained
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
        // (set from the accepted review transaction before this call). Saved profiles are
        // the fallback only.
        val selected = liveSelectedProfiles
        val dualActive = outputs.any { it.id == YouTubeDualVerticalSettings.OUTPUT_ID }
        val pairs = outputs.map { output ->
            val id = if (output.isYouTube) CustomDestinationPolicy.YOUTUBE_ID else output.id
            output.label to (selected[id] ?: dualProfileOverride(output, dualActive) ?: profiles[id] ?: DestinationProfile(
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
        val decoded: DestinationPlanCodec.Decoded,
        val requestedProfiles: Map<String, DestinationProfile> = emptyMap(),
        val iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    )

    /** Build endpoints from the frozen review route without running selection or routing again. */
    private fun resolveReviewedDestinationPlan(
        outputs: List<OutputRef>,
        directRtmpUrl: String?,
        transaction: StartupReviewTransaction
    ): LiveRouting {
        val empty = DestinationPlanCodec.Decoded(emptyList<DestinationPlanCodec.Entry>())
        fun refusal(reason: DestinationRouting.Refusal) = LiveRouting(
            DestinationRouting.Routed(emptyList(), reason), empty)
        val reviewedIds = transaction.report.selections.map { it.destinationId }
        if (outputs.isEmpty()) return refusal(DestinationRouting.Refusal.NoDestinations)
        if (outputs.map { it.id } != reviewedIds || !transaction.report.startable || !transaction.routed.isStartable) {
            return refusal(DestinationRouting.Refusal.InvalidPlan)
        }

        val urlsById = linkedMapOf<String, String>()
        for (output in outputs) {
            val url = when {
                output.isYouTube && directRtmpUrl != null -> directRtmpUrl
                output.isYouTube -> ""
                // The vertical feed never falls back to the generic manual URL.
                output.id == YouTubeDualVerticalSettings.OUTPUT_ID ->
                    YouTubeDualVerticalSettings.publishUrl(this).orEmpty()
                else -> customOutputUrl(output).orEmpty()
            }.trim()
            if (url.isBlank()) return refusal(DestinationRouting.Refusal.MissingEndpoint(output.label))
            if (url.length > DestinationPlanCodec.MAX_ENDPOINT_CHARS || !StreamUrlValidator.isValidRtmpServerUrl(url)) {
                return refusal(DestinationRouting.Refusal.InvalidEndpoint(output.label))
            }
            urlsById[output.id] = url
        }

        val planned = outputs.map { output -> PlannedEndpoint(output.label, plannedRole(output), urlsById.getValue(output.id)) }
        YouTubeDualStreamPolicy.preflight(planned)?.let { reason ->
            CrashCapture.crumb(this, "ingest preflight refused")
            return refusal(DestinationRouting.Refusal.IngestConflict(reason))
        }

        val decoded = try {
            com.jubersaleem.mobilegamingstreamer.capture.StartupSelectionPipeline.handoff(
                transaction.routed,
                urlsById = urlsById,
                labelsById = outputs.associate { it.id to it.label }
            )
        } catch (_: IllegalArgumentException) {
            return refusal(DestinationRouting.Refusal.InvalidPlan)
        }
        liveSelectedProfiles = transaction.selectedProfiles
        return LiveRouting(
            transaction.routed,
            decoded,
            transaction.requestedProfiles,
            transaction.report.iframeSeconds
        )
    }

    /**
     * Tri-state advertised capability for independent routing. Unknown safely
     * blocks a joint assignment without claiming the profile is unsupported.
     */
    private fun liveCapabilityProbe(): (DestinationProfile, Int) -> Boolean? {
        // Use the same tri-state evidence and MediaFormat interval as profile
        // selection. A failed codec enumeration or unreadable answer must not
        // become "unsupported", and routing cannot silently probe another format.
        return { profile, iframeSeconds -> CapabilityRules.advertisedProfileAnswer(
            encoderEvidence, profile, iframeSeconds
        ) }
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
        if (broadcastActive || broadcastStarting || provisioning || pendingLive || goLiveTapPending) {
            status = "Stop or cancel the stream before changing output orientation or encoder settings. Running encoders cannot change canvas size live."
            orientationSaveError = status
            return
        }
        val dualOn = YouTubeDualVerticalSettings.isEnabled(this)
        if ((id == YouTubeDualVerticalSettings.OUTPUT_ID && profile.orientation != OutputOrientation.PORTRAIT) ||
            (id == CustomDestinationPolicy.YOUTUBE_ID && dualOn && profile.orientation != OutputOrientation.LANDSCAPE)) {
            status = "Dual feeds require landscape YouTube and portrait vertical. Other quality settings remain editable."
            orientationSaveError = status
            return
        }
        val problem = DestinationProfileRules.validate(profile)
        if (problem != null) {
            status = problem
            orientationSaveError = problem
            CrashCapture.crumb(this, "destination profile refused: " + id)
            return
        }
        orientationSaveError = null
        val next = DestinationProfileCodec.put(destinationProfiles(), id, profile)
        persistDestinationProfiles(next)
        liveSelectedProfiles = emptyMap()
        authGateTick += 1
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

    /** General Video Quality controls explicitly update selected outputs, not stale defaults. */
    private fun updateSelectedVideo(qualityValue: String? = null, fpsValue: Int? = null) {
        if (broadcastActive || broadcastStarting || provisioning || pendingLive) {
            status = "Stop or cancel the stream before changing output resolution or frame rate."
            return
        }
        val ids = LiveSelectionPolicy.orderedOutputs(currentLiveSelection(), liveCustomRecords())
            .map { it.id }.toMutableSet()
        if (CustomDestinationPolicy.YOUTUBE_ID in ids && YouTubeDualVerticalSettings.read(this).enabled) {
            ids.add(YouTubeDualVerticalSettings.OUTPUT_ID)
        }
        val profiles = com.jubersaleem.mobilegamingstreamer.destinations.SelectedVideoSettings.apply(
            destinationProfiles(), ids, qualityValue, fpsValue)
        val saved = getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
            .putString(DestinationProfileCodec.PREFS_KEY, DestinationProfileCodec.encode(profiles))
            .putString(StreamingModeCodec.PREFS_KEY, StreamingModeCodec.encode(StreamingMode.CUSTOM))
            .commit()
        if (!saved) { status = "Could not save video settings. Previous settings retained."; return }
        if (startupUploadProbeState == "CHECKING") cancelStartupUploadPreflight()
        qualityValue?.let { quality = it }
        fpsValue?.let { fps = it.toString() }
        streamBitrateMbps = profileDefaultMbps(quality, fps)
        streamingMode = StreamingMode.CUSTOM
        liveSelectedProfiles = emptyMap()
        status = "Video setting saved for ${ids.size} selected output(s). Custom mode keeps exact resolution/FPS; unsupported hardware is reported, not silently lowered."
        refreshEncoderSupport()
    }

    private fun matchSelectedOutputs() {
        if (broadcastActive || broadcastStarting || provisioning || pendingLive) {
            status = "Stop or cancel the current stream before matching output profiles."
            return
        }
        if (YouTubeDualVerticalSettings.read(this).enabled) {
            status = "Turn off YouTube Dual vertical in Video Quality first; its separate portrait feed overrides matching profiles."
            return
        }
        val ids = LiveSelectionPolicy.orderedOutputs(currentLiveSelection(), liveCustomRecords()).map { it.id }
        val matched = try {
            com.jubersaleem.mobilegamingstreamer.destinations.SameOutputProfiles.matchSelected(ids, destinationProfiles())
        } catch (error: IllegalArgumentException) {
            status = error.message ?: "Select at least two destinations first."
            return
        }
        // Profiles and mode form one change: Custom retains the exact matched values.
        val saved = runCatching {
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(DestinationProfileCodec.PREFS_KEY, DestinationProfileCodec.encode(matched))
                .putString(StreamingModeCodec.PREFS_KEY, StreamingModeCodec.encode(StreamingMode.CUSTOM))
                .commit()
        }.getOrDefault(false)
        if (!saved) { status = "Could not save matching output profiles. Try again."; return }
        if (startupUploadProbeState == "CHECKING") cancelStartupUploadPreflight()
        streamingMode = StreamingMode.CUSTOM
        liveSelectedProfiles = emptyMap()
        authGateTick += 1
        status = "Same output saved for ${ids.size} selected platforms: ${matched.getValue(ids.first()).label()}. Custom mode keeps these exact values; platform acceptance is checked at connection."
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
        if (YouTubeDualVerticalSettings.isEnabled(this)) {
            out[YouTubeDualVerticalSettings.OUTPUT_ID] = profiles[YouTubeDualVerticalSettings.OUTPUT_ID] ?: YouTubeDualStreamPolicy.VERTICAL_PROFILE
        }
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
    /** Resolve once for review; the handoff consumes this frozen report rather than selecting again. */
    private fun selectStartupProfiles(
        requests: List<StreamRequest>,
        conditions: StartupPreflightConditions = startupConditions()
    ): com.jubersaleem.mobilegamingstreamer.capture.StreamingSelectionReport {
        val now = System.currentTimeMillis()
        val sessionSettings = currentStartupSessionSettings()
        // This is the production review resolver. The asynchronous handoff uses
        // its frozen report and route, not a fresh selector result. At preflight,
        // runtime evidence is intentionally absent; only honest codec evidence qualifies.
        return com.jubersaleem.mobilegamingstreamer.capture.StartupSelectionPipeline.select(
            requests = requests,
            mode = streamingMode,
            evidence = encoderEvidence,
            conditions = conditions,
            records = com.jubersaleem.mobilegamingstreamer.capture.AdaptiveWorkloadStore.records(this, now),
            nowWallMs = now,
            keyFor = { selections ->
                val profiles = selections.mapNotNull { row -> row.selected?.let { row.destinationId to it } }.toMap()
                if (profiles.size != selections.size) null else
                    com.jubersaleem.mobilegamingstreamer.capture.AdaptiveWorkloadStore.key(
                        this, profiles, sessionSettings, reviewed = false)
            },
            iframeSeconds = sessionSettings.iframeSeconds
        )
    }

    /** Network validation is distinct from the bounded Smart Auto upload sample. */
    private fun startupNetworkNote(network: StartupNetworkSnapshot): String {
        val capacityNote = if (streamingMode == StreamingMode.AUTO) {
            StartupUploadCapacityPolicy.describe(
                startupUploadEvidence,
                network.uploadIdentity,
                network.generation,
                android.os.SystemClock.elapsedRealtime(),
                checking = startupUploadProbeState == "CHECKING",
                activeNetworkMetered = network.metered,
                activeNetworkTransport = network.transport
            )
        } else {
            "Upload sample is Smart Auto only and is not used in ${streamingMode.label}."
        }
        return StartupNetworkEvidence.describe(network.state, network.transport, network.metered) + "\n" + capacityNote
    }

    /** Read every input once so selection and the review transaction share one snapshot. */
    private fun readStartupReviewEnvironment(captureFingerprints: Boolean): StartupReviewEnvironment {
        val liveSelection = currentLiveSelection()
        val outputRefs = planOutputs(liveSelection)
        val profiles = destinationProfiles()
        val dualActive = outputRefs.any { it.id == YouTubeDualVerticalSettings.OUTPUT_ID }
        val requests = outputRefs.map { output ->
            StreamRequest(output.id, output.label,
                dualProfileOverride(output, dualActive) ?: profiles[output.id] ?: DestinationProfile())
        }
        val sceneIdentities = linkedMapOf<String, StartupSceneReviewIdentity>()
        val inputOutputs = outputRefs.zip(requests).map { (output, request) ->
            val saved = profiles[output.id] ?: request.profile
            val scene = runCatching {
                com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.assigned(this, request.profile.sceneId)
            }.getOrNull()
            sceneIdentities[output.id] = StartupSceneReviewIdentity(
                name = scene?.name ?: "Missing scene",
                displayRevision = scene?.hashCode()?.toUInt()?.toString(16).orEmpty()
            )
            StartupReviewOutputInput(
                id = output.id,
                label = output.label,
                saved = saved,
                requested = request.profile,
                sceneFingerprint = if (captureFingerprints) {
                    StartupReviewTransactionPolicy.sceneFingerprint(scene?.toString() ?: "<missing-scene>")
                } else ""
            )
        }
        val network = startupNetworkSnapshot()
        val conditions = startupConditions(network)
        val endpointFingerprints = if (captureFingerprints) outputRefs.associate { output ->
            val endpointIdentity = if (output.isYouTube) {
                "DIRECT_YOUTUBE_ENDPOINT_PENDING"
            } else {
                runCatching { customOutputUrl(output)?.trim()?.takeIf { it.isNotEmpty() } }
                    .getOrNull() ?: "MISSING_ENDPOINT"
            }
            output.id to StartupReviewTransactionPolicy.endpointFingerprint(output.id, endpointIdentity)
        } else emptyMap()
        val uploadEvidence = startupUploadEvidence
        val inputs = StartupReviewInputs(
            outputs = inputOutputs,
            streamingMode = streamingMode.name,
            sessionSettings = currentStartupSessionSettings(),
            broadcastMetadata = broadcastMetadata,
            directTitle = if (liveSelection.youtube) directTitle.ifBlank { "Mobile Gaming Streamer" } else "",
            directPrivacy = if (liveSelection.youtube) directPrivacy else "",
            endpointFingerprints = endpointFingerprints,
            preflightConditions = conditions,
            encoderEvidenceGeneration = encoderEvidenceGeneration,
            uploadEvidenceState = startupUploadProbeState + ":" + (uploadEvidence?.state?.name ?: "NONE"),
            uploadEvidenceRateBps = uploadEvidence?.lowerSampleBps,
            uploadEvidenceNetworkIdentity = uploadEvidence?.networkIdentity,
            uploadEvidenceNetworkGeneration = uploadEvidence?.networkGeneration,
            uploadEvidenceMeasuredAtElapsedMs = uploadEvidence?.measuredAtElapsedMs,
            uploadEvidenceBytesSent = uploadEvidence?.bytesSent ?: 0,
            uploadEvidenceSampleCount = uploadEvidence?.sampleCount ?: 0,
            currentNetworkIdentity = network.identity,
            currentNetworkGeneration = network.generation,
            currentNetworkState = network.fingerprintState()
        )
        return StartupReviewEnvironment(
            outputRefs = outputRefs.toList(),
            requests = requests.toList(),
            savedProfiles = inputOutputs.associate { it.id to it.saved },
            sceneIdentities = sceneIdentities.toMap(),
            dualActive = dualActive,
            conditions = conditions,
            network = network,
            inputs = inputs
        )
    }

    private fun guideReviewFor(
        environment: StartupReviewEnvironment,
        report: com.jubersaleem.mobilegamingstreamer.capture.StreamingSelectionReport,
        routed: DestinationRouting.Routed
    ): StartupGuideReview {
        val uploadChecking = streamingMode == StreamingMode.AUTO && startupUploadProbeState == "CHECKING"
        val preflightWait = when {
            encoderProbeInFlight && uploadChecking ->
                "Checking encoder capability and a bounded upload sample on the validated default network. Review remains unavailable until both checks finish."
            encoderProbeInFlight -> "Checking the device's advertised encoder capability. Review remains unavailable until the check finishes."
            uploadChecking -> "Checking the validated default upload path. Review remains unavailable until the check finishes."
            else -> null
        }
        val sceneProblem = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.assignmentProblem(
            this, environment.requests.map { it.label to it.profile })
        return StartupGuideReview(
            outputs = report.selections.map { selection ->
                val route = routed.bound.firstOrNull { it.destinationId == selection.destinationId }?.route
                val scene = environment.sceneIdentities[selection.destinationId]
                StartupGuideOutput(
                    id = selection.destinationId,
                    label = selection.label,
                    saved = environment.savedProfiles[selection.destinationId] ?: selection.requested,
                    requested = selection.requested,
                    selection = selection,
                    route = when (route) {
                        DestinationRouting.Route.SHARED_ENCODER -> "shared encoder"
                        DestinationRouting.Route.INDEPENDENT_PIPELINE -> "independent encoder"
                        else -> "not startable"
                    },
                    geometryLocked = environment.dualActive &&
                        (selection.destinationId == YouTubeDualVerticalSettings.OUTPUT_ID ||
                            selection.destinationId == CustomDestinationPolicy.YOUTUBE_ID),
                    sceneName = scene?.name ?: "Missing scene",
                    sceneFingerprint = scene?.displayRevision.orEmpty()
                )
            },
            blockReason = preflightWait ?: report.refusal()?.let { (label, reason) -> "$label: $reason" }
                ?: routed.refusal?.describe() ?: sceneProblem,
            sceneBlockReason = sceneProblem,
            concurrencyNote = report.concurrencyReason,
            resourceNote = report.resourceEstimate?.summary(),
            networkNote = startupNetworkNote(environment.network)
        )
    }

    private fun routeStartupReview(
        report: com.jubersaleem.mobilegamingstreamer.capture.StreamingSelectionReport
    ): DestinationRouting.Routed {
        val requested = report.selections.mapNotNull { selection -> selection.selected?.let {
            DestinationRouting.Requested(selection.destinationId, selection.label, it, endpointConfigured = true)
        } }
        return com.jubersaleem.mobilegamingstreamer.capture.StartupSelectionPipeline.routeWithFormatProbe(
            report, requested, liveCapabilityProbe())
    }

    private fun buildStartupReviewTransaction(): PreparedStartupReview {
        val environment = readStartupReviewEnvironment(captureFingerprints = true)
        val report = selectStartupProfiles(environment.requests, environment.conditions)
        val routed = routeStartupReview(report)
        val guideReview = guideReviewFor(environment, report, routed)
        val transaction = StartupReviewTransactionPolicy.create(
            environment.inputs, report, routed, android.os.SystemClock.elapsedRealtime())
        return PreparedStartupReview(environment.outputRefs, guideReview, transaction)
    }

    private fun currentStartupReviewInputs(): StartupReviewInputs =
        readStartupReviewEnvironment(captureFingerprints = true).inputs

    private fun startupReviewPlan(): StartupGuideReview {
        val environment = readStartupReviewEnvironment(captureFingerprints = false)
        val report = selectStartupProfiles(environment.requests, environment.conditions)
        val routed = routeStartupReview(report)
        return guideReviewFor(environment, report, routed)
    }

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
        if (provisioning || pendingLive || (broadcastStarting && !broadcastActive)) {
            status = "Cancel startup before changing selected platforms."
            return
        }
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
        if (provisioning || pendingLive || (broadcastStarting && !broadcastActive)) {
            status = "Cancel startup before changing selected platforms."
            return
        }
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
        val vertical = YouTubeDualVerticalSettings.read(this)
        if (vertical.enabled) {
            if (!selection.youtube) return "Select YouTube Direct or turn off the optional vertical feed."
            if (!vertical.keySaved) return "YouTube vertical: save the second stream key in the startup guide."
            if (!com.jubersaleem.mobilegamingstreamer.destinations.YouTubeIngest.isYouTube(com.jubersaleem.mobilegamingstreamer.destinations.YouTubeIngest.classify(vertical.serverUrl)))
                return "YouTube vertical: save the Stream URL supplied by Studio."
        }
        return LiveSelectionPolicy.blockReason(
            selection = selection,
            customs = liveCustomRecords(),
            hasKey = { hasCustomKey(it) },
            youTubeLinked = isYouTubeLinked(),
            youTubeChannelMissing = isYouTubeChannelMissing()
        )
    }

    private fun buildSceneStatusLine(): String {
        val active = scenes.firstOrNull { it.id == activeSceneId }
        if (active == null) return "No active scene"
        return if (broadcastActive) "Active · on air" else "Active · standby"
    }

    /** Stream tab: one row per destination (YouTube plus each RTMP record). */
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
                    providerIdentity = RtmpProviderResolver.forDestination(CustomDestinationPolicy.YOUTUBE_ID, null),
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
        // record. No placeholder row: the Stream tab offers ADD when none exist.
        val records = liveCustomRecords()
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
                    providerIdentity = RtmpProviderResolver.forDestination(custom.id, custom.serverUrl),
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
        val conditions = startupConditions()
        val iframeSeconds = currentStartupSessionSettings().iframeSeconds
        val activeOut = out.filter { it.enabled && it.selectable }
        val activeSelectionsById = if (activeOut.isNotEmpty()) {
            val requests = activeOut.map {
                StreamRequest(
                    destinationId = it.id,
                    label = it.name,
                    profile = it.profile
                )
            }
            val report = selectStartupProfiles(requests)
            report.selections.associateBy { it.destinationId }
        } else emptyMap()
        return out.map { dest ->
            val selection = activeSelectionsById[dest.id] ?: StreamingProfileSelector.selectOne(
                destinationId = dest.id,
                label = dest.name,
                requested = dest.profile,
                mode = streamingMode,
                evidence = encoderEvidence,
                conditions = conditions,
                iframeSeconds = iframeSeconds
            )
            dest.copy(selection = selection)
        }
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
        if (mode != StreamingMode.AUTO && startupUploadProbeState == "CHECKING") cancelStartupUploadPreflight()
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
        if (provisioning || pendingLive || (broadcastStarting && !broadcastActive)) {
            status = "Cancel startup before changing selected platforms."
            return
        }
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
        val nextCustoms = CustomDestinationPolicy.upsert(customDestinations, entry)
        val nextSelection = liveSelection.copy(customIds = (liveSelection.customIds + id).distinct())
        val legacy = LiveSelectionPolicy.toLegacy(nextSelection)
        val saved = runCatching {
            getSharedPreferences(StreamDestinationPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(CustomDestinationCodec.PREFS_KEY, CustomDestinationCodec.encode(nextCustoms))
                .putString(LiveSelectionCodec.PREFS_KEY, LiveSelectionCodec.encode(nextSelection))
                .putString(StreamDestinationPolicy.KEY_SELECTED, legacy.name)
                .commit()
        }.getOrDefault(false)
        if (!saved) {
            runCatching { StreamKeyVault.clearSecret(this, customKeySlot(id)) }
            status = "Could not save destination settings. It was not selected. Try again."
            return
        }
        customDestinations = nextCustoms
        liveSelection = nextSelection
        destination = legacy
        status = "${entry.displayName()} saved and selected for the next GO LIVE. No connection has been tested yet."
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

    /** Keep dual feed geometry while respecting saved quality, fps and bitrate. */
    private fun dualProfileOverride(output: OutputRef, dualActive: Boolean): DestinationProfile? =
        when {
            output.id == YouTubeDualVerticalSettings.OUTPUT_ID ->
                (destinationProfiles()[output.id] ?: YouTubeDualStreamPolicy.VERTICAL_PROFILE)
                    .copy(orientation = OutputOrientation.PORTRAIT, scaling = ScalingMode.FIT)
            output.isYouTube && dualActive ->
                (destinationProfiles()[output.id] ?: YouTubeDualStreamPolicy.HORIZONTAL_PROFILE)
                    .copy(orientation = OutputOrientation.LANDSCAPE)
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
            return StreamUrlValidator.publishUrl(server, key)
        }
        val key = readCustomKey(output.id)?.trim().orEmpty()
        if (key.isEmpty()) return null
        return StreamUrlValidator.publishUrl(output.serverUrl, key)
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
        if ((broadcastActive || broadcastStarting) && displayedControlAttempt != null) {
            try {
                startService(
                    Intent(this, RtmpBroadcastService::class.java)
                        .setAction(RtmpBroadcastService.ACTION_SET_VISUAL_QUALITY)
                        .putExtra(StartupPipeline.EXTRA_ATTEMPT, displayedControlAttempt)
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

    companion object {
        /** Floating HUD action: ask Android for fresh screen-capture consent for the live broadcast. */
        const val EXTRA_AUTO_RECONNECT_CAPTURE = "auto_reconnect_capture"
    }

    /** Opens the page the floating card asked for (see FloatingControlService.EXTRA_OPEN_PAGE). */
    private fun applyRequestedPage(launchIntent: Intent?) {
        val requested = launchIntent?.getStringExtra(FloatingControlService.EXTRA_OPEN_PAGE) ?: return
        if (requested in knownStudioPages) {
            page = requested
            persistNav()
        }
        if (launchIntent?.getBooleanExtra(EXTRA_AUTO_RECONNECT_CAPTURE, false) == true) {
            window.decorView.post { reconnectCapture() }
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

    private fun updateScene(id: String, transform: (StreamScene) -> StreamScene) {
        scenes = scenes.map { if (it.id == id) transform(it).normalizedZ() else it }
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
        val attempt = displayedControlAttempt
        if (attempt.isNullOrBlank()) { sceneError = "Session unavailable; wait for the service status."; return }
        RtmpBroadcastService.requestSceneUpdate(this, sendable, sceneTransition.encode(), attempt)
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
        if (capturePermissionInFlight) return
        if (pendingLive && !ensureAcceptedStartupReviewCurrent()) return
        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            captureRequestDeferred = true
            status = "Return to the app to choose what to share in Android's screen-capture picker."
            return
        }
        captureRequestDeferred = false
        try {
            // Android requires this for game playback capture too.
            if ((pendingLive || pendingReauth) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                launchedAudioPermission = checkNotNull(currentPickerTicket()) { "Audio permission flow identity unavailable" }
                capturePermissionInFlight = true
                showStartupStage("AUDIO_PERMISSION", "Allow Android audio permission to continue. Game playback capture also requires it.")
                status = "Allow audio permission to continue, then choose what to share."
                microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            launchProjectionConsent()
        } catch (_: Exception) {
            capturePermissionInFlight = false
            launchedPicker = null
            launchedAudioPermission = null
            captureTestRequested = false
            if (pendingReauth) {
                val attempt = pendingReauthAttempt
                pendingReauth = false; pendingReauthAttempt = null
                status = CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE
                if (attempt != null) RtmpBroadcastService.notifyCaptureReauthDeniedForAttempt(this, attempt)
            } else {
                startupGate.cancel()
                pendingLive = false
                broadcastStarting = false
                provisioned = null
                status = "Could not open Android screen sharing. Return to this app and tap GO LIVE again."
                showStartupStage("ERROR", status)
                applyDirectPhase(com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Outcome(
                    com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.PHASE_FAILED,
                    status, com.jubersaleem.mobilegamingstreamer.direct.GoLivePhasePolicy.Stage.CONSENT))
            }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (captureRequestDeferred && (pendingLive || pendingReauth || captureTestRequested)) {
            window.decorView.post { if (!isFinishing && !isDestroyed && captureRequestDeferred) requestProjection() }
        }
    }

    private fun reconnectCapture() {
        if (!broadcastActive || pendingReauth) return
        val attempt = displayedControlAttempt
        if (attempt.isNullOrBlank()) {
            status = "Capture session identity unavailable; wait for the service status"
            return
        }
        pendingReauthAttempt = attempt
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

    /** Refresh both selection and editor labels from the same background query.
     * Newer requests supersede late results; a failed read becomes UNKNOWN.
     * The evidence read goes through the bounded per-session capability cache so
     * startup qualification stays fast and the platform codec-list reader never
     * runs per frame; it is refreshed after real encoder-init records land. */
    private fun refreshEncoderSupport() {
        val portrait = orientation == "PORTRAIT"
        val ticket = ++encoderProbeGeneration
        encoderProbeInFlight = true
        Thread({
            val evidence = capabilityCache.evidence(portrait, forceRefresh = true)
            val states = try { EncoderCapabilityProbe.probeStates(portrait, evidence) }
                catch (_: Exception) { VideoCapabilityGate.unknownStates() }
            try {
                runOnUiThread {
                    if (ticket == encoderProbeGeneration && !isFinishing && !isDestroyed) {
                        encoderEvidence = evidence
                        profileStates = states
                        profileSupport = states.mapValues { it.value != CapabilityState.UNSUPPORTED }
                        encoderProbeInFlight = false
                        encoderEvidenceGeneration += 1L
                    }
                }
            } catch (_: Exception) { }
        }, "MGS-EncoderProbe").apply { isDaemon = true; start() }
    }

    private fun launchProjectionConsent() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // P0-C: both capture modes stay available — the Android picker
        // owns the choice (see capture/CaptureConsent.kt). The app never
        // restricts the scope and never reads back which scope was picked.
        status = "Choose Share One App or Share Entire Screen in the Android picker, then confirm"
        val ticket = checkNotNull(currentPickerTicket()) { "Capture picker flow identity unavailable" }
        launchedPicker = ticket
        capturePermissionInFlight = true
        if (pendingLive) showStartupStage("CAPTURE_PERMISSION", "In Android: choose One app or Entire screen, then confirm sharing. Returning without confirmation cannot start a stream.")
        projectionPermission.launch(CaptureConsent.consentIntent(manager))
    }
}
