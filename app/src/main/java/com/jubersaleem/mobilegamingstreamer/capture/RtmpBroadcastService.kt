package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.os.IBinder
import android.app.Service
import android.util.DisplayMetrics
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjection
import android.media.MediaRecorder
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.util.Log
import android.view.WindowManager
import com.jubersaleem.mobilegamingstreamer.AudioRouteLabels
import com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages
import com.jubersaleem.mobilegamingstreamer.MainActivity
import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatSessionMode
import com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture
import com.jubersaleem.mobilegamingstreamer.chat.SilentAuth
import com.jubersaleem.mobilegamingstreamer.chat.UrlConnectionTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualStreamPolicy
import com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings
import com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlanCodec
import com.jubersaleem.mobilegamingstreamer.direct.DirectErrors
import com.jubersaleem.mobilegamingstreamer.direct.DirectExternalEndPolicy
import com.jubersaleem.mobilegamingstreamer.direct.DirectQuota
import com.jubersaleem.mobilegamingstreamer.direct.DirectStats
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeDirectApi
import com.jubersaleem.mobilegamingstreamer.direct.YouTubeSessionTelemetry
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import com.jubersaleem.mobilegamingstreamer.scene.SceneLiveWidgets
import com.pedro.common.ConnectChecker
import com.pedro.encoder.utils.CodecUtil
import com.pedro.encoder.input.sources.audio.AudioSource
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.jubersaleem.mobilegamingstreamer.capture.VideoSourceFallbackPolicy
import com.jubersaleem.mobilegamingstreamer.capture.FpsStepDownCandidateDerivation
import com.jubersaleem.mobilegamingstreamer.scene.SceneConfigCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderResolver
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules
import com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
import com.jubersaleem.mobilegamingstreamer.scene.SceneSource
import com.jubersaleem.mobilegamingstreamer.scene.SceneSwitchPlanner
import com.jubersaleem.mobilegamingstreamer.scene.SceneTransitions
import com.jubersaleem.mobilegamingstreamer.scene.SwitchAction
import com.jubersaleem.mobilegamingstreamer.scene.WidgetMetricsBus
import com.jubersaleem.mobilegamingstreamer.scene.SwitchCurrent

import com.pedro.encoder.input.sources.video.VideoSource

/** RTMP broadcast service with microphone audio and screen video. */
class RtmpBroadcastService : Service() {
    private var display: MultiRtmpStream? = null
    /** Single Enhanced SDR filter (GL program dies with the display — never reused across sessions). */
    private var visualFilter: EnhancedSdrFilterRender? = null
    private var visualFilterInstalled = false
    private var activeVideoSource: VideoSource? = null
    private var sessionStartElapsedMs = 0L
    @Volatile private var activeAudioSource: AudioSource? = null
    private val sharedAudioEvidence = SharedAudioEvidence<AudioSource>()
    // Main-thread observer of an input being prepared on a worker. Mute
    // controls target both old and pending input until ownership changes.
    private var pendingDualAudioSource: AudioSource? = null
    private var activeMicSource: Int = AudioRouteLabels.SOURCE_NONE
    private var activeHeadset: Boolean = false
    private var activeProjection: MediaProjection? = null
    private var activeProjectionCallback: MediaProjection.Callback? = null
    // P0-C capture/broadcast split. The capture phase (service-owned,
    // policy-decided); the retained broadcast session token (reauth must
    // NOT begin a new session — RTMP identity survives recovery); the
    // retained source-build inputs for reconstruction and the reauth
    // bound (retreats the phase, never stops the broadcast).
    private var captureState = CaptureSessionState()
    /** Bounded internal source label for the last capture interruption, never an OS reason code. */
    private var lastCaptureInterruptionSource: String? = null
    private var activeSessionToken = -1L
    private var activeAudioMode = AUDIO_MODE_BALANCED
    private var lastSceneConfig: String? = null
    private var lastSceneText: String? = null
    private var lastSceneText2: String? = null
    private var pendingDualDetach: java.util.concurrent.CompletableFuture<Boolean>? = null
    private var dualAttachSequence = 0L
    private var sharedAttachSequence = 0L
    private val reauthTimeout = Runnable {
        if ((display != null || activeDualEngine != null) && captureState.phase == CapturePhase.RECOVERING) {
            captureState = CaptureSessionPolicy.onReauthFailed(captureState)
            activeDualEngine?.let { pendingDualDetach = it.suspendCapture() }
            releaseProjection()
            stopInterruptedSharedSource()
            recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "no frame signal within the reauth bound")
            update(CaptureSessionPolicy.CAPTURE_REAUTH_FAILED_MESSAGE)
        }
    }
    private var streamingConfirmed = false
    private var lastBitrate = 0L
    private var lastPositiveBitrateAt = 0L
    private var lastPositiveFpsAt = 0L
    private val recentEncoderFps = RecentEncoderFps()
    // A prepared shared profile is configuration, not codec-format verification.
    private var reportedPreparedQuality = ""
    private var stopping = false
    private val healthMonitor = StreamHealthMonitor()
    /** Video-only stall evidence (DeliveryStats.lastVideoMs + generation), never bytes/bitrate. */
    private val primaryVideoStall = VideoStallDetector()
    private var primaryLastVideoAtElapsedMs = 0L
    private val secondaryVideoStall = VideoStallDetector()
    private var secondaryLastVideoAtElapsedMs = 0L
    @Volatile private var lastVideoStallKind = VideoStallDetector.Kind.UNKNOWN
    private var lastPrimaryVideoStallVerdict: VideoStallDetector.Verdict =
        VideoStallDetector.Verdict(false, false, VideoStallDetector.Kind.UNKNOWN)
    // N4 dual output: the secondary owns its retry budget, recovery
    // driver, health monitor, and confirmation flag. The primary
    // keeps every historical behavior; the aggregate (either live)
    // is the session truth. Per-output confirmation feeds
    // [streamingConfirmed] through [recomputeAggregate]; single-output
    // sessions never touch the secondary half, so their behavior is
    // byte-identical.
    private var secondaryStreamUrl: String? = null
    /**
     * Phase 3: non-null only while THIS engine owns the capture session.
     * `display` (RootEncoder) is null for the whole of such a session, so
     * the two capture owners are structurally exclusive.
     */
    private var activeDualEngine: DualOutputEngine? = null
    private var pendingDualRelease: java.util.concurrent.CompletableFuture<Unit>? = null
    private var pendingSharedRelease: java.util.concurrent.CompletableFuture<Unit>? = null
    private var cleanupGraceStartedAtMs = 0L
    private val stuckCleanupRestart = Runnable {
        val elapsed = android.os.SystemClock.elapsedRealtime() - cleanupGraceStartedAtMs
        val holder = CaptureOwnership.gate.holder()
        val activeSession = display != null || activeDualEngine != null || broadcastCaptureTicket != null
        if (StuckCleanupRecoveryPolicy.shouldRestartProcess(
                elapsed,
                captureHeldAfterRelease = holder != null,
                sessionActive = activeSession
            )
        ) {
            recordDiagnostic(DiagnosticEventId.STREAM_STOPPED,
                "hung native cleanup exceeded ${StuckCleanupRecoveryPolicy.CLEANUP_GRACE_MS}ms; " +
                    "restarting app process to reclaim capture")
            Log.e(TAG, "Hung native cleanup; restarting process to release capture claim")
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
    private var diagnosticSelectedProfiles = emptyList<com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile>()
    /** Persistent per-destination write-failure counters, owned by this service session. */
    private val diagnosticFailureLedger = com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence
        .DestinationFailureLedger(
            com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS)
    /** Stable diagnostics slot (1..MAX_DESTINATIONS) paired with the transport owner's 0-based slot. */
    private data class DiagnosticDestination(
        val status: OutputAggregate.OutputStatus,
        val destinationSlot: Int,
        val transportSlot: Int
    )
    private var diagnosticRequests = emptyList<RequestedMediaEvidence.Entry>()
    private var sharedCaptureProfile = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
        scaling = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FILL)

    /**
     * This session's claim on the screen capture (Directive Priority 3). Held
     * for the whole session, including a revoked projection awaiting
     * reauthorization, so no other capture can run beside it. Released only
     * when the session ends (stopBroadcast, onDestroy).
     */
    private var broadcastCaptureTicket: Long? = null
    private var primaryLabel = "Stream"
    private var secondaryLabel = "Stream 2"
    private var primaryProviderIdentity = RtmpProviderIdentity.GENERIC_RTMP
    private var secondaryProviderIdentity = RtmpProviderIdentity.GENERIC_RTMP
    private var primaryConfirmed = false
    private var secondaryConfirmed = false
    private var primaryFailed = false
    private var primaryFailureDetail = ""
    private var secondaryFailed = false
    private var secondaryFailureDetail = ""
    private var secondaryBitrate = 0L
    private var secondaryLastPositiveBitrateAt = 0L
    private var secondaryDetail = ""
    private var secondaryStartupDeadlineMs = 0L
    private var secondaryRecoveredAwaitingVideo = false
    private var secondarySessionToken = -1L
    private val secondaryHealthMonitor = StreamHealthMonitor()
    // Part E outputs #3+: live slots (order = engine index) plus the
    // per-slot retry runnables the handler owns. Empty in single/dual
    // sessions, where every line below reduces to history.
    private val extraSlots = mutableListOf<ExtraOutputSlot>()
    private val extraRunnables = mutableMapOf<Int, Runnable>()
    private var pendingExtraUrls: List<String> = emptyList()
    private var pendingExtraLabels: List<String> = emptyList()
    // P2 STOP-before-START latch: a session-less STOP arms a bounded
    // veto that a racing START consumes instead of launching.
    private val stopLatch = StopPendingLatch()
    // P3: the silent-compositor fallback runs at most once per session.
    private var sceneNoFrameFallbackDone = false
    // First-confirmed overlay restore fires once per session, on
    // whichever output confirms first (primary/secondary/extra).
    private var overlayRestoredOnConfirm = false
    // N6 sustainable-throughput governor: requested = the user's
    // ceiling, applied = the encoder truth, measured = socket-
    // accepted throughput (see SustainableAbrPolicy for the rules).
    private var abrEnabled = true
    private var manualWorkload = true
    private var requestedBitrateBps = 0
    // Last submitted target is retained internally to permit a safety-gated
    // manual resubmission; it is not reported as current after a failed setter.
    private var appliedBitrateBps = 0
    private fun reportedBitrateTargetBps(): Int =
        if (ThermalWorkloadMonitor.asi.isBitrateTargetUncertain("shared")) 0 else appliedBitrateBps
    private var abrLastProof = ""
    private var abrLastProofMs = 0L
    // N3/N6 YouTube Direct control plane: best-effort live/complete
    // transitions plus the low-quota stats poll, all on ONE worker
    // thread; a control-plane failure warns but never stops the
    // RTMP session it observes.
    private var directBroadcastId: String? = null
    private var directVideoId: String? = null
    private var liveTransitionFired = false
    private val connectedYouTubeFeeds = mutableSetOf<String>()
    private var directWorker: Thread? = null
    @Volatile private var directWorkerStop = false
    // Stats owns a separate cancellable transport: stopping it must not cancel
    // the chat provider or an unrelated output/control-plane request.
    private val directStatsTransport = UrlConnectionTransport()
    private val directStatsRequestInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    // ---- YouTube session telemetry (quota-optimization task) ----
    /** Session ledger of app-observed Direct attempts using published unit estimates. */
    @Volatile private var ytLedger = YouTubeSessionTelemetry.SessionLedger()
    /** Local reservations owned by this RTMP session; old workers retain the prior counter. */
    @Volatile private var directSessionUnits = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Device-reported DAILY estimate: chat provider ledger + Direct
     * control-plane + viewer-stats ledgers (all persisted per PACIFIC
     * midnight — Google's reset boundary) + Studio-discovery units.
     * Displayed as "today ≈ N units" — an ESTIMATE from MGS's own
     * ledgers, NEVER a Cloud Console measurement.
     */
    private fun ytDailyEstimateUnits(): Int {
        val now = System.currentTimeMillis()
        val chatEncoded = try {
            getSharedPreferences(
                com.jubersaleem.mobilegamingstreamer.chat.PrefsChatQuotaStore.PREFS, MODE_PRIVATE
            ).getString(
                com.jubersaleem.mobilegamingstreamer.chat.PrefsChatQuotaStore.KEY_LEDGER, null
            )
        } catch (_: Exception) {
            null
        }
        val direct = try {
            getSharedPreferences(DirectQuota.PREFS, MODE_PRIVATE)
        } catch (_: Exception) {
            null
        }
        val directEncoded = direct?.getString(DirectQuota.KEY_LEDGER, null)
        val statsEncoded = direct?.getString(DirectQuota.KEY_STATS_LEDGER, null)
        val discovery = ytLedger.stat("liveBroadcasts.list")?.units ?: 0
        return YouTubeSessionTelemetry.combinedDailyUnits(
            chatEncoded, directEncoded, now, discovery, statsEncoded
        )
    }

    /** User-selectable stats cadence (normal 5 min / saver 10 min / manual). */
    @Volatile private var ytStatsMode = YouTubeSessionTelemetry.StatsMode.NORMAL
    /** 403 quotaExceeded latch: slow bounded retry, cached values kept. */
    @Volatile private var ytQuotaExhausted = false
    /** Manual stats refresh (MANUAL mode / REFRESH button). */
    @Volatile private var ytManualPollPending = false
    private var directStatsConcurrent: Long? = null
    private var directStatsTotal: Long? = null
    private var directStatsLikes: Long? = null
    private var directStatsAtMs = 0L
    /**
     * YouTube's authoritative `actualStartTime` for this broadcast.
     * The dashboard's duration is measured from HERE, never from the
     * local encoder start — the encoder can run while the broadcast is
     * still `ready`, and a local timer would then claim live minutes
     * that never happened on YouTube.
     */
    private var directLiveStartMs = 0L
    // Written from the LIVE verifier and stats workers, read on the main thread.
    @Volatile private var directPhase: String = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
    private var directPhaseDetail: String = ""
    @Volatile private var directLiveConfirmed: Boolean = false
    @Volatile private var directLiveVerifyWorker: Thread? = null
    @Volatile private var directLiveVerifyStop = false
    @Volatile private var directExternalCompletionHandled = false
    // N6 independent mic mute (ProcessedMix leg only — GAME mode has
    // no mic in the mix, so the toggle no-ops there, honestly).
    private var micMuted = false
    // N6 notification truth: wall-clock session start (chronometer,
    // preserved across reconnects) + the last published line (so
    // output-only events can refresh without flapping the text).
    private var sessionWallStartMs = 0L
    private var currentMessage = ""
    private var currentActive = false
    // M3/M6: live profile for on-the-fly bitrate clamps + the latest
    // surface-recovery recommendation (recomputed on the health tick).
    private var activeProfileQuality = "1080p"
    /** Phase 08: shared profile minted at the classic preflight, reused by live joins. */
    private var classicPlannedProfile: com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile? = null
    /** Phase 08: honest shared-encoder measurement window (one codec callback = one sample). */
    private var sharedMeasuredWindowMs = 0L
    private var sharedMeasuredSampledAtMs = 0L
    private var sharedPrevSampledAtMs = 0L
    /** Phase 08: per-session join reservation registry (identity-fenced). */
    private var joinRegistry: com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry? = null
    /** Session-fenced quality-step gate; reset at each session start. */
    private var qualityStepGate: com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate? = null
    private var activeProfileFps = 30
    // T04: the forced-render cadence currently applied to the GL interface.
    // Tracked so the heartbeat can align it with the governor-admitted encoded
    // cap without redundant calls. 0 = not yet applied this session.
    private var appliedForceRenderFps = 0
    private var lastSurfaceHint = false
    private var lastWatchdogDiagnosisId: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val startupTimeout: Runnable = Runnable {
        // A connected stream cannot demonstrate video while capture is awaiting
        // consent or a fresh frame. Do not spend the primary's startup bound
        // during that interruption; a fresh bound starts on real acquisition.
        if (display != null && !CaptureSessionPolicy.isVideoFlowing(captureState.phase)) {
            handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
            return@Runnable
        }
        // N4: the startup bound is primary-scoped (single-output
        // identical: primaryConfirmed == streamingConfirmed there).
        // In multi-output mode a dead primary fails over, never stops.
        if (display != null && recoveryDriver.isStartupBoundActive(primaryConfirmed)) {
            // P3: a started-but-silent compositor falls back to the
            // direct source (once) instead of wedging on starting.
            if (maybeFallbackSilentSceneSource()) return@Runnable
            if (anyOutputKeepsSession()) {
                failPrimaryOutput(BroadcastStatusMessages.STARTUP_TIMEOUT_STOP)
                // A connected-but-silent socket can still be alive at this bound.
                try { display?.stopPrimaryStream() } catch (_: Exception) { }
            } else {
                stopBroadcast(BroadcastStatusMessages.STARTUP_TIMEOUT_STOP)
            }
        }
    }

    /**
     * P3 silent-compositor fallback: with a scene source attached,
     * no confirmed output anywhere, no fallback attempted yet and no
     * stop in flight, swap live to the direct source and re-arm the
     * startup bound once. Returns true when it acted.
     */
    private fun maybeFallbackSilentSceneSource(): Boolean {
        val stream = display ?: return false
        if (!SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = activeVideoSource is SceneSource,
                anyOutputConfirmed = streamingConfirmed,
                fallbackAlreadyDone = sceneNoFrameFallbackDone,
                stopping = stopping,
                hasDisplay = true
            )
        ) {
            return false
        }
        val projection = activeProjection ?: return false
        sceneNoFrameFallbackDone = true
        recordDiagnostic(
            DiagnosticEventId.VIDEO_SOURCE_FALLBACK,
            "scene source produced no frames; falling back to direct capture"
        )
        Log.w(TAG, "SceneSource silent at the startup bound; falling back to ScreenSource")
        swapVideoSource(stream, ScreenSource(this, projection, sharedCaptureProfile))
        handler.removeCallbacks(startupTimeout)
        handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
        // The swap publishes its own ack line; only explain when it
        // actually landed (a failed swap keeps its FAILED line and the
        // next bound expiry stops or fails over normally).
        if (activeVideoSource !is SceneSource) {
            update("Picture engine stalled — restarted on direct capture…")
        }
        return true
    }
    // Socket-only recovery: re-establishes the RTMP connection through
    // RootEncoder's retry API. Capture, encoders, mixer and the
    // MediaProjection session are never touched on this path.
    private val reconnectRunnable: Runnable = Runnable {
        val attemptsBefore = recoveryDriver.state.attemptsUsed
        when (val effect = recoveryDriver.onRetryTimerFired(stopping, display != null, SystemClock.elapsedRealtime())) {
            is RecoveryEffect.Stop -> stopBroadcast(effect.message)
            // A consumed attempt increments the counter; a stale fire leaves
            // it untouched, so only a real retry is recorded.
            else -> if (recoveryDriver.state.attemptsUsed > attemptsBefore) {
                recordDiagnostic(DiagnosticEventId.RETRY_FIRED,
                    "attempt ${recoveryDriver.state.attemptsUsed} of ${StreamConnectionPolicy.MAX_ATTEMPTS}")
                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                    com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.STREAM_RETRY_FIRED,
                    slot = 0)
            }
        }
    }
    // Explicit types break the declaration-inference cycle between the
    // runnable, the timer seam and the driver (they reference each other).
    private val recoveryTimer: RecoveryTimer = object : RecoveryTimer {
        override fun schedule(delayMs: Long) {
            handler.removeCallbacks(reconnectRunnable)
            handler.postDelayed(reconnectRunnable, delayMs)
        }
        override fun cancel() {
            handler.removeCallbacks(reconnectRunnable)
        }
    }
    private val socketRetrier: SocketRetrier = SocketRetrier { reason ->
        // RootEncoder tracks its own decrementing reTries counter across all
        // reconnects, while StreamRecoveryDriver budgets attempts per episode.
        // Realign the transport budget to the driver's remaining attempts before
        // this socket-only retry; otherwise earlier transient disconnects could
        // exhaust reTries and terminate the session even though the driver still
        // had attempts left. Capture, encoders and MediaProjection are untouched.
        display?.getStreamClient()?.let { client ->
            val remaining = StreamConnectionPolicy.MAX_ATTEMPTS - recoveryDriver.state.attemptsUsed + 1
            if (client is DualRtmpStreamClient) client.setPrimaryReTries(remaining)
            else client.setReTries(remaining)
            client.reTry(0L, reason) == true
        } ?: false
    }
    private val recoveryDriver: StreamRecoveryDriver = StreamRecoveryDriver(recoveryTimer, socketRetrier)
    // Routing seam for async callbacks (Phase E). Owns the session gate and
    // shares the driver above: every callback decision (stale/stopping guard,
    // driver call, effect selection) runs here so JVM tests execute the real
    // routing; the service only captures tokens and executes effects.
    private val callbackRouter = StreamCallbackRouter(recoveryDriver)
    // N4 secondary recovery: a SECOND driver + router pair with its
    // own gate, timer, retry budget, and socket seam
    // (DualRtmpStreamClient.reTrySecondary). A secondary Stop effect
    // fails the output, never the session.
    private val secondaryReconnectRunnable: Runnable = Runnable {
        val attemptsBefore = secondaryRecoveryDriver.state.attemptsUsed
        when (val effect = secondaryRecoveryDriver.onRetryTimerFired(
            stopping, display != null, SystemClock.elapsedRealtime()
        )) {
            is RecoveryEffect.Stop -> failSecondaryOutput(effect.message)
            else -> {
                if (secondaryRecoveryDriver.state.attemptsUsed > attemptsBefore) {
                    recordDiagnostic(
                        DiagnosticEventId.RETRY_FIRED,
                        "$secondaryLabel attempt ${secondaryRecoveryDriver.state.attemptsUsed} " +
                            "of ${StreamConnectionPolicy.MAX_ATTEMPTS}"
                    )
                }
                update(currentMessage)
            }
        }
    }
    private val secondaryRecoveryTimer: RecoveryTimer = object : RecoveryTimer {
        override fun schedule(delayMs: Long) {
            handler.removeCallbacks(secondaryReconnectRunnable)
            handler.postDelayed(secondaryReconnectRunnable, delayMs)
        }
        override fun cancel() {
            handler.removeCallbacks(secondaryReconnectRunnable)
        }
    }
    private val secondarySocketRetrier: SocketRetrier = SocketRetrier { reason ->
        display?.getSecondaryStreamClient()?.let { client ->
            client.setReTries(
                StreamConnectionPolicy.MAX_ATTEMPTS - secondaryRecoveryDriver.state.attemptsUsed + 1)
            client.reTry(0L, reason) == true
        } ?: false
    }
    private val secondaryRecoveryDriver: StreamRecoveryDriver =
        StreamRecoveryDriver(secondaryRecoveryTimer, secondarySocketRetrier)
    private val secondaryCallbackRouter = StreamCallbackRouter(secondaryRecoveryDriver)
    // Session diagnostics (Phase F). Strictly observational: recording never
    // gates or alters a streaming decision, and every record carries the
    // session token so stale posts cannot contaminate the active session.
    private val diagnostics = StreamSessionDiagnostics()
    private var diagnosticToken = -1L
    private var lastOutputSafetyMessages: Map<String, String> = emptyMap()
    private val forceRenderRetry = ForceRenderRetryPolicy()
    private var lastCaptureHealthName: String? = null
    private var lastSmartAutoAction: RuntimeAdaptationCoordinator.Action? = null

    /**
     * Build honest session-scoped evidence inputs for the ONE owned Smart Auto loop.
     * Thermal re-reads happen each heartbeat via `ThermalWorkloadMonitor.sample()`; memory/CPU/
     * battery arrive through the 10 s observation path (`asi.vitalsSnapshot()` carries the
     * fresh timestamp honestly). Streaming/multistream/transaction evidence comes from the
     * active engine path (DUAL only — the CLASSIC path uses only its last real watchdog window,
     * and only while still fresh; anything else stays honestly UNKNOWN, never fabricated).
     */
    private fun buildSmartAutoInputs(now: Long): RuntimeAdaptationBridge.Inputs {
        val ins = RuntimeAdaptationBridge.Inputs()
        val asi = ThermalWorkloadMonitor.asi
        val observation = ThermalWorkloadMonitor.observation
        ins.thermalStatus = observation.status
        ins.thermalStatusAtMs = observation.atMs
        ins.thermalHeadroom = observation.headroom
        ins.thermalHeadroomAtMs = observation.headroomAtMs

        val vitals = asi.vitalsSnapshot()
        ins.availMemoryBytes = vitals?.availMemoryBytes
        ins.totalMemoryBytes = vitals?.totalMemoryBytes
        ins.batteryPercent = vitals?.batteryPercent
        ins.batteryTempDeciC = vitals?.batteryTempDeciC
        ins.powerSaveMode = vitals?.powerSaveMode
        ins.batteryAtMs = vitals?.atMs
        ins.cpuPercent = vitals?.processCpuPercent?.toDouble()
        ins.cpuAtMs = vitals?.atMs
        ins.sustainedHeatPressure = asi.sustainedMultiStreamHeat(now)

        val (memLow, memAtMs) = asi.memorySnapshot()
        ins.memoryLow = memLow
        ins.memoryAtMs = memAtMs

        val budget = ThermalWorkloadMonitor.state.value
        ins.previewLimited = budget.constrained
        ins.previewFps = ThermalWorkloadMonitor.previewFps
        ins.previewAtMs = now

        // Phase 08 active destination reservations (pending joins, generation-fenced) —
        // owned by the service's JoinReservationRegistry, never inherited, never
        // double-counted as committed destinations.
        ins.reservationHeld = joinRegistry?.heldCount ?: 0
        // Network evidence — honest, owned by the existing per-destination ABR +
        // SharedNetworkHealth path (no second controller). Measured throughput is left
        // UNKNOWN (never fabricated capacity); pressure comes from the shared network
        // evaluation's risk, which the ABR already computes for the shared encoder.
        val sharedNetwork = ThermalWorkloadMonitor.asi.currentNetworkEvidence()
        if (sharedNetwork != null && now - sharedNetwork.atMs <= 15_000L) {
            ins.networkPressure = sharedNetwork.pressure
            ins.networkAtMs = sharedNetwork.atMs
        }
        val activeEngine = activeDualEngine
        if (activeEngine != null) {
            activeEngine.smartAutoInputs(now, ins)
        } else {
            // Classic path: last real window from the watchdog, only while fresh.
            val displayStream = display
            val window = displayStream?.lastEncodedWindow
            if (window != null && now - window.endMs <= 30_000L && window.frames > 0) {
                ins.targetFps = appliedForceRenderFps.takeIf { it > 0 } ?: activeProfileFps
                if (ins.targetFps > 0) {
                    ins.measuredFps = window.fps.toInt()
                    ins.measuredAtMs = window.endMs
                    ins.windowMs = window.endMs - window.startMs
                }
            }
            // Multistream is one shared encoder: honest aggregate as a single group.
            // No fabricated fresh/healthy claims — staleness of the real window drives this.
            val freshWindow = (window != null && window.frames > 0 && now - window.endMs <= 30_000L)
            ins.groupCount = 1
            ins.destinationCount = 1
            ins.freshHealthyCount = if (freshWindow) 1 else 0
            ins.unmeasuredCount = if (freshWindow) 0 else 1
            val configuredPx = (sharedCaptureProfile.dimensions().first.toLong() *
                sharedCaptureProfile.dimensions().second.toLong() *
                com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules.snapFps(sharedCaptureProfile.fps))
            ins.configuredPixelsPerSecond = configuredPx
            ins.multistreamHasEvidence = display != null
            ins.multistreamMeasuredAtMs = if (freshWindow) window!!.endMs else null
        }

        // Shared transaction visibility (both paths) — in-flight or unverified rollback only.
        val pendingStates = setOf("REQUESTED", "PREPARED_CANDIDATE", "SWITCHED_AWAITING_DOWNSTREAM", "ROLLBACK_UNVERIFIED")
        val activeTx = asi.mediaTransactionsSnapshot().values.firstOrNull { it.state in pendingStates }
        if (activeTx != null) {
            ins.transactionInFlight = true
            ins.transactionGroupId = activeTx.groupId
            ins.transactionState = activeTx.state
            ins.transactionUpdatedAtMs = activeTx.updatedAtMs
        }

        return ins
    }

    private val sessionHeartbeat = object : Runnable {
        override fun run() {
            if (display != null || activeDualEngine != null) {
                display?.let { confirmSharedVideoWrites(it) }
                val oldPreviewBudget = ThermalWorkloadMonitor.state.value
                ThermalWorkloadMonitor.sample()
                // ---- Smart Auto: ONE owned advisory evaluation per session; bounded cadence. ----
                val nowHeartbeatSmart = SystemClock.elapsedRealtime()
                val smartInputs = buildSmartAutoInputs(nowHeartbeatSmart)
                val smartDecision = ThermalWorkloadMonitor.asi.smartAuto(nowHeartbeatSmart, smartInputs)
                ThermalWorkloadMonitor.applySmartAuto(smartDecision)
                if (smartDecision != null && smartDecision.action != lastSmartAutoAction) {
                    lastSmartAutoAction = smartDecision.action
                    recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                        "component=smart_auto stage=decision action=${smartDecision.action} preview_cap=${smartDecision.previewCapFps} optional_off=${smartDecision.optionalWorkOff} reason=${smartDecision.reason.take(220)}")
                }
                if (ThermalWorkloadMonitor.observation.status?.let { it >= 5 } == true) {
                    recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                        "component=device_safety stage=thermal_emergency action=controlled_session_stop")
                    stopBroadcast("OS thermal emergency: broadcast stopped to protect gameplay/device. Let it cool before a new session.")
                    return
                }
                // The independent engine arbitrates per codec group. An isolated
                // slow transport does not lower a shared encoder's healthy siblings.
                activeDualEngine?.tickSmartAuto(SystemClock.elapsedRealtime(), abrEnabled)?.forEach { (id, result) ->
                    abrLastProof = "${dualLabels[id] ?: id}: ${result.reason}"
                    abrLastProofMs = SystemClock.elapsedRealtime()
                    if (result.submitted) recordDiagnostic(DiagnosticEventId.ABR_ADJUSTED, abrLastProof)
                    update(currentMessage)
                }
                val outputSafety = ThermalWorkloadMonitor.outputState.value
                // T04: align the runtime encoded-FPS cap with the governor-admitted
                // encoded cap. setRuntimeEncodedFpsCap was set once at start to the
                // requested profile FPS; without this, a governor-reduced encoded
                // target (T02/T03) leaves the encoder input limiter, GL timestamps and
                // forced-render path at the requested rate, so source-side FPS
                // reduction does not reduce actual downstream GL/encoder work.
                // Realigning on the admitted cap makes the reduction bite the real
                // render/encoder cadence, not just the source clock. The governor's own
                // floors (critical 15, severe half-request) govern the value; no new
                // policy or thread is introduced. Isolated slow consumers and the OS
                // emergency stop are unchanged.
                val publishedCaps = ThermalWorkloadMonitor.encodedCaps
                val admittedCap = publishedCaps.fps.firstOrNull()
                if (display != null && admittedCap != null && admittedCap > 0 &&
                    admittedCap != appliedForceRenderFps
                ) {
                    try {
                        val activeDisplay = checkNotNull(display) { "Display no longer active" }
                        val coordinator = ThermalWorkloadMonitor.asi
                        coordinator.executeSharedForceRender(publishedCaps.sessionId, admittedCap,
                            appliedForceRenderFps, { SystemClock.elapsedRealtime() }) {
                            if (display === activeDisplay && !stopping) {
                                if (forceRenderRetry.tryStart(publishedCaps.sessionId, admittedCap, SystemClock.elapsedRealtime())) {
                                    val appliedCap = try {
                                        // Coherently cap encoder input limiter, GL timestamps and
                                        // ForceRenderer — not just the GL draw cadence. The return
                                        // value is clamped to the prepared encoder rate; report
                                        // that truthfully instead of assuming the requested cap.
                                        activeDisplay.setRuntimeEncodedFpsCap(admittedCap)
                                    } catch (error: RuntimeException) {
                                        // The coordinator lock is still held here, so a
                                        // newer owner command cannot overtake this failure.
                                        coordinator.reportSharedForceRender(publishedCaps.sessionId, admittedCap,
                                            SystemClock.elapsedRealtime(), returned = false)
                                        throw error
                                    }
                                    forceRenderRetry.returned(publishedCaps.sessionId, admittedCap)
                                    coordinator.reportSharedForceRender(publishedCaps.sessionId, admittedCap,
                                        SystemClock.elapsedRealtime(), returned = true)
                                    appliedForceRenderFps = appliedCap
                                    ThermalWorkloadMonitor.publishForceRender(admittedCap, appliedCap, true)
                                    if (appliedCap != admittedCap) {
                                        recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                                            "component=thermal_actuator stage=clamped_to_prepared_encoder requested=$admittedCap applied=$appliedCap")
                                    }
                                } else if (forceRenderRetry.exhausted(publishedCaps.sessionId, admittedCap)) {
                                    ThermalWorkloadMonitor.publishForceRender(admittedCap, appliedForceRenderFps, false, exhausted = true)
                                }
                            }
                        }
                    } catch (error: RuntimeException) {
                        // Keep the previous cadence; record the failure without leaking
                        // the exception message or flooding logs on repeated retries.
                        if (ThermalWorkloadMonitor.forceRenderState.result != "FAILED") {
                            Log.w(TAG, "Forced-render cadence update failed: ${error.javaClass.simpleName}")
                        }
                        ThermalWorkloadMonitor.publishForceRender(admittedCap, appliedForceRenderFps, false,
                            exhausted = forceRenderRetry.exhausted(publishedCaps.sessionId, admittedCap))
                    }
                }
                val nowHeartbeat = SystemClock.elapsedRealtime()
                if (display != null && !stopping && !manualWorkload &&
                    ThermalWorkloadMonitor.asi.isProfileStepDownEligible("shared", nowHeartbeat) &&
                    smartDecision?.evidence?.sessionStale != true
                ) {
                    // One gate per session: the step-down is armed once, submitted through the
                    // existing engine transaction, and terminal outcomes are forwarded exactly once.
                    // Refusals never claim a transaction; an unsubmitted gate never claims success.
                    val gate = qualityStepGate
                    if (gate != null && !gate.isInFlight()) {
                        val activeFps = appliedForceRenderFps.takeIf { it > 0 } ?: activeProfileFps
                        val candidate = FpsStepDownCandidateDerivation.derive(
                            activeQuality = activeProfileQuality,
                            activeFps = activeFps,
                            explicitBitrateKbps = sharedCaptureProfile.videoBitrateKbps,
                            // No device-verification at decision time; honestly unverified. Never claimed verified.
                            supported = { _, _ -> null }
                        )
                        val snapshot = smartDecision?.evidence
                        if (candidate != null && snapshot != null) {
                            when (val outcome = gate.begin(snapshot, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, nowHeartbeat,
                                    com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate.Fence(
                                        sessionId = activeSessionToken,
                                        groupId = "shared"))) {
                                is com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate.BeginOutcome.Started -> {
                                    val candidateProfile = sharedCaptureProfile.copy(
                                        quality = candidate.quality,
                                        fps = candidate.fps,
                                        videoBitrateKbps = candidate.videoBitrateKbps
                                    )
                                    val record = executeVideoProfileTransaction("shared", candidateProfile, nowHeartbeat)
                                    if (record == null) {
                                        // Engine refused to submit (session torn down): resolve the
                                        // gate explicitly — never an abandoned "armed" machine.
                                        gate.cancelInFlight("engine refused submission", nowHeartbeat)
                                    } else {
                                        // Sync terminal record: advanced immediately, before any
                                        // applied claim.
                                        val outcome = gate.onSubmission(record, nowHeartbeat)
                                        if (outcome != null && outcome.outcome != com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate.Outcome.APPLIED) {
                                            recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                                                "component=quality_step stage=terminal outcome=${outcome.outcome} tx=${outcome.txId} reason=${outcome.reason.take(180)}")
                                        }
                                        if (outcome != null && outcome.outcome == com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate.Outcome.APPLIED) {
                                            // Shared RootEncoder never completes a switch — a
                                            // non-terminal record here is a contract violation.
                                            // Resolve the gate honestly rather than leave it
                                            // in-flight for the rest of the session.
                                            gate.cancelInFlight("shared root encoder returned a non-terminal record", nowHeartbeat)
                                        }
                                    }
                                }
                                is com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate.BeginOutcome.Refused -> {
                                    Log.i(TAG, sanitizeDiagnosticText("quality step-down refused: ${outcome.reason}"))
                                }
                            }
                        }
                    }
                }
                if (oldPreviewBudget != ThermalWorkloadMonitor.state.value || lastOutputSafetyMessages != outputSafety ||
                    lastCaptureHealthName != activeDualEngine?.captureHealthName) {
                    if (lastOutputSafetyMessages != outputSafety) recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                        "component=encoded_workload stage=admission_policy caps=" + ThermalWorkloadMonitor.encodedAdmissionCaps.joinToString(","))
                    lastOutputSafetyMessages = outputSafety
                    lastCaptureHealthName = activeDualEngine?.captureHealthName
                    // Update notification explanation, not publication/LIVE state.
                    try { notifications.notify(NOTIFICATION_ID, notification(currentMessage)) } catch (_: RuntimeException) { }
                }
                getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().putLong(KEY_HEARTBEAT, System.currentTimeMillis()).apply()
                handler.postDelayed(this, 2_000L)
            }
        }
    }
    // A live stream can silently stall after the startup watchdog has been cancelled.
    // Stop a stalled session with an actionable message; a new attempt needs fresh Android consent.
    // While a reconnect episode is open, bitrate silence is expected: only the
    // overall episode bound can stop the session, never the stall rule.
    private val streamHealthWatchdog = object : Runnable {
        override fun run() {
            if (display == null || stopping) return
            // Sample-before-decide on the existing tick (no new loop): the
            // observational monitor shares the 20-second stall window, so it
            // must see the final sample before the authoritative decision
            // below can stop on the critical tick. The decision itself is
            // unchanged and remains the sole termination authority; Phase D
            // only diagnoses the resulting (health, action) pair.
            when (runWatchdogCycle({ sampleStreamHealth(); sampleSecondaryHealth(); sampleExtraOutputs() }) {
                val tickNow = SystemClock.elapsedRealtime()
                // Authoritative decision, evaluated exactly once per tick.
                // N4: primary-scoped confirmation (single-output
                // identical); in dual mode the stall branches below
                // fail over instead of stopping.
                // Video-only stall evidence: DeliveryStats.lastVideoMs + transport
                // generation. Aggregate bitrate/bytes/audio can never keep a
                // frozen video stream alive.
                lastVideoStallKind = lastPrimaryVideoStallVerdict.kind
                val action = recoveryDriver.onWatchdogTick(
                    primaryConfirmed, primaryLastVideoAtElapsedMs, tickNow,
                    CaptureSessionPolicy.isVideoFlowing(captureState.phase)
                )
                // Health-aware diagnosis of the pair just produced. Observes
                // only: the action returned below is the original, unchanged,
                // and a diagnostic failure can never suppress it.
                try {
                    val health = healthMonitor.state
                    val diagnosis = diagnoseWatchdogTick(
                        health = health,
                        recoveryState = recoveryDriver.state,
                        streamingConfirmed = streamingConfirmed,
                        action = action,
                        transmissionProgressing = healthMonitor.transmissionProgressing,
                        senderProgressing = healthMonitor.senderProgressing,
                        encoderProgressing = healthMonitor.encoderProgressing,
                        nowMs = tickNow
                    )
                    if (shouldLogDiagnosis(lastWatchdogDiagnosisId, diagnosis)) {
                        Log.i(TAG, "Watchdog diagnosis: ${diagnosis.id} " +
                            "(health=$health, action=$action, " +
                            "enc=${diagnosis.encoderProgressing}, " +
                            "snd=${diagnosis.senderProgressing}, " +
                            "tx=${diagnosis.transmissionProgressing}, " +
                            "attempts=${diagnosis.attemptsUsed}, " +
                            "episodeMs=${diagnosis.episodeElapsedMs})")
                    }
                    lastWatchdogDiagnosisId = diagnosis.id
                } catch (_: Exception) {
                    // Diagnosis is observational; fall through to the action.
                }
                action
            }) {
                WatchdogAction.STOP_STALLED -> {
                    // A socket that stays open but stops accepting bytes used to
                    // terminate the session and require fresh MediaProjection consent.
                    // Recover through the existing bounded, socket-only driver first:
                    // attempts, exponential backoff and the episode deadline still cap
                    // recovery; only budget exhaustion stops the broadcast.
                    val effect = recoveryDriver.onConnectionFailed(
                        "socket_write_silence", stopping, display != null,
                        SystemClock.elapsedRealtime())
                    when (effect) {
                        is RecoveryEffect.Publish -> {
                            primaryConfirmed = false
                            recomputeAggregate()
                            lastBitrate = 0L
                            lastPositiveBitrateAt = 0L
                            recordDiagnostic(DiagnosticEventId.CONNECTION_FAILED,
                                "socket_write_silence: bounded socket-only recovery scheduled")
                            com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.STALL_RECOVERY_SCHEDULED,
                                slot = 0)
                            handler.removeCallbacks(startupTimeout)
                            update(effect.message, 0L)
                        }
                        is RecoveryEffect.Stop -> {
                            com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                                com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.WATCHDOG_STOP,
                                slot = 0)
                            if (anyOutputKeepsSession()) {
                                failPrimaryOutput(BroadcastStatusMessages.STALL_STOP)
                            } else {
                                stopBroadcast(BroadcastStatusMessages.STALL_STOP)
                                return
                            }
                        }
                        RecoveryEffect.None -> { }
                    }
                }
                WatchdogAction.STOP_RECONNECT_TIMEOUT -> {
                    com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.note(
                        com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineEvent.WATCHDOG_STOP,
                        slot = 0)
                    if (anyOutputKeepsSession()) {
                        failPrimaryOutput(StreamConnectionPolicy.exhaustedMessage())
                    } else {
                        stopBroadcast(StreamConnectionPolicy.exhaustedMessage())
                        return
                    }
                }
                WatchdogAction.NONE -> { }
            }
            // N4/N6 per-tick observers (never terminal on their own):
            // the secondary + extra startup bounds and the throughput
            // governor.
            if (display != null && !stopping) {
                checkSecondaryStartupBound(SystemClock.elapsedRealtime())
                for (slot in extraSlots) {
                    try {
                        slot.checkStartupBound()
                    } catch (_: Exception) {
                    }
                }
                tickGovernor(SystemClock.elapsedRealtime())
            }
            handler.postDelayed(this, STREAM_HEALTH_CHECK_INTERVAL_MS)
        }
    }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private var commandReceiverRegistered = false
    private val commandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_START -> startBroadcast(intent)
                ACTION_STOP -> handleStopRequest(intent)
                ACTION_SET_BITRATE -> setBitrate(intent)
                ACTION_SET_AUTO_BITRATE -> setAutoBitrate(intent)
                ACTION_SET_VISUAL_QUALITY -> handleVisualQuality(intent, null)
                ACTION_SET_STREAM_AUDIO_MUTED -> handleStreamAudioMuted(intent)
                ACTION_SET_MIC_MUTED -> handleMicMuted(intent)
                ACTION_UPDATE_SCENE -> handleSceneUpdate(intent, null)
                ACTION_REAUTHORIZE_CAPTURE -> handleCaptureReauth(intent)
                ACTION_CAPTURE_REAUTH_DENIED -> handleCaptureReauthDenied(intent)
                ACTION_MANUAL_STATS_POLL -> requestManualStatsPoll()
                ACTION_RECHECK_YOUTUBE -> requestYouTubeRecheck()
                ACTION_SET_STATS_MODE -> intent?.let {
                    setStatsMode(it.getStringExtra(EXTRA_STATS_MODE) ?: "normal")
                }
            }
        }
    }

    /** Explicit ADB dumpsys collection only. No remote command, file IO or per-frame logging. */
    override fun dump(fd: java.io.FileDescriptor, writer: java.io.PrintWriter, args: Array<out String>?) {
        if (args?.firstOrNull() == "pipeline-probe") {
            when (args.getOrNull(1)) {
                "enable" -> Probe.configure(true)
                "disable" -> Probe.configure(false)
            }
            writer.print(Probe.report())
            val client = display?.getStreamClient()
            if (client != null) {
                try {
                    writer.println("sharedTransportCounters=sentVideo:" + client.getSentVideoFrames() +
                        ",droppedVideo:" + client.getDroppedVideoFrames() + ",queue:" + client.getItemsInCache())
                } catch (error: Exception) {
                    writer.println("sharedTransportCounters=unavailable:" + error.javaClass.simpleName)
                }
            }
            writer.println("gcRuntime=" + android.os.Debug.getRuntimeStats().filterKeys {
                it.contains("gc-count") || it.contains("gc-time") || it.contains("bytes-allocated")
            })
            val nowProbe = android.os.SystemClock.elapsedRealtime()
            val audio = activeAudioSource
            val audioLine = when (audio) {
                is ProcessedMixAudioSource -> "class=ProcessedMixAudioSource,mode=${audio.audioModeLabel}," +
                    "state=${audio.playbackCaptureState},failedLeg=${audio.failedLeg}," +
                    "gamePcmBytes=${audio.gamePcmBytes},createError=${audio.createErrorClass}," +
                    "startError=${audio.startErrorClass}"
                is ObservedGameAudioSource -> "class=ObservedGameAudioSource,mode=$activeAudioMode," +
                    "state=${audio.playbackCaptureState},gamePcmBytes=${audio.gamePcmBytes}," +
                    "createError=${audio.createErrorClass},startError=${audio.startErrorClass}"
                else -> "class=${audio?.javaClass?.simpleName ?: "NONE"},mode=$activeAudioMode"
            }
            writer.println("audioDiagnostics=$audioLine,running=${audio?.isRunning() == true}," +
                "captureProgress=${audioInputProgress(audio, nowProbe)}," +
                "encodedAudio=${sharedAudioEvidence.snapshot()?.encoded ?: AudioEncodedProgress.State.UNKNOWN}")
            val monitorObservation = ThermalWorkloadMonitor.observation
            val vitals = ThermalWorkloadMonitor.asi.vitalsSnapshot()
            writer.println("thermalDiagnostics=status=${monitorObservation.status}@${monitorObservation.atMs}," +
                "headroom=${monitorObservation.headroom}@${monitorObservation.headroomAtMs}," +
                "batteryTempDeciC=${vitals?.batteryTempDeciC},cpuPercent=${vitals?.processCpuPercent}," +
                "vitalsAtMs=${vitals?.atMs}," +
                "sustainedMultiStreamHeat=${ThermalWorkloadMonitor.asi.sustainedMultiStreamHeat(nowProbe)}," +
                "previewFps=${ThermalWorkloadMonitor.previewFps}," +
                "displayMaxPreviewFps=${ThermalWorkloadMonitor.displayMaxPreviewFps}," +
                "encodedCaps=${ThermalWorkloadMonitor.encodedAdmissionCaps}," +
                "appliedForceRenderFps=$appliedForceRenderFps," +
                "smartAuto=${ThermalWorkloadMonitor.smartAutoDecision?.action}")
            writer.println("continuityDiagnostics=" + (activeDualEngine?.continuityDiagnostics()
                ?: "engine=CLASSIC,previewFps=${ThermalWorkloadMonitor.previewFps}," +
                    "displayMaxPreviewFps=${ThermalWorkloadMonitor.displayMaxPreviewFps}"))
            return
        }
        super.dump(fd, writer, args)
    }

    @Suppress("UnspecifiedRegisterReceiverFlag")
    override fun onCreate() {
        super.onCreate()
        AudioStudioStore.load(this)
        ThermalWorkloadMonitor.start(this)
        val filter = IntentFilter().apply {
            addAction(ACTION_STOP)
            addAction(ACTION_SET_BITRATE)
            addAction(ACTION_SET_AUTO_BITRATE)
            addAction(ACTION_SET_VISUAL_QUALITY)
            addAction(ACTION_SET_STREAM_AUDIO_MUTED)
            addAction(ACTION_SET_MIC_MUTED)
            addAction(ACTION_UPDATE_SCENE)
            addAction(ACTION_REAUTHORIZE_CAPTURE)
            addAction(ACTION_CAPTURE_REAUTH_DENIED)
            addAction(ACTION_MANUAL_STATS_POLL)
            addAction(ACTION_RECHECK_YOUTUBE)
            addAction(ACTION_SET_STATS_MODE)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(commandReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(commandReceiver, filter, packageName + ".permission.INTERNAL_CONTROL", null)
        commandReceiverRegistered = true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private var startupAttempt = ""
    private var startupCheckpoint = "IDLE"

    /**
     * Bounded, key-free per-output orientation summary for the live overlay.
     * Shows the REQUESTED canvas until the codec has verified its own output
     * format, so a mixed landscape/portrait session is visible on the HUD.
     */
    private fun outputOrientationsLine(): String {
        val profiles = diagnosticSelectedProfiles
        if (profiles.isEmpty()) return ""
        val labels = dualLabels.values.toList()
        return profiles.take(6).mapIndexed { index, profile ->
            val label = (labels.getOrNull(index) ?: profile.label()).take(24)
            val (rw, rh) = profile.dimensions()
            val verified = activeDualEngine?.diagnosticVerifiedCanvas(index)
            val canvas = verified?.let { "${it.first}x${it.second} verified" } ?: "$rw x $rh requested"
            "$label: ${profile.orientation.name} ($canvas)"
        }.joinToString(" · ").take(400)
    }

    /** Initial encoder preparation evidence, scoped by the existing startup attempt. No receiver claim. */
    private fun recordPreparedEncoders(summary: String) {
        if (startupAttempt.isBlank()) return
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit()
            .putString(StartupPipeline.ENCODER_REPORT, summary).apply()
    }

    private fun recordStartupCheckpoint(stage: String, detail: String) {
        startupCheckpoint = stage
        if (startupAttempt.isBlank()) return
        val editor = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit()
            .putString(StartupPipeline.ATTEMPT, startupAttempt)
            .putString(StartupPipeline.STAGE, stage)
            .putString(StartupPipeline.DETAIL, detail)
            .putLong(StartupPipeline.UPDATED, SystemClock.elapsedRealtime())
        // Persist alongside the checkpoint so Activity recreation/backgrounding
        // cannot turn a subsequent reconnect into a startup timeout stop.
        if (stage == "LIVE" || stage == "PARTIAL")
            editor.putString(StartupPipeline.REACHED_LIVE_ATTEMPT, startupAttempt)
        editor.apply()
        CrashCapture.crumb(this, "startup checkpoint " + stage)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> intent?.let {
                // Acknowledge the exact handoff before foreground/capture/codec work.
                // Duplicate starts must not replace a running attempt's identity.
                if (CaptureOwnership.gate.holder() == CaptureOwner.BROADCAST) return@let
                startupAttempt = it.getStringExtra(StartupPipeline.EXTRA_ATTEMPT).orEmpty()
                val cancelled = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).getString(StartupPipeline.CANCELLED, null)
                if (StartupPipeline.acceptsAttempt(startupAttempt, cancelled)) {
                    // Settle startForegroundService's deadline, but never attach stale consent.
                    if (promoteForStart(it)) {
                        publishState(false, "Startup cancelled before Android delivered the start command. Review and retry.", 0L)
                        stopSelf()
                    }
                    return@let
                }
                getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().remove(StartupPipeline.ENCODER_REPORT).apply()
                recordStartupCheckpoint("SERVICE_RECEIVED", "Android delivered the start command; promoting foreground capture.")
                // Settle the foreground-start deadline BEFORE every veto,
                // validation, old-session teardown or chat/encoder operation.
                if (promoteForStart(it)) startBroadcast(it)
            }
            ACTION_STOP -> intent?.let { handleStopRequest(it) }
            ACTION_SET_BITRATE -> intent?.let { setBitrate(it) }
            ACTION_SET_AUTO_BITRATE -> intent?.let { setAutoBitrate(it) }
            ACTION_SET_VISUAL_QUALITY -> intent?.let { handleVisualQuality(it, startId) }
            ACTION_SET_STREAM_AUDIO_MUTED -> intent?.let { handleStreamAudioMuted(it) }
            ACTION_SET_MIC_MUTED -> intent?.let { handleMicMuted(it) }
            ACTION_UPDATE_SCENE -> intent?.let { handleSceneUpdate(it, startId) }
            ACTION_MANUAL_STATS_POLL -> requestManualStatsPoll()
                ACTION_RECHECK_YOUTUBE -> requestYouTubeRecheck()
            ACTION_SET_STATS_MODE -> intent?.let {
                setStatsMode(it.getStringExtra(EXTRA_STATS_MODE) ?: "normal")
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Manual statistics refresh: wakes the stats worker's wait (MANUAL
     * mode, or an impatient user at any cadence). One broadcast = one
     * poll — never a loop.
     */
    private fun requestManualStatsPoll() {
        ytManualPollPending = true
        try { directWorker?.interrupt() } catch (_: Exception) { }
    }

    /** Explicit dashboard action, not an automatic renewal from the viewer poll. */
    private fun requestYouTubeRecheck() {
        val id = directBroadcastId ?: return
        if (stopping || directLiveConfirmed || directLiveVerifyWorker?.isAlive == true) return
        if (display == null && activeDualEngine == null) return
        // Do not bypass the dual-feed readiness gate when a feed is still reconnecting.
        if (activeDualEngine != null && !YouTubeDualStreamPolicy.readyForLiveTransition(
                connectedYouTubeFeeds, dualLabels.containsKey(YouTubeDualVerticalSettings.OUTPUT_ID))) return
        startDirectLiveVerification(id)
    }

    /** Mid-session cadence switch — the worker's next sleep uses it. */
    private fun setStatsMode(modeRaw: String) {
        val mode = YouTubeSessionTelemetry.decodeMode(modeRaw)
        if (ytStatsMode == mode) return
        ytStatsMode = mode
        recordDiagnostic(DiagnosticEventId.DIRECT_STATS, "stats cadence: $modeRaw")
        ytManualPollPending = false
        try { directWorker?.interrupt() } catch (_: Exception) { }
    }

    private fun handleStopRequest(intent: Intent) {
        if (!StopRequestGate.accepts(intent.hasExtra(StartupPipeline.EXTRA_ATTEMPT),
                intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT), startupAttempt)) return
        if (stopping && display == null && activeDualEngine == null &&
            pendingDualRelease == null && pendingSharedRelease == null
        ) {
            // Zombie stopping latch left by a failed startup/stop: finish the
            // teardown visibly instead of silently ignoring every STOP tap.
            stopping = false
            handler.removeCallbacks(stuckCleanupRestart)
            publishState(false, BroadcastStatusMessages.STOPPED, 0L)
            stopSelf()
            return
        }
        stopBroadcast()
    }

    private fun setAutoBitrate(intent: Intent) {
        val session = intent.getLongExtra(EXTRA_ASI_SESSION, -1L)
        if (!AsiAutoControlGate.accepts(session, ThermalWorkloadMonitor.currentSessionId(), stopping,
                display != null || activeDualEngine != null, intent.hasExtra(EXTRA_ABR_ENABLED))) return
        val enabled = intent.getBooleanExtra(EXTRA_ABR_ENABLED, abrEnabled)
        if (enabled && manualWorkload) {
            ThermalWorkloadMonitor.publishAutoBitrate(false)
            update("Custom mode keeps bitrate manual; choose another mode before starting to enable automatic bitrate")
            return
        }
        if (enabled != abrEnabled) {
            abrEnabled = enabled
            ThermalWorkloadMonitor.asi.resetAutomaticBitrateEvidence(SystemClock.elapsedRealtime())
        }
        ThermalWorkloadMonitor.publishAutoBitrate(abrEnabled)
    }

    private fun matchesLiveAttempt(intent: Intent): Boolean = LiveSessionControlGate.accepts(
        intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT), startupAttempt, stopping,
        display != null || activeDualEngine != null)
    private fun acceptsSessionControl(intent: Intent, value: String): Boolean =
        intent.hasExtra(value) && matchesLiveAttempt(intent)

    private fun handleVisualQuality(intent: Intent, startId: Int?) {
        if (acceptsSessionControl(intent, EXTRA_VISUAL_MODE)) setVisualQuality(intent)
        else if (display == null && activeDualEngine == null && startId != null) stopSelf(startId)
    }
    private fun handleSceneUpdate(intent: Intent, startId: Int?) {
        if (matchesLiveAttempt(intent)) updateScene(intent.getStringExtra(EXTRA_SCENE_CONFIG),
            intent.getStringExtra(EXTRA_SCENE_TRANSITION), startId)
        else if (display == null && activeDualEngine == null && startId != null) stopSelf(startId)
    }
    private fun handleCaptureReauth(intent: Intent) {
        if (!matchesLiveAttempt(intent) || !intent.hasExtra(EXTRA_RESULT_CODE) || !intent.hasExtra(EXTRA_RESULT_DATA)) return
        attachCapture(intent.getIntExtra(EXTRA_RESULT_CODE, 0), parcelableIntent(intent, EXTRA_RESULT_DATA))
    }
    private fun handleCaptureReauthDenied(intent: Intent) {
        if (matchesLiveAttempt(intent)) denyCaptureReauth()
    }
    private fun handleStreamAudioMuted(intent: Intent) {
        if (!acceptsSessionControl(intent, EXTRA_STREAM_AUDIO_MUTED)) return
        setStreamAudioMuted(intent.getBooleanExtra(EXTRA_STREAM_AUDIO_MUTED, false))
    }
    private fun handleMicMuted(intent: Intent) {
        if (!acceptsSessionControl(intent, EXTRA_MIC_MUTED)) return
        setMicMuted(intent.getBooleanExtra(EXTRA_MIC_MUTED, false))
    }
    private fun setBitrate(intent: Intent) {
        if (!acceptsSessionControl(intent, EXTRA_BITRATE)) return
        AdaptiveWorkloadStore.retire()
        // Live manual targets are ceilings. An impossible below-floor request
        // is refused rather than silently raised above the user's limit.
        // N6: the manual choice is ALSO the governor ceiling (the
        // governor hunts at or below it, never above).
        val raw = intent.getIntExtra(EXTRA_BITRATE, 4_000_000)
        val dual = activeDualEngine
        if (dual != null) {
            val result = dual.setVideoBitrate(raw)
            val applied = result.submittedMembers
            requestedBitrateBps = raw.coerceIn(BitratePolicy.GLOBAL_MIN_BPS, BitratePolicy.GLOBAL_MAX_BPS)
            // There is no single verified applied bitrate across independent groups.
            appliedBitrateBps = 0
            abrLastProof = if (applied.isEmpty()) "No bitrate setter confirmed; a failed command may have left its codec target unknown"
                else "Target sent (output unverified): " + applied.entries.joinToString { (id, bps) -> "${dualLabels[id] ?: id}: ${bps / 1000} kbps" } +
                    "; other groups may have been held or refused"
            if (result.belowFloorMembers.isNotEmpty()) abrLastProof += "; ceiling below profile minimum: " +
                result.belowFloorMembers.entries.joinToString { (id, bps) -> "${dualLabels[id] ?: id} (${bps / 1000} kbps minimum)" }
            abrLastProofMs = SystemClock.elapsedRealtime()
            update(abrLastProof)
            return
        }
        val requested = BitratePolicy.manualTargetOrNull(activeProfileQuality, activeProfileFps, raw)
        if (requested == null) {
            abrLastProof = "Bitrate ceiling is below this profile's supported minimum; choose a lower output profile or a higher ceiling. No target was sent."
            abrLastProofMs = SystemClock.elapsedRealtime()
            update(abrLastProof)
            return
        }
        requestedBitrateBps = requested
        val stream = display
        if (stream != null) {
            val now = SystemClock.elapsedRealtime()
            val previous = appliedBitrateBps
            val asi = ThermalWorkloadMonitor.asi
            val decision = asi.requestManualBitrates(now, listOf(AsiCoordinator.ManualBitrateRequest(
                "shared", requested, previous.takeIf { it > 0 }, sharesNetworkEncoder = true)))
                .manualBitrates.getValue("shared")
            val command = decision.commandedBps
            if (command == null) {
                abrLastProof = decision.reason
                abrLastProofMs = now
                update("Bitrate request held: " + decision.reason)
            } else {
                val submitted = decision.commandId?.let { id ->
                    asi.executeBitrate(SystemClock.elapsedRealtime(), "shared", id, clock = { SystemClock.elapsedRealtime() },
                        validate = {
                            val increasing = command > previous || asi.isBitrateTargetUncertain("shared")
                            val checkedAt = SystemClock.elapsedRealtime()
                            display === stream && !stopping && requestedBitrateBps == requested && appliedBitrateBps == previous &&
                                (!increasing || asi.sharedTransportClearForIncrease(checkedAt,
                                    SharedMediaEvidence.constrainIncrease(SharedNetworkHealth.assess(checkedAt, sharedNetworkDestinations()),
                                        sharedDestinationsMediaReady(stream, activeVideoSource, checkedAt))))
                        }) { target -> applyEncoderBitrate(target, manual = true) }
                } == true
                if (!submitted) {
                    abrLastProof = "Bitrate request rejected or failed; actual target may be unknown"
                    abrLastProofMs = SystemClock.elapsedRealtime()
                }
                update(if (submitted) "LIVE • Bitrate target sent to encoder " + (command / 1000) + " kbps (output unverified)"
                    else abrLastProof)
            }
        } else {
            publishState(false, BroadcastStatusMessages.NO_ACTIVE_STREAM, 0L)
        }
    }

    /**
     * N6 single on-the-fly call site, shared by the manual path and
     * the governor (pinned by the N-structure test: exactly one
     * `setVideoBitrateOnFly` in this file). No prepare/release ever
     * appears in the adjust path — changes are gradual encoder
     * retunes, never restarts. Manual taps stamp the proof line so
     * the dashboard can tell user moves from governor moves.
     */
    private fun applyEncoderBitrate(bps: Int, manual: Boolean): Boolean {
        val active = display ?: return false
        active.setVideoBitrateOnFly(bps)
        appliedBitrateBps = bps
        if (manual) {
            abrLastProof = "manual target ${bps / 1000} kbps sent; output unverified"
            abrLastProofMs = SystemClock.elapsedRealtime()
        }
        return true
    }

    /**
     * Enhanced SDR runtime switch (no re-consent, no re-prepare: the
     * library filter chain is runtime-settable). Persists the choice,
     * then applies it to the live display if one runs.
     */
    private fun setVisualQuality(intent: Intent) {
        AdaptiveWorkloadStore.retire()
        val modeRaw = intent.getStringExtra(EXTRA_VISUAL_MODE)
        val customRaw = intent.getStringExtra(EXTRA_VISUAL_CUSTOM)
        try {
            getSharedPreferences(VisualQualityPolicy.PREFS_NAME, MODE_PRIVATE).edit()
                .putString(VisualQualityPolicy.KEY_MODE, modeRaw ?: VisualQualityMode.STANDARD.name)
                .putString(VisualQualityPolicy.KEY_CUSTOM, customRaw ?: "")
                .apply()
        } catch (_: Exception) {
        }
        applyVisualQuality(modeRaw, customRaw)
    }

    /**
     * Install/update/remove the single grade filter on the running
     * display. Fail-safe: any GL failure clears the chain (back to
     * the Standard compositor-clarity-only path) and records a diagnostic —
     * enhancement must never break the stream, and the fallback is
     * always reported, never silent.
     */
    private fun applyVisualQuality(modeRaw: String?, customRaw: String?) {
        val active = display
        val mode = VisualQualityPolicy.parseMode(modeRaw) ?: VisualQualityMode.STANDARD
        val custom = VisualQualityPolicy.decode(customRaw)
        if (active == null) {
            visualFilterInstalled = false
            return
        }
        try {
            val gl = active.getGlInterface()
            val graded = VisualQualityPolicy.usesFilter(mode, custom)
            // Single-pass clarity contract (PixelClarity): DirectSceneGlRenderer /
            // OutputGlProgram already applied one smoothly saturated unsharp pass
            // on the captured game pixels. Re-sharpening here doubles overshoot
            // and turns high-motion bright effects into ringing macroblocks.
            // ReferenceSceneSource renders through DirectSceneGlRenderer (clarity
            // present); legacy SceneSource / ScreenSource use SceneCompositorGL
            // without clarity, so they still need the filter floor.
            val compositorHasClarity =
                activeVideoSource is com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource
            val settings = if (graded) VisualQualityPolicy.effective(mode, custom)
            else VisualQualitySettings()
            val applied = settings.copy(
                sharpness = if (compositorHasClarity) 0f
                else PixelClarity.sharpnessFloor(settings.sharpness)
            )
            if (!graded && applied.sharpness == 0f) {
                // No grade and no missing clarity to supply: do not pay for a
                // full-screen neutral GPU pass on the default STANDARD path.
                if (visualFilterInstalled) gl.clearFilters()
                visualFilterInstalled = false
                recordDiagnostic(DiagnosticEventId.VISUAL_QUALITY_APPLIED, "Standard + compositor pixel clarity")
                return
            }
            val filter = visualFilter ?: EnhancedSdrFilterRender().also { visualFilter = it }
            filter.apply(applied)
            if (visualFilterInstalled) {
                gl.setFilter(0, filter)
            } else {
                gl.addFilter(filter)
            }
            visualFilterInstalled = true
            recordDiagnostic(DiagnosticEventId.VISUAL_QUALITY_APPLIED, mode.name)
        } catch (error: Exception) {
            visualFilterInstalled = false
            try {
                active.getGlInterface().clearFilters()
            } catch (_: Exception) {
            }
            recordDiagnostic(
                DiagnosticEventId.VISUAL_QUALITY_FALLBACK,
                "Standard fallback: " + (error.message ?: error.javaClass.simpleName)
            )
        }
    }

    /**
     * N4 secondary-output checker: the secondary's own router, driver,
     * budget, and confirmation flag. It NEVER touches the primary
     * recovery driver, the primary retry budget, or the session
     * lifecycle: a secondary Stop effect fails the output (loudly,
     * with the aggregate republished), and the session ends only
     * when the last live-capable output is gone.
     */
    private fun secondaryChecker(): ConnectChecker {
        val token = secondarySessionToken
        return object : ConnectChecker {
            override fun onConnectionStarted(url: String) {
                if (!secondaryCallbackRouter.onConnectionStarted(token, stopping)) return
                secondaryDetail = "connecting…"
                recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel connecting")
                update(currentMessage)
            }

            override fun onConnectionSuccess() {
                val outcome = secondaryCallbackRouter.onConnectionSuccess(
                    token, stopping, SystemClock.elapsedRealtime()
                )
                when (outcome) {
                    null -> { }
                    SuccessOutcome.RECOVERED -> {
                        // Same budget-restore discipline as the
                        // primary: the consumed episode budget resets
                        // so the next independent failure gets full
                        // attempts again.
                        try {
                            display?.getSecondaryStreamClient()
                                ?.setReTries(StreamConnectionPolicy.MAX_ATTEMPTS)
                        } catch (_: Exception) { }
                        secondaryRecoveredAwaitingVideo = true
                        secondaryStartupDeadlineMs = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS
                        secondaryDetail = "reconnected • waiting for frames"
                        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel reconnected")
                        update(currentMessage)
                    }
                    SuccessOutcome.CONNECTED -> {
                        secondaryDetail = "connected • waiting for frames"
                        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel connected")
                        update(currentMessage)
                    }
                    // Strict deadline, output-scoped: a late success
                    // closes the secondary socket only. The session
                    // continues on the primary (or ends, if the
                    // primary is already gone).
                    SuccessOutcome.EXPIRED -> {
                        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT,
                            "$secondaryLabel success arrived after the deadline")
                        try {
                            display?.stopSecondaryStream()
                        } catch (_: Exception) { }
                        failSecondaryOutput("reconnect deadline passed")
                    }
                    SuccessOutcome.IGNORED -> { }
                }
                // N4 audit fix: the library requests a keyframe on
                // `reTry` but NOT on an initial `connect`, so a
                // late-attached output would wait up to the I-frame
                // interval for its first picture. One shared-encoder
                // keyframe hurries it (harmless to the primary).
                if (outcome == SuccessOutcome.CONNECTED || outcome == SuccessOutcome.RECOVERED) {
                    try {
                        display?.requestKeyframe()
                    } catch (_: Exception) { }
                }
            }

            override fun onConnectionFailed(reason: String) {
                val effect = secondaryCallbackRouter.onConnectionFailed(
                    token, reason, stopping, display != null,
                    SystemClock.elapsedRealtime()
                ) ?: return
                secondaryConfirmed = false
                Log.e(TAG, sanitizeDiagnosticText("$secondaryLabel connection failed: $reason"))
                recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel failed: $reason")
                handleSecondaryRecoveryEffect(effect)
            }

            override fun onDisconnect() {
                // The library fires this asynchronously after an
                // explicit disconnect: teardown (ignored via
                // `stopping`) or the EXPIRED close above (already
                // failed). Anything else is an unexpected drop.
                if (!secondaryCallbackRouter.onDisconnect(token, stopping)) return
                if (secondaryFailed || stopping) return
                failSecondaryOutput("disconnected")
            }

            override fun onAuthError() {
                if (!secondaryCallbackRouter.onAuthError(token)) return
                recordDiagnostic(DiagnosticEventId.SECONDARY_FAILED, "$secondaryLabel key refused")
                failSecondaryOutput("stream key refused")
            }

            override fun onAuthSuccess() {
                if (!secondaryCallbackRouter.onAuthSuccess(token, stopping)) return
                secondaryDetail = "key accepted"
                recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel key accepted")
                update(currentMessage)
            }

            override fun onNewBitrate(bitrate: Long) {
                when (val routing = secondaryCallbackRouter.onNewBitrate(
                    token, bitrate, stopping, secondaryConfirmed
                )) {
                    BitrateRouting.None -> { }
                    BitrateRouting.Zero -> {
                        secondaryBitrate = 0L
                        secondaryLastPositiveBitrateAt = 0L
                        if (!secondaryConfirmed) {
                            secondaryDetail = "connected • waiting for frames"
                            update(currentMessage)
                        }
                    }
                    is BitrateRouting.Positive -> {
                        secondaryBitrate = routing.bitrate
                        secondaryLastPositiveBitrateAt = SystemClock.elapsedRealtime()
                        // Audio-inclusive bitrate is telemetry, not video readiness.
                    }
                }
            }
        }
    }

    /** Secondary recovery effects: publish retries, fail the output — never stop. */
    private fun handleSecondaryRecoveryEffect(effect: RecoveryEffect) {
        when (effect) {
            is RecoveryEffect.Publish -> {
                secondaryBitrate = 0L
                secondaryLastPositiveBitrateAt = 0L
                val attempt = secondaryRecoveryDriver.state.attemptsUsed + 1
                secondaryDetail = "retry $attempt of ${StreamConnectionPolicy.MAX_ATTEMPTS}"
                recordDiagnostic(DiagnosticEventId.RETRY_SCHEDULED,
                    "$secondaryLabel attempt $attempt of ${StreamConnectionPolicy.MAX_ATTEMPTS} " +
                        "in ${StreamConnectionPolicy.retryDelayMs(attempt)}ms")
                update(currentMessage)
            }
            is RecoveryEffect.Stop -> failSecondaryOutput(effect.message)
            RecoveryEffect.None -> { }
        }
    }

    /** True when the secondary can still carry (or join) the session. */
    private fun secondaryKeepsSession(): Boolean {
        return !secondaryStreamUrl.isNullOrBlank() && !secondaryFailed && !stopping
    }

    /** True when any extra output can still carry (or join) the session. */
    private fun extrasKeepSession(): Boolean {
        if (stopping) return false
        return extraSlots.any { !it.failed }
    }

    /** True when any non-primary output keeps the session alive. */
    private fun anyOutputKeepsSession(): Boolean {
        return secondaryKeepsSession() || extrasKeepSession()
    }

    /** Survivor named by failover lines (secondary wins ties). */
    private fun continuationLabel(): String {
        if (secondaryKeepsSession()) return secondaryLabel
        return extraSlots.firstOrNull { !it.failed }?.label ?: primaryLabel
    }

    /** Aggregate confirmation: any output's first frames. */
    private fun recomputeAggregate() {
        streamingConfirmed = primaryConfirmed || secondaryConfirmed ||
            extraSlots.any { it.confirmed }
    }

    /** Called on the service owner after the input and render owner are committed. */
    private fun bindSharedAudioEvidence(stream: MultiRtmpStream, video: VideoSource?, audio: AudioSource?) {
        sharedAudioEvidence.invalidate()
        stream.resetAudioProgressObservation()
        if (video is com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource && audio != null)
            sharedAudioEvidence.bind(video, audio)
    }

    /** Independent local AAC and video socket evidence for every shared destination.
     * Neither these observations nor the video projection prove playback. */
    private fun sharedOutputStatus(base: OutputAggregate.OutputStatus, slot: Int): OutputAggregate.OutputStatus {
        val socketNow = SystemClock.elapsedRealtime()
        val stream = display
        val delivery = stream?.deliverySnapshot(slot)
        val localMatch = stream?.codecSocketMatch(slot, delivery, socketNow)
        val lineageMatch = stream?.videoLineageMatch(slot, delivery, socketNow)
        val audioMatch = stream?.audioSocketMatch(slot, delivery, socketNow)
        val current = stream != null && display === stream && !stopping
        val captureRunning = current && activeVideoSource?.isRunning() == true
        val acceptedDelivery = if (current) delivery else null
        return SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery,
            if (current) localMatch else null, true, sharedAudioEvidence.snapshot(),
            if (current) audioMatch else null, slot, SystemClock.elapsedRealtime(), socketNow,
            if (current) lineageMatch else null, captureRunning).output
    }

    private fun sharedOutputAssessment(
        base: OutputAggregate.OutputStatus,
        slot: Int,
        elapsedNow: Long = SystemClock.elapsedRealtime()
    ): SessionMediaAssessment.Result {
        val socketNow = SystemClock.elapsedRealtime()
        val stream = display
        val delivery = stream?.deliverySnapshot(slot)
        val localMatch = stream?.codecSocketMatch(slot, delivery, socketNow)
        val lineageMatch = stream?.videoLineageMatch(slot, delivery, socketNow)
        val audioMatch = stream?.audioSocketMatch(slot, delivery, socketNow)
        val current = stream != null && display === stream && !stopping
        val captureRunning = current && activeVideoSource?.isRunning() == true
        val acceptedDelivery = if (current) delivery else null
        return SessionMediaAssessment.shared(base, captureState.phase, acceptedDelivery,
            if (current) localMatch else null, true, sharedAudioEvidence.snapshot(),
            if (current) audioMatch else null, slot, elapsedNow, socketNow,
            if (current) lineageMatch else null, captureRunning)
    }

    private fun sharedDestinationsMediaReady(
        stream: MultiRtmpStream,
        source: VideoSource? = activeVideoSource,
        elapsedNow: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        if (stopping || display !== stream || activeDualEngine != null ||
            source == null || activeVideoSource !== source || !source.isRunning() ||
            captureState.phase != CapturePhase.ACTIVE) return false
        fun members(): List<EncoderGroupMembershipFence.Member<Int>>? {
            if (stopping || display !== stream || activeVideoSource !== source || !source.isRunning()) return null
            val list = mutableListOf<EncoderGroupMembershipFence.Member<Int>>()
            if (!primaryFailed) {
                val gen = stream.deliveryReadinessSnapshot(0)?.generation ?: return null
                if (!primaryConfirmed || recoveryDriver.state.phase == StreamPhase.RECONNECTING || gen <= 0L) return null
                list += EncoderGroupMembershipFence.Member("slot-0", 0, gen)
            }
            if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed) {
                val gen = stream.deliveryReadinessSnapshot(1)?.generation ?: return null
                if (!secondaryConfirmed || secondaryRecoveryDriver.state.phase == StreamPhase.RECONNECTING || gen <= 0L) return null
                list += EncoderGroupMembershipFence.Member("slot-1", 1, gen)
            }
            for (extra in extraSlots) {
                if (!extra.failed) {
                    val slot = extra.index + 2
                    val gen = stream.deliveryReadinessSnapshot(slot)?.generation ?: return null
                    if (extra.status().state != OutputAggregate.OutputState.LIVE || gen <= 0L) return null
                    list += EncoderGroupMembershipFence.Member("slot-$slot", slot, gen)
                }
            }
            return list
        }
        val verifiedSlots = mutableSetOf<String>()
        val allReady = EncoderGroupMediaAssessment.ready(::members) { member ->
            val slot = member.owner
            val base = OutputAggregate.OutputStatus("slot-$slot", OutputAggregate.OutputState.LIVE)
            val assessed = sharedOutputAssessment(base, slot, elapsedNow)
            val ok = assessed.directMediaReady && stream.deliveryReadinessSnapshot(slot)?.generation == member.generation
            if (ok) verifiedSlots += member.id
            ok
        }
        val requiredSlots = members()?.map { it.id }?.toSet().orEmpty()
        if (requiredSlots.isNotEmpty() && captureState.awaitingDownstreamProof) {
            val nextCaptureState = CaptureSessionPolicy.onDownstreamMediaVerified(captureState, verifiedSlots, requiredSlots)
            if (!nextCaptureState.awaitingDownstreamProof && nextCaptureState.phase == CapturePhase.ACTIVE) {
                recordDiagnostic("DOWNSTREAM_RECOVERY_VERIFIED", "generation=${nextCaptureState.captureGeneration} destinations=${verifiedSlots.size}/${requiredSlots.size}")
            }
            captureState = nextCaptureState
        }
        return allReady
    }

    /** Extra output statuses for the N-output aggregate. */
    private fun extraOutputStatuses(): List<OutputAggregate.OutputStatus> {
        return extraSlots.map {
            try {
                sharedOutputStatus(
                    it.status().copy(providerIdentity = RtmpProviderResolver.fromServerUrl(it.url)),
                    it.index + 2
                )
            } catch (_: Exception) {
                OutputAggregate.OutputStatus(
                    it.label,
                    OutputAggregate.OutputState.FAILED,
                    providerIdentity = RtmpProviderResolver.fromServerUrl(it.url)
                )
            }
        }
    }

    /** First sentence, capped — long terminal messages stay readable inline. */
    private fun shortReason(message: String): String {
        val flat = sanitizeDiagnosticText(message).replace('\n', ' ').trim()
        if (flat.isEmpty()) return "connection failed"
        val first = flat.split(". ").firstOrNull()?.trim().orEmpty()
        val picked = if (first.isEmpty()) flat else first
        return if (picked.length <= 90) picked else picked.take(90) + "…"
    }

    private fun primaryOutputStatus(): OutputAggregate.OutputStatus {
        val state = when {
            primaryFailed -> OutputAggregate.OutputState.FAILED
            stopping -> OutputAggregate.OutputState.STOPPED
            recoveryDriver.state.phase == StreamPhase.RECONNECTING ->
                OutputAggregate.OutputState.RECONNECTING
            primaryConfirmed -> OutputAggregate.OutputState.LIVE
            display == null && !primaryFailed -> OutputAggregate.OutputState.IDLE
            else -> OutputAggregate.OutputState.CONNECTING
        }
        val detail = when {
            primaryFailed -> primaryFailureDetail
            state == OutputAggregate.OutputState.RECONNECTING ->
                "retry ${recoveryDriver.state.attemptsUsed + 1} of ${StreamConnectionPolicy.MAX_ATTEMPTS}"
            else -> ""
        }
        return sharedOutputStatus(OutputAggregate.OutputStatus(
            label = primaryLabel,
            state = state,
            bitrateBps = if (primaryConfirmed) lastBitrate else 0L,
            health = healthMonitor.state,
            reconnects = recoveryDriver.state.attemptsUsed,
            detail = detail,
            providerIdentity = primaryProviderIdentity
        ), 0)
    }

    private fun secondaryOutputStatus(): OutputAggregate.OutputStatus {
        if (secondaryStreamUrl.isNullOrBlank()) {
            return OutputAggregate.OutputStatus(secondaryLabel, OutputAggregate.OutputState.IDLE)
        }
        val state = when {
            secondaryFailed -> OutputAggregate.OutputState.FAILED
            stopping -> OutputAggregate.OutputState.STOPPED
            secondaryRecoveryDriver.state.phase == StreamPhase.RECONNECTING ->
                OutputAggregate.OutputState.RECONNECTING
            secondaryConfirmed -> OutputAggregate.OutputState.LIVE
            else -> OutputAggregate.OutputState.CONNECTING
        }
        val detail = when {
            secondaryFailed -> secondaryFailureDetail
            state == OutputAggregate.OutputState.RECONNECTING ||
                state == OutputAggregate.OutputState.CONNECTING -> secondaryDetail
            else -> ""
        }
        return sharedOutputStatus(OutputAggregate.OutputStatus(
            label = secondaryLabel,
            state = state,
            bitrateBps = if (secondaryConfirmed) secondaryBitrate else 0L,
            health = secondaryHealthMonitor.state,
            reconnects = secondaryRecoveryDriver.state.attemptsUsed,
            detail = detail,
            providerIdentity = secondaryProviderIdentity
        ), 1)
    }

    /**
     * Fail the PRIMARY while another output keeps the session (every
     * call site guards with [anyOutputKeepsSession]). Loud, never
     * silent: the aggregate republishes with the failure named, the
     * budget stays spent (no zombie retries), and the dead socket is
     * left alone (failed connects leave no live socket behind).
     */
    private fun failPrimaryOutput(message: String) {
        if (primaryFailed) return
        primaryFailed = true
        primaryFailureDetail = shortReason(message)
        primaryConfirmed = false
        lastBitrate = 0L
        recomputeAggregate()
        recoveryDriver.onStop()
        val survivor = continuationLabel()
        recordDiagnostic(DiagnosticEventId.PRIMARY_FAILED, "$primaryLabel: $message")
        Log.e(TAG, sanitizeDiagnosticText("Primary output failed; continuing on $survivor: $message"))
        update("$primaryLabel output failed (${primaryFailureDetail}). Continuing on $survivor.")
    }

    /**
     * Fail the SECONDARY (any terminal secondary event). Loud: the
     * aggregate republishes with the failure named. Ends the session
     * only when nothing live-capable remains (single-output callers
     * never reach here — the secondary is unconfigured there).
     */
    private fun failSecondaryOutput(message: String) {
        if (secondaryFailed) return
        secondaryFailed = true
        secondaryFailureDetail = shortReason(message)
        secondaryConfirmed = false
        secondaryBitrate = 0L
        secondaryLastPositiveBitrateAt = 0L
        secondaryDetail = ""
        recomputeAggregate()
        secondaryRecoveryDriver.onStop()
        handler.removeCallbacks(secondaryReconnectRunnable)
        recordDiagnostic(DiagnosticEventId.SECONDARY_FAILED, "$secondaryLabel: $message")
        Log.e(TAG, "Secondary output failed: " + sanitizeDiagnosticText(message))
        val extras = listOf(secondaryOutputStatus()) + extraOutputStatuses()
        if (OutputAggregate.sessionExhaustedAll(primaryOutputStatus(), extras)) {
            stopBroadcast("$secondaryLabel output failed (${secondaryFailureDetail}). " +
                "No live output remains — tap GO LIVE for a fresh session.")
        } else {
            val survivor = if (!primaryFailed) primaryLabel
                else extraSlots.firstOrNull { !it.failed }?.label ?: primaryLabel
            update("$secondaryLabel output failed (${secondaryFailureDetail}). Continuing on $survivor.")
        }
    }

    /** Polled even before LIVE, using each transport's current generation. */
    private fun confirmSharedVideoWrites(stream: MultiRtmpStream) {
        if (stopping || display !== stream) return
        val now = SystemClock.elapsedRealtime() // DeliveryStats uses the same elapsedRealtime clock.
        val hadConfirmedOutput = streamingConfirmed
        if (!primaryFailed && !primaryConfirmed &&
            SharedOutputReadiness.ready(stream.deliveryReadinessSnapshot(0), now) &&
            callbackRouter.onVideoConfirmed(activeSessionToken, stopping)) {
            primaryConfirmed = true
            recomputeAggregate()
            maybeFireLiveTransition()
            handler.removeCallbacks(startupTimeout)
            recordDiagnostic(DiagnosticEventId.STREAM_CONFIRMED,
                "local AVC configuration and keyframe written; receiver unverified")
            update(if (CaptureSessionPolicy.isInterrupted(captureState.phase)) currentMessage
                else "LIVE • Sending video (receiver unverified)")
            maybeRestoreOverlayOnConfirm()
        }
        if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed && !secondaryConfirmed &&
            SharedOutputReadiness.ready(stream.deliveryReadinessSnapshot(1), now) &&
            secondaryCallbackRouter.onVideoConfirmed(secondarySessionToken, stopping)) {
            confirmSecondaryOutput("local AVC configuration and keyframe written; receiver unverified")
        }
        for (slot in extraSlots) {
            slot.onVideoEvidence(SharedOutputReadiness.ready(stream.deliveryReadinessSnapshot(slot.index + 2), now))
        }
        if (!hadConfirmedOutput && streamingConfirmed) {
            handler.removeCallbacks(streamHealthWatchdog)
            handler.postDelayed(streamHealthWatchdog, STREAM_HEALTH_CHECK_INTERVAL_MS)
        }
    }

    /** Local configuration and keyframe socket writes, not receiver playback. */
    private fun confirmSecondaryOutput(how: String) {
        if (secondaryConfirmed || secondaryFailed) return
        secondaryConfirmed = true
        secondaryRecoveredAwaitingVideo = false
        secondaryDetail = ""
        secondaryStartupDeadlineMs = 0L
        recomputeAggregate()
        maybeFireLiveTransition()
        recordDiagnostic(DiagnosticEventId.SECONDARY_CONFIRMED, "$secondaryLabel first frames ($how)")
        update(currentMessage)
        maybeRestoreOverlayOnConfirm()
    }

    /**
     * First-confirmed overlay restore (once per session, whichever
     * output confirms first — primary, secondary, or extra). The
     * compact dashboard is the multistream truth; a dismissed bubble
     * stays dismissed, and a denied overlay permission retries on the
     * next confirmation instead of giving up.
     */
    private fun maybeRestoreOverlayOnConfirm() {
        if (!streamingConfirmed || overlayRestoredOnConfirm) return
        if (!Settings.canDrawOverlays(this)) return
        val dismissed = try {
            getSharedPreferences("mgs_preferences", MODE_PRIVATE).getBoolean(
                com.jubersaleem.mobilegamingstreamer.overlay.FloatingControlService.KEY_BUBBLE_DISMISSED,
                false
            )
        } catch (_: Exception) {
            false
        }
        if (dismissed) return
        overlayRestoredOnConfirm = true
        try {
            startService(
                Intent(
                    this,
                    com.jubersaleem.mobilegamingstreamer.overlay.FloatingControlService::class.java
                )
            )
        } catch (_: Exception) {
        }
    }

    /**
     * Secondary startup bound: a handshake that produces neither a
     * callback nor bytes within the startup window routes through
     * the secondary driver, so the bounded retry budget (not hope)
     * governs the recovery.
     */
    private fun checkSecondaryStartupBound(nowMs: Long) {
        if (secondaryStreamUrl.isNullOrBlank() || secondaryConfirmed || secondaryFailed) return
        if (secondaryStartupDeadlineMs <= 0L || nowMs < secondaryStartupDeadlineMs) return
        if (secondaryRecoveryDriver.state.phase == StreamPhase.RECONNECTING) return
        secondaryStartupDeadlineMs = 0L
        if (secondaryRecoveredAwaitingVideo) {
            failSecondaryOutput("reconnected socket did not send video within the startup window")
            try { display?.stopSecondaryStream() } catch (_: Exception) { }
            return
        }
        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel startup timeout; driving retry")
        handleSecondaryRecoveryEffect(
            secondaryRecoveryDriver.onConnectionFailed(
                "secondary startup timeout", stopping, display != null, nowMs
            )
        )
    }

    /**
     * Secondary observational sampling (same tick, same monitor
     * math as the primary). Bytes may be audio; current-generation AVC
     * write evidence is evaluated separately on the heartbeat.
     */
    private fun sampleSecondaryHealth() {
        val stream = display ?: return
        if (secondaryStreamUrl.isNullOrBlank() || secondaryFailed) return
        val previous = secondaryHealthMonitor.state
        val sample = try {
            val client = stream.getSecondaryStreamClient()
            val generation = stream.deliveryReadinessSnapshot(1)?.generation ?: return
            val videoVerdict = observeSharedVideoStall(1, secondaryVideoStall, SystemClock.elapsedRealtime(), false)
            val observed = StreamHealthSample(
                nowMs = SystemClock.elapsedRealtime(),
                bitrateBps = secondaryBitrate,
                bytesSendTotal = client.getBytesSend(),
                sentVideoTotal = client.getSentVideoFrames(),
                sentAudioTotal = client.getSentAudioFrames(),
                droppedVideoTotal = client.getDroppedVideoFrames(),
                droppedAudioTotal = client.getDroppedAudioFrames(),
                queueItems = client.getItemsInCache(),
                queueBytesOut = client.getQueueBytesOut(),
                congested = try {
                    client.hasCongestion()
                } catch (_: Exception) {
                    false
                },
                lastPositiveBitrateMs = secondaryLastPositiveBitrateAt,
                lastEncoderFpsMs = lastPositiveFpsAt,
                recovering = secondaryRecoveryDriver.state.phase == StreamPhase.RECONNECTING,
                transportGeneration = generation,
                videoStallVerdict = videoVerdict
            )
            if (stream.deliveryReadinessSnapshot(1)?.generation != generation) return
            observed
        } catch (_: Exception) {
            return
        }
        val next = secondaryHealthMonitor.onSample(sample)
        if (next != previous) {
            Log.i(TAG, "Secondary health: $previous -> $next")
            recordDiagnostic(DiagnosticEventId.HEALTH_TRANSITION, "$secondaryLabel: $previous -> $next")
        }
    }

    private fun sharedNetworkDestinations(): List<SharedNetworkHealth.Destination> = buildList {
        val stream = display
        // DeliveryStats uses elapsedRealtime; take the timestamp before snapshots so a
        // concurrent later publication/write is conservatively deferred a tick.
        val now = SystemClock.elapsedRealtime()
        val primary = stream?.deliveryReadinessSnapshot(0)
        val secondary = stream?.deliveryReadinessSnapshot(1)
        val primaryGeneration = primary?.generation
        val secondaryGeneration = secondary?.generation
        if (!primaryFailed) add(SharedOutputReadiness.constrain(SharedNetworkHealth.Destination(0, primaryConfirmed &&
            recoveryDriver.state.phase != StreamPhase.RECONNECTING && primaryGeneration != null &&
            primaryGeneration == healthMonitor.sampledTransportGeneration, healthMonitor.state,
            healthMonitor.lastSampleAtMs, healthMonitor.queuePressure, healthMonitor.socketWriteBps,
            healthMonitor.sampledTransportGeneration, primaryGeneration), primary, now))
        if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed) add(SharedOutputReadiness.constrain(SharedNetworkHealth.Destination(1,
            secondaryConfirmed && secondaryRecoveryDriver.state.phase != StreamPhase.RECONNECTING &&
            secondaryGeneration != null && secondaryGeneration == secondaryHealthMonitor.sampledTransportGeneration,
            secondaryHealthMonitor.state, secondaryHealthMonitor.lastSampleAtMs, secondaryHealthMonitor.queuePressure,
            secondaryHealthMonitor.socketWriteBps, secondaryHealthMonitor.sampledTransportGeneration, secondaryGeneration), secondary, now))
        extraSlots.forEachIndexed { index, slot ->
            if (!slot.failed) {
                val snapshot = stream?.deliveryReadinessSnapshot(slot.index + 2)
                add(SharedOutputReadiness.constrain(slot.sharedNetworkEvidence(index + 2,
                    snapshot?.generation, requireGeneration = true), snapshot, now))
            }
        }
    }

    /**
     * N6 governor tick (runs on the existing watchdog cadence — no
     * new loop). Feeds primary delivery evidence to the policy and
     * applies one gradual step at most. A step refreshes the
     * published line WITHOUT changing its text (no status flap);
     * the proof travels via the ABR extras + diagnostics.
     */
    private fun tickGovernor(nowMs: Long) {
        val stream = display ?: return
        if (appliedBitrateBps <= 0 || requestedBitrateBps <= 0) return
        val encodedWindow = stream.sampleEncodedOutput(nowMs)
        if (encodedWindow != null) ThermalWorkloadMonitor.asi.observeEncodedOutput("shared", encodedWindow)
        else ThermalWorkloadMonitor.asi.observeEncodedOutputTick("shared")
        // This legacy counter may be unavailable when the primary failed;
        // actual decisions below use per-destination measured windows instead.
        val bytes = try { stream.getStreamClient().getBytesSend() } catch (_: Exception) { 0L }
        val range = BitratePolicy.rangeFor(activeProfileQuality, activeProfileFps)
        val requested = requestedBitrateBps
        // Shared video changes affect every still-active transport. Never infer a
        // healthy common path from the primary alone; stale/connecting/reconnecting
        // destinations block increases, while confirmed pressure is retained locally.
        val destinations = sharedNetworkDestinations()
        val sharedHealth = SharedMediaEvidence.constrainIncrease(
            SharedNetworkHealth.assess(nowMs, destinations),
            sharedDestinationsMediaReady(stream, activeVideoSource, nowMs)
        )
        // Diagnose a pressured output with its own measured socket window, not
        // the unrelated primary's bytes. Recovery needs every active output's
        // fresh rate and remains subject to the shared-health gate.
        val writeRate = if (sharedHealth.freshQueuePressure) sharedHealth.pressuredWriteBps else sharedHealth.slowestWriteBps
        val writeSlot = if (sharedHealth.freshQueuePressure) sharedHealth.pressuredSlot else sharedHealth.slowestSlot
        val valid = destinations.any { it.ready } && writeRate != null &&
            !CaptureSessionPolicy.isInterrupted(captureState.phase) &&
            captureState.phase != CapturePhase.RECOVERING && SharedNetworkHealth.codecProgress(nowMs, encodedWindow)
        val asi = ThermalWorkloadMonitor.asi
        val evaluation = try {
            asi.evaluateNetwork(SustainableAbrPolicy.Sample(nowMs, bytes, appliedBitrateBps,
                requested, range.minBps, valid, sharedHealth.freshQueuePressure, writeRate, writeSlot), activeProfileQuality, activeProfileFps,
                abrEnabled, sharedHealth)
        } catch (_: Exception) { return }
        val plan = evaluation.plan
        val reason = evaluation.proposalReason
        val command = plan.bitrate?.commandedBps
        if (command != null) {
            val previous = appliedBitrateBps
            val commandId = plan.bitrate?.commandId
            val submitted = commandId?.let { id ->
                asi.executeBitrate(SystemClock.elapsedRealtime(), "shared", id, clock = { SystemClock.elapsedRealtime() },
                    validate = {
                        val checkedAt = SystemClock.elapsedRealtime()
                        val latest = SharedMediaEvidence.constrainIncrease(
                            SharedNetworkHealth.assess(checkedAt, sharedNetworkDestinations()),
                            sharedDestinationsMediaReady(stream, activeVideoSource, checkedAt)
                        )
                        val trialRollback = asi.isBitrateTrialRollbackPending("shared")
                        display === stream && !stopping && !CaptureSessionPolicy.isInterrupted(captureState.phase) &&
                            appliedBitrateBps == previous && requestedBitrateBps == requested && abrEnabled &&
                            latest.memberSlots == sharedHealth.memberSlots &&
                            latest.memberGenerations == sharedHealth.memberGenerations &&
                            if (command < previous && trialRollback) true
                            else if (command < previous) latest.allFreshQueuePressure &&
                                latest.pressuredSlot == sharedHealth.pressuredSlot &&
                                latest.pressuredWriteBps?.let { it < previous * 0.85 } == true
                            else latest.healthy && !latest.freshQueuePressure &&
                                latest.slowestSlot == sharedHealth.slowestSlot &&
                                latest.slowestWriteBps?.let { it >= previous * 0.90 } == true
                    }) { target -> applyEncoderBitrate(target, manual = false) }
            } == true
            abrLastProof = if (submitted) "shared encoder auto ${previous / 1000}→${command / 1000} kbps · affects all destinations · $reason (setter returned; output unverified)"
                else commandId?.let { asi.failedBitrateMessage("shared", it) }
                    ?: "Automatic bitrate adjustment has no command identity; no target submitted"
            if (submitted) recordDiagnostic(DiagnosticEventId.ABR_ADJUSTED, abrLastProof)
            abrLastProofMs = nowMs
            update(currentMessage)
        } else if (plan.bitrate?.result == "REJECTED") {
            abrLastProof = plan.bitrate.reason
            abrLastProofMs = nowMs
            update(currentMessage)
        }
    }

    /**
     * H8 live scene switch (main thread — commands already serialize).
     * [newConfig] is the requested scene encoding, absent/null = "no
     * scene". The planner decides; this executes: IN_PLACE rebuilds
     * overlays inside the running scene source, swaps go through the
     * library `changeVideoSource` (its failure path restarts the old
     * source automatically — verified in RootEncoder 2.8.1
     * `StreamBase`). Capture, the encoder, RTMP, and audio are never
     * touched here: no `prepare`, no `release`, no projection handling.
     * [startId] is the `onStartCommand` id when delivered via
     * `startService` (null from the command receiver): with no session
     * the service stops itself instead of idling.
     */
    internal fun executeVideoProfileTransaction(
        groupId: String,
        requestedProfile: DestinationProfile,
        nowMs: Long = SystemClock.elapsedRealtime()
    ): MediaGraphTransaction.Record? {
        val engine = activeDualEngine
        if (engine != null) {
            return engine.executeVideoProfileTransaction(groupId, requestedProfile, nowMs)
        }
        val stream = display ?: return null
        if (stopping || groupId != "shared") return null
        val res = stream.currentVideoResolution()
        val destIds = buildSet {
            if (!primaryFailed) add("slot-0")
            if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed) add("slot-1")
            for (extra in extraSlots) if (!extra.failed) add("slot-${extra.index + 2}")
        }.ifEmpty { setOf("slot-0") }
        val currentFps = appliedForceRenderFps.takeIf { it > 0 } ?: activeProfileFps
        val currentBps = appliedBitrateBps.takeIf { it > 0 } ?: requestedBitrateBps
        val currentSpec = MediaGraphTransaction.Spec(
            groupId = "shared",
            width = res.width,
            height = res.height,
            fps = currentFps,
            bitrateBps = currentBps,
            destinationIds = destIds
        )
        val (targetW, targetH) = requestedProfile.dimensions()
        val targetRange = BitratePolicy.rangeFor(requestedProfile.quality, requestedProfile.fps)
        val targetBps = if (requestedProfile.videoBitrateKbps > 0) {
            (requestedProfile.videoBitrateKbps * 1_000).coerceIn(targetRange.minBps, requestedBitrateBps.coerceAtLeast(targetRange.minBps))
        } else {
            targetRange.defaultBps.coerceIn(targetRange.minBps, requestedBitrateBps.coerceAtLeast(targetRange.minBps))
        }
        val requestedSpec = currentSpec.copy(
            width = targetW,
            height = targetH,
            fps = requestedProfile.fps,
            bitrateBps = targetBps
        )
        val constraints = MediaGraphTransaction.Constraints(
            architecture = MediaGraphTransaction.Architecture.SHARED_ROOTENCODER,
            manualCeilingBps = requestedBitrateBps.coerceAtLeast(targetRange.minBps),
            minBitrateBps = targetRange.minBps,
            manualCeilingFps = activeProfileFps
        )
        val tx = MediaGraphTransaction(ThermalWorkloadMonitor.currentSessionId())
        val record = tx.execute(
            nowMs = nowMs,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            current = currentSpec,
            requested = requestedSpec,
            constraints = constraints,
            hooks = object : MediaGraphTransaction.Hooks<Unit> {
                override fun currentFence(): MediaGraphTransaction.Fence? = null
                override fun prepareCandidate(requested: MediaGraphTransaction.Spec): Unit? = null
                override fun switchToCandidate(candidate: Unit, requested: MediaGraphTransaction.Spec): Boolean = false
                override fun readbackApplied(): MediaGraphTransaction.Spec? = currentSpec
                override fun rollbackToPrior(prior: MediaGraphTransaction.Spec, candidate: Unit?): Boolean = true
                override fun readbackRestored(): MediaGraphTransaction.Spec? = currentSpec
            }
        )
        ThermalWorkloadMonitor.asi.observeMediaTransaction(
            now = nowMs,
            id = record.id,
            groupId = "shared",
            state = record.state.name,
            detail = record.reason
        )
        if (record.state == MediaGraphTransaction.State.REJECTED_UNSUPPORTED) {
            // Do not bypass executeBitrate's session, transport and output-evidence gates.
            // The existing shared network governor remains responsible for safe bitrate commands.
            abrLastProof = "Shared encoder resolution unchanged: ${record.reason}. Automatic bitrate remains evidence-gated."
            abrLastProofMs = nowMs
            recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                "component=shared_encoder stage=profile_step_down_rejected reason=shared_rootencoder_resolution_fixed")
        }
        return record
    }

    private fun updateScene(newConfig: String?, transitionExtra: String?, startId: Int?) {
        // Legacy pixel-scene intents must never replace the reference programme or consume another VD.
        if (display == null && activeDualEngine == null && startId != null) stopSelf(startId)
        update("Use Scene studio > Take to change the programme", delivery = DELIVERY_FAILED)
    }

    /** Re-evaluate the single-pass clarity contract after a live video-source swap
     * (e.g. silent SceneSource fallback to ScreenSource) so a grade installed for
     * the old source never double-sharpens the new compositor path. */
    private fun refreshVisualQuality() {
        try {
            val prefs = getSharedPreferences(VisualQualityPolicy.PREFS_NAME, MODE_PRIVATE)
            applyVisualQuality(
                prefs.getString(VisualQualityPolicy.KEY_MODE, null),
                prefs.getString(VisualQualityPolicy.KEY_CUSTOM, null)
            )
        } catch (_: Exception) {
        }
    }

    /**
     * Library source swap with retention. On success the new source is
     * retained (the old one was released by the library); on throw the
     * library already rolled back to the old running source, so only
     * the unused replacement is released and the retained source stays
     * untouched. Never throws outward.
     */
    private fun swapVideoSource(active: MultiRtmpStream, replacement: VideoSource) {
        // A library source swap may partially apply even if it throws.
        sharedAudioEvidence.invalidate()
        active.sharedVideoLineage.invalidateCaptureGeneration()
        (replacement as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.attachVideoLineage(active.sharedVideoLineage)
        try {
            active.changeVideoSource(replacement)
            activeVideoSource = replacement
            bindSharedAudioEvidence(active, replacement, activeAudioSource)
            refreshVisualQuality()
            update(BroadcastStatusMessages.SCENE_SWITCHED, delivery = DELIVERY_APPLIED)
        } catch (_: Exception) {
            try {
                replacement.release()
            } catch (_: Exception) {
            }
            Log.w(TAG, "live scene swap failed; previous source retained")
            update(BroadcastStatusMessages.SCENE_SWITCH_FAILED, delivery = DELIVERY_FAILED)
        }
    }

    /**
     * P0-C shared audio-source build (initial start + recovery attach).
     * Identical routing and gains at both call sites; recovery
     * re-resolves the input device instead of retaining a possibly
     * stale one, so a headset connected mid-interruption takes effect
     * on the next attach.
     */
    /** An audio source plus the mic-route inputs the start path logs. */
    private data class BuiltAudioSource(
        val source: AudioSource,
        val micSource: Int,
        val accessibilityConnected: Boolean
    )

    private fun buildAudioSource(projection: MediaProjection): BuiltAudioSource {
        val preferredInput = choosePreferredMicrophoneDevice()
        val accessibilityMicConnected = MgsMicAccessibilityService.instance != null &&
            MgsMicAccessibilityService.isEnabled(this)
        // Glip's observed source-selection pattern: DEFAULT with accessibility enabled
        // and the phone mic; VOICE_RECOGNITION for an external headset; MIC as fallback.
        val micSource = MicrophoneAudioSourcePolicy.select(
            accessibilityConnected = accessibilityMicConnected,
            externalInputConnected = preferredInput != null
        )
        Log.i(TAG, "Microphone route: accessibility=" + accessibilityMicConnected +
            " externalInput=" + (preferredInput != null) + " audioSource=" + micSource)
        // The audio route resolves per capture attach (initial start and
        // each recovery); a headset connected or removed mid-session takes
        // effect on the next attach.
        activeMicSource = if (activeAudioMode == AUDIO_MODE_GAME) AudioRouteLabels.SOURCE_NONE else micSource
        activeHeadset = preferredInput != null
        val built: AudioSource = when (activeAudioMode) {
            AUDIO_MODE_MIC -> ProcessedMixAudioSource(projection, false, micSource, { activeAudioMode })
                .apply { setPreferredDevice(preferredInput); setMicrophoneGain(1.0f) }
            AUDIO_MODE_GAME -> ObservedGameAudioSource(projection)
            AUDIO_MODE_NORMAL, AUDIO_MODE_BOTH -> ProcessedMixAudioSource(projection, true, micSource, { activeAudioMode })
                .apply { setPreferredDevice(preferredInput); setMicrophoneGain(1.0f); setPlaybackGain(1.0f) }
            else -> ProcessedMixAudioSource(projection, true, micSource, { activeAudioMode })
                .apply { setPreferredDevice(preferredInput); setMicrophoneGain(1.6f); setPlaybackGain(1.0f) }
        }
        return BuiltAudioSource(built, micSource, accessibilityMicConnected)
    }

    /** Reference programme source for initial capture and fresh-consent recovery.
     * Recovery retains the taken programme; it never loads a newer editor draft.
     * No legacy payload or raw-screen fallback can change the selected renderer.
     */
    private fun buildVideoSource(projection: MediaProjection): VideoSource {
        com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.beginProgramme(this, sharedCaptureProfile.sceneId)
        lateinit var source: com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource
        source = com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource(this, projection, sharedCaptureProfile) { failure ->
            handler.post {
                if (activeVideoSource === source && activeProjection === projection && !stopping)
                    interruptCaptureFrom("scene_" + failure.name.lowercase())
            }
        }
        source.onFreshCaptureFrame = {
            handler.post {
                if (CaptureCallbackGuard.isCurrent(source, activeVideoSource, stopping) &&
                    CaptureCallbackGuard.isCurrent(projection, activeProjection, stopping)) {
                    val advanced = CaptureSessionPolicy.onFramesResumed(captureState)
                    if (advanced != captureState) {
                        captureState = advanced
                        handler.removeCallbacks(reauthTimeout)
                        if (!primaryConfirmed && display != null) {
                            handler.removeCallbacks(startupTimeout)
                            handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
                        }
                        recordDiagnostic(DiagnosticEventId.CAPTURE_RECOVERED,
                            "fresh projection producer frame acquired; encoder and delivery unverified")
                        update("Screen capture resumed • verifying video output")
                    }
                }
            }
        }
        return source
    }

    /** Stop the dead shared producer without waiting on EGL from the service thread. */
    private fun stopInterruptedSharedSource() {
        sharedAudioEvidence.invalidate()
        display?.sharedVideoLineage?.invalidateCaptureGeneration()
        (activeVideoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.let { source ->
            try {
                source.stop()
                pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, source.releaseCompletion())
            } catch (error: Exception) {
                pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease,
                    java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
                Log.e(TAG, "Interrupted capture cleanup could not start: ${error.javaClass.simpleName}")
            }
        }
    }

    /**
     * P0-C capture interruption: the current session's projection ended
     * (closed single-app task, "Stop sharing", or genuine revocation —
     * Android reports no reason code). Releases ONLY the dead session's
     * capture resources (service callback + projection handle); the
     * MultiRtmpStream, encoder, RTMP socket, and audio pipeline are never
     * touched, `stopping` is never set, and no new broadcast session begins.
     * The dead video producer is stopped asynchronously while its programme
     * selection is retained. Reattachment waits for native cleanup.
     */
    private fun interruptCapture() = interruptCaptureFrom("android_projection_onStop")

    private fun interruptCaptureFrom(source: String) {
        AdaptiveWorkloadStore.retire()
        val next = CaptureSessionPolicy.onProjectionStopped(captureState)
        if (next == captureState) return
        captureState = next
        lastCaptureInterruptionSource = source.take(48).filter { it.isLetterOrDigit() || it in "_-.:" }
        handler.removeCallbacks(reauthTimeout)
        // Retain independent destinations, their encoders, and the audio
        // encoder. Only the projection display is detached on its GL owner.
        activeDualEngine?.let { pendingDualDetach = it.suspendCapture() }
        releaseProjection()
        stopInterruptedSharedSource()
        recordDiagnostic(DiagnosticEventId.CAPTURE_INTERRUPTED, "capture interrupted source=$source; app cleanup requested; broadcast retained")
        Log.i(TAG, "Capture interrupted source=$source; app cleanup requested; RTMP retained for reauthorization")
        update(CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE)
    }

    /** Fresh consent creates one new projection display on the retained GL
     * owner; no transport, encoder, session clock or destination is recreated. */
    private fun attachDualCapture(engine: DualOutputEngine, resultCode: Int, resultData: Intent?, sequence: Long) {
        if (sequence != dualAttachSequence) return
        val next = CaptureSessionPolicy.onReauthStarted(captureState)
        if (next == captureState || resultData == null || stopping || activeDualEngine !== engine) return
        val detach = pendingDualDetach
        if (detach != null && !detach.isDone) {
            // Keep the newly granted result until the old native owner actually
            // detaches. A newer request, denial, or stop invalidates this one.
            update("Finishing previous capture before reconnecting…")
            CaptureConsentWait.await(detach, CaptureSessionPolicy.REAUTH_TIMEOUT_MS,
                dispatch = { action -> handler.post { action() }; Unit },
                schedule = { delay, action -> handler.postDelayed({ action() }, delay); Unit },
                alive = { sequence == dualAttachSequence && activeDualEngine === engine && !stopping && pendingDualDetach === detach },
                successful = { it == true },
                ready = { attachDualCapture(engine, resultCode, resultData, sequence) },
                failed = {
                    dualAttachSequence += 1
                    update("Previous capture cleanup failed. Stop the broadcast before starting again.")
                },
                timedOut = {
                    dualAttachSequence += 1
                    update("Previous capture is still releasing. Reconnect screen capture again when it finishes.")
                })
            return
        }
        if (detach != null && (detach.isCompletedExceptionally || detach.isCancelled || detach.getNow(false) != true)) {
            update("Previous capture cleanup failed. Stop the broadcast before starting again.")
            return
        }
        pendingDualDetach = null
        captureState = next
        handler.removeCallbacks(reauthTimeout)
        handler.postDelayed(reauthTimeout, CaptureSessionPolicy.REAUTH_TIMEOUT_MS)
        update(CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE)
        val projection = try {
            getSystemService(MediaProjectionManager::class.java).getMediaProjection(resultCode, resultData)
        } catch (error: Exception) {
            Log.w(TAG, "dual reauthorization refused: " + error.javaClass.simpleName)
            null
        }
        if (projection == null) {
            failAttach("Android did not provide a MediaProjection session", null, null)
            return
        }
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                handler.post {
                    try {
                        if (activeDualEngine === engine &&
                            CaptureCallbackGuard.isCurrent(projection, activeProjection, stopping)) interruptCapture()
                    } catch (error: Throwable) {
                        Log.e(TAG, "dual capture stop handling failed; broadcast retained (" + error.javaClass.simpleName + ")")
                    }
                }
            }
        }
        try {
            projection.registerCallback(callback, handler)
            activeProjection = projection
            activeProjectionCallback = callback
            engine.attachCapture(projection).whenComplete { attached, error ->
                handler.post {
                    if (activeDualEngine !== engine || activeProjection !== projection || stopping) return@post
                    if (error != null || attached != true) {
                        pendingDualDetach = engine.suspendCapture()
                        failAttach("dual capture attachment failed", projection, null, callback)
                    } else if (activeAudioMode != AUDIO_MODE_MIC) {
                        restoreDualAudio(engine, projection)
                    }
                }
            }
        } catch (error: Throwable) {
            pendingDualDetach = engine.suspendCapture()
            failAttach("dual capture setup failed (${error.javaClass.simpleName})", projection, null, callback)
        }
    }

    /** The playback AudioRecord is bound to the old projection. Recreate only
     * the input on a worker; retain the AAC encoder and fence its PCM callbacks. */
    private fun restoreDualAudio(engine: DualOutputEngine, projection: MediaProjection, retries: Int = 3) {
        if (activeDualEngine !== engine || activeProjection !== projection || stopping) return
        val replacement = try { buildAudioSource(projection).source } catch (error: Throwable) {
            if (error is PlaybackCaptureBusyException && retries > 0) {
                handler.postDelayed({ restoreDualAudio(engine, projection, retries - 1) }, 500L)
                return
            }
            recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "dual audio input creation failed (${error.javaClass.simpleName})")
            update("Screen capture recovering; game audio input could not be restored.")
            return
        }
        try {
            // Apply privacy controls before the first PCM callback can start.
            val streamMuted = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).getBoolean(KEY_STREAM_AUDIO_MUTED, false)
            setAudioSourceMuted(replacement, streamMuted)
            setAudioSourceMicMuted(replacement, micMuted)
            pendingDualAudioSource = replacement
        } catch (error: Throwable) {
            try { replacement.release() } catch (_: Throwable) { }
            recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "dual audio mute preparation failed")
            update("Game audio could not be restored safely; check audio settings.")
            return
        }
        Thread({
            val restored = try { engine.replaceAudioSource(replacement, projection) } catch (_: Throwable) { false }
            handler.post {
                if (pendingDualAudioSource === replacement) pendingDualAudioSource = null
                if (activeDualEngine !== engine || activeProjection !== projection || stopping) return@post
                activeAudioSource = if (restored) replacement else null
                if (!restored) {
                    recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "dual audio input replacement failed")
                    update("Screen capture recovering; game audio input could not be restored.")
                }
            }
        }, "MGS-dual-audio-reattach").apply { isDaemon = true; start() }
    }

    private fun attachCapture(resultCode: Int, resultData: Intent?) {
        activeDualEngine?.let { engine ->
            dualAttachSequence += 1
            attachDualCapture(engine, resultCode, resultData, dualAttachSequence)
            return
        }
        val active = display
        if (active == null) {
            publishState(false, BroadcastStatusMessages.NO_ACTIVE_STREAM, 0L)
            return
        }
        sharedAttachSequence += 1
        attachSharedCapture(active, resultCode, resultData, sharedAttachSequence)
    }

    /**
     * P0-C reauthorization attach: a fresh consent result becomes the new
     * capture session WITHOUT touching the broadcast. No beginSession, no
     * encoder or socket work: a new projection + callback, a rebuilt video
     * source swapped through the library `changeVideoSource` (the same
     * seam as live scene switching), and — only when the audio mode
     * includes game playback — a rebuilt audio source through
     * `changeAudioSource`. MIC-only audio never died (its microphone leg
     * is projection-independent), so it is never swapped and never gaps.
     *
     * Source attachment leaves the phase at RECOVERING until a producer frame is
     * acquired; any failure releases the just-built capture resources,
     * retains the live broadcast and retreats to REAUTHORIZATION_REQUIRED.
     * The old video source is already stopped; audio and sockets remain.
     * P0-D: the sequence is Throwable-total
     * (tracked just-built resources + outer boundary) — an attach can
     * never crash the process that carries the live RTMP broadcast.
     */
    /** Keep an unused consent result while the old producer retires; do not
     * consume it until teardown succeeds. All continuations run on the service
     * handler and are fenced against newer consent, stop and session changes. */
    private fun attachSharedCapture(active: MultiRtmpStream, resultCode: Int, resultData: Intent?, sequence: Long) {
        if (sequence != sharedAttachSequence || stopping || display !== active || activeDualEngine != null) return
        val next = CaptureSessionPolicy.onReauthStarted(captureState)
        if (next == captureState || resultData == null) {
            Log.w(TAG, "capture reauth ignored (phase=${captureState.phase}, hasResult=${resultData != null})")
            return
        }
        val priorCleanup = pendingSharedRelease
        if (priorCleanup != null && !priorCleanup.isDone) {
            val session = activeSessionToken
            update("Finishing previous capture before reconnecting…")
            CaptureConsentWait.await(priorCleanup, CaptureSessionPolicy.REAUTH_TIMEOUT_MS,
                dispatch = { action -> handler.post { action() }; Unit },
                schedule = { delay, action -> handler.postDelayed({ action() }, delay); Unit },
                alive = { sequence == sharedAttachSequence && !stopping && display === active &&
                    activeSessionToken == session && pendingSharedRelease === priorCleanup },
                successful = { true },
                ready = { attachSharedCapture(active, resultCode, resultData, sequence) },
                failed = {
                    sharedAttachSequence += 1
                    update("Previous capture cleanup failed. Stop the broadcast before starting again.")
                },
                timedOut = {
                    sharedAttachSequence += 1
                    update("Previous capture is still releasing. Reconnect screen capture again when it finishes.")
                })
            return
        }
        if (priorCleanup != null && (priorCleanup.isCompletedExceptionally || priorCleanup.isCancelled)) {
            update("Previous capture cleanup failed. Stop the broadcast before starting again.")
            return
        }
        pendingSharedRelease = null
        captureState = next
        handler.removeCallbacks(reauthTimeout)
        handler.postDelayed(reauthTimeout, CaptureSessionPolicy.REAUTH_TIMEOUT_MS)
        recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTHORIZING, "fresh consent granted; attaching")
        update(CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE)
        // P0-D: this sequence is TOTAL — any throw (even an Error from
        // device-specific framework/library behavior) retreats through
        // failAttach instead of crashing the process, which would kill
        // the live RTMP broadcast. The tracked just-built resources are
        // cleaned up; audio and the socket stay live.
        var builtProjection: MediaProjection? = null
        var builtVideo: VideoSource? = null
        var builtCallback: MediaProjection.Callback? = null
        try {
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val newProjection = try {
                projectionManager.getMediaProjection(resultCode, resultData)
            } catch (error: Exception) {
                Log.w(TAG, sanitizeDiagnosticText("reauth projection request failed") + " (" + error.javaClass.simpleName + ")")
                null
            }
            if (newProjection == null) {
                failAttach("Android did not provide a MediaProjection session", null, null)
                return
            }
            builtProjection = newProjection
            // Same-session callback: the retained broadcast token is reused
            // (never beginSession), so stale-guard semantics and the RTMP
            // session identity survive recovery unchanged.
            val token = activeSessionToken
            val projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    handler.post {
                        try { // P0-D TOTAL
                            if (CaptureCallbackGuard.isCurrent(newProjection, activeProjection, stopping) &&
                                callbackRouter.onProjectionStop(token, display != null)) {
                                interruptCapture()
                            }
                        } catch (error: Throwable) {
                            Log.e(TAG, sanitizeDiagnosticText("capture stop handling failed; broadcast retained") + " (" + error.javaClass.simpleName + ")")
                        }
                    }
                }
            }
            val newVideo = buildVideoSource(newProjection)
            (newVideo as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.apply {
                attachVideoLineage(active.sharedVideoLineage)
                encodedFrameCount = { active.encodedFrameCount() }
                encodedOutputSnapshot = { active.encodedOutputSnapshot() }
                audioEvidence = { now -> sharedAudioEvidence.sample(this, now,
                    { input -> audioInputProgress(input, now) }, { active.sampleAudioProgress(now).state }) }
                destinationMediaReady = { now -> sharedDestinationsMediaReady(active, this, now) }
            }
            builtVideo = newVideo
            try {
                newProjection.registerCallback(projectionCallback, handler)
            } catch (error: Exception) {
                Log.w(TAG, sanitizeDiagnosticText("reauth callback registration failed") + " (" + error.javaClass.simpleName + ")")
                failAttach("projection callback registration failed", newProjection, newVideo)
                return
            }
            builtCallback = projectionCallback
            try {
                active.changeVideoSource(newVideo)
            } catch (error: Exception) {
                Log.w(TAG, sanitizeDiagnosticText("capture video swap failed; broadcast retained") + " (" + error.javaClass.simpleName + ")")
                failAttach("video source swap failed", newProjection, newVideo, projectionCallback)
                return
            }
            // RootEncoder 2.8.1 only starts a replacement when its previous
            // source reports running. The interrupted source was deliberately
            // stopped before this swap, so start the replacement explicitly.
            // Commit ownership first: if start throws, failAttach cleans this
            // exact source and projection, and later callbacks are identity-gated.
            activeProjection = newProjection
            activeProjectionCallback = projectionCallback
            activeVideoSource = newVideo
            refreshVisualQuality()
            // Projection-bound inputs remain unknown until their replacement commits.
            if (activeAudioMode == AUDIO_MODE_MIC) bindSharedAudioEvidence(active, newVideo, activeAudioSource)
            check(!newVideo.isRunning()) { "Unexpected running replacement capture source" }
            check(active.getGlInterface().isRunning()) { "Video renderer is not running" }
            newVideo.start(active.getGlInterface().getSurfaceTexture())
            if (activeAudioMode != AUDIO_MODE_MIC) restoreSharedAudio(active, newProjection)
        } catch (error: Throwable) {
            Log.w(TAG, sanitizeDiagnosticText("capture attach failed unexpectedly; broadcast retained") + " (" + error.javaClass.simpleName + ")")
            try {
                failAttach(
                    "unexpected attach failure (${error.javaClass.simpleName})",
                    builtProjection, builtVideo, builtCallback
                )
            } catch (_: Throwable) {
                // failAttach is built total (every resource call
                // isolated, policy pure, publishers guarded) — this is
                // the last-resort net so an attach can never crash the
                // broadcast.
                Log.e(TAG, "capture attach cleanup failed")
            }
        }
    }

    /** RootEncoder starts a replacement inside changeAudioSource. Keep this
     * on the service owner so mute/stop controls serialize with the swap; a
     * busy global library projection is retried only for the same session. */
    private fun restoreSharedAudio(active: MultiRtmpStream, projection: MediaProjection, retries: Int = 3) {
        if (display !== active || activeProjection !== projection || stopping || activeDualEngine != null) return
        val newAudio = try { buildAudioSource(projection).source } catch (error: Throwable) {
            if (error is PlaybackCaptureBusyException && retries > 0) {
                handler.postDelayed({ restoreSharedAudio(active, projection, retries - 1) }, 500L)
                return
            }
            recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "shared audio input creation failed")
            update("Screen capture recovering; audio input could not be restored. Check audio settings.")
            return
        }
        // Retire prior observations before the library may stop or replace input.
        sharedAudioEvidence.invalidate()
        try {
            AudioInputReplacement.replace(newAudio, prepare = { replacement ->
                val streamMuted = getSharedPreferences(STATE_PREFS, MODE_PRIVATE)
                    .getBoolean(KEY_STREAM_AUDIO_MUTED, false)
                setAudioSourceMuted(replacement, streamMuted)
                setAudioSourceMicMuted(replacement, micMuted)
            }, swap = { replacement -> active.changeAudioSource(replacement) }, cleanup = { replacement ->
                val steps = CleanupSteps()
                steps.attempt { replacement.stop() }
                steps.attempt { replacement.release() }
                steps.finish()
            })
            activeAudioSource = newAudio
            bindSharedAudioEvidence(active, activeVideoSource, newAudio)
        } catch (error: Throwable) {
            // The library may attempt rollback, but the previous projection-
            // bound recorder may be dead. Neither audibility nor continuity
            // follows from a failed swap.
            Log.w(TAG, "capture audio swap failed; audio continuity unverified (" + error.javaClass.simpleName + ")")
            recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "shared audio input replacement failed")
            update("Screen capture recovering; audio input could not be restored. Check audio settings.")
        }
    }

    /**
     * Attach-failure cleanup: releases ONLY the just-built projection,
     * callback, and replacement source; the previous sources, encoder,
     * socket, and audio chain are untouched and the broadcast stays up.
     */
    private fun failAttach(
        reason: String,
        newProjection: MediaProjection?,
        newVideo: VideoSource?,
        projectionCallback: MediaProjection.Callback? = null
    ) {
        sharedAudioEvidence.invalidate()
        handler.removeCallbacks(reauthTimeout)
        if (newProjection != null && activeProjection === newProjection) {
            activeProjection = null
            activeProjectionCallback = null
        }
        if (projectionCallback != null && newProjection != null) {
            try { newProjection.unregisterCallback(projectionCallback) } catch (_: Exception) { }
        }
        if (newProjection != null) {
            try { newProjection.stop() } catch (_: Exception) { }
        }
        if (newVideo != null) {
            try {
                newVideo.release()
                if (newVideo is com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)
                    pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, newVideo.releaseCompletion())
            } catch (error: Exception) {
                pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease,
                    java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
                Log.e(TAG, "Failed reauthorization cleanup could not start: ${error.javaClass.simpleName}")
            }
        }
        captureState = CaptureSessionPolicy.onReauthFailed(captureState)
        recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, reason)
        Log.w(TAG, sanitizeDiagnosticText("capture reauth failed ($reason); broadcast retained"))
        update(CaptureSessionPolicy.CAPTURE_REAUTH_FAILED_MESSAGE)
    }

    /**
     * P0-C: the user denied or cancelled the reauth consent. The
     * broadcast is untouched; the need for action sticks.
     */
    private fun denyCaptureReauth() {
        dualAttachSequence += 1
        sharedAttachSequence += 1
        val wasRecovering = captureState.phase == CapturePhase.RECOVERING
        val next = CaptureSessionPolicy.onConsentDenied(captureState)
        if (next == captureState) return
        captureState = next
        handler.removeCallbacks(reauthTimeout)
        if (wasRecovering) {
            activeDualEngine?.let { pendingDualDetach = it.suspendCapture() }
            releaseProjection()
            stopInterruptedSharedSource()
        }
        recordDiagnostic(DiagnosticEventId.CAPTURE_REAUTH_FAILED, "user denied reauthorization")
        update(CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE)
    }

    /** Minimal foreground promotion; deliberately no aggregate/prefs/codec work. */
    private fun promoteForStart(intent: Intent): Boolean {
        if (foregroundPromoted) return true
        return try {
            ensureChannel()
            val startup = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(com.jubersaleem.mobilegamingstreamer.R.drawable.ic_stat_mgs)
                .setContentTitle("Mobile Gaming Streamer")
                .setContentText("Preparing screen broadcast…")
                .setOngoing(true)
                .build()
            val audioMode = intent.getStringExtra(EXTRA_AUDIO_MODE) ?: AUDIO_MODE_BALANCED
            val reviewedPlan = DestinationPlanCodec.decode(intent.getStringExtra(EXTRA_OUTPUT_PLAN_V2)
                ?: intent.getStringExtra(EXTRA_OUTPUT_PLAN))
            val sceneIds = reviewedPlan?.entries?.map { it.sceneId } ?: listOf("")
            val cameraScene = sceneIds.any { id ->
                com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.reviewedScene(this, id)?.sources?.any {
                    it.visible && it.kind == com.arcstream.studio.ui.model.SceneSourceKind.CAMERA
                } == true
            }
            if (cameraScene && checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                throw IllegalStateException("Allow camera permission in Scene studio before broadcasting this scene")
            val cameraType = if (cameraScene && Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            startForeground(NOTIFICATION_ID, startup,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or cameraType or
                    (if (audioMode != AUDIO_MODE_GAME) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0))
            foregroundPromoted = true
            CrashCapture.crumb(this, "foreground promotion complete")
            true
        } catch (error: Exception) {
            CrashCapture.crumb(this, "foreground promotion failed: ${error.javaClass.simpleName}")
            publishState(false, "Unable to start foreground capture: ${error.javaClass.simpleName}. Check screen/audio/camera permissions.", 0L)
            stopSelf()
            false
        }
    }

    private var foregroundPromoted = false

    private fun startBroadcast(intent: Intent) {
        // Phase 08: a stale shared profile must never be reused by a new
        // session; the preflight re-mints it before any output joins.
        classicPlannedProfile = null
        // P2: a session-less STOP that raced this START vetoes it — the
        // user already cancelled, so no session may launch. Terminal
        // truth is published and the service leaves.
        if (stopLatch.consumeStart(SystemClock.elapsedRealtime())) {
            recordDiagnostic(DiagnosticEventId.STARTUP_CANCELLED, "START vetoed by a racing STOP")
            CrashCapture.crumb(this, "start vetoed by racing stop")
            publishState(false, BroadcastStatusMessages.STOPPED, 0L)
            stopSelf()
            return
        }
        // Single capture owner, checked BEFORE any session state is touched.
        // A duplicate START while a live broadcast holds the capture must not
        // replace or stop that session. A diagnostic capture holds no broadcast,
        // so that case is refused visibly, as the other refusals are.
        when (CaptureOwnership.gate.holder()) {
            null -> Unit
            CaptureOwner.BROADCAST -> {
                Log.w(TAG, "duplicate START refused: a broadcast already holds the screen capture")
                return
            }
            CaptureOwner.DESIGNER -> {
                stopBroadcast(BroadcastStatusMessages.UNABLE_TO_START_PREFIX +
                    "local scene preview still owns capture. Stop preview and grant fresh broadcast consent",
                    armStopLatch = false)
                return
            }
            CaptureOwner.DIAGNOSTIC -> {
                stopBroadcast(
                    BroadcastStatusMessages.UNABLE_TO_START_PREFIX +
                        "the screen capture test is running. Stop it, then start again",
                    armStopLatch = false
                )
                return
            }
        }
        val startupThermal = DeviceVitals.readThermalConstraints(this)
        ThermalWorkloadPolicy.startRefusal(startupThermal.thermalStatus, startupThermal)?.let { reason ->
            stopBroadcast(BroadcastStatusMessages.UNABLE_TO_START_PREFIX + reason, armStopLatch = false)
            return
        }
        val streamMode = StreamingMode.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_STREAMING_MODE) }
        manualWorkload = streamMode == null || streamMode == StreamingMode.CUSTOM
        ThermalWorkloadMonitor.beginSession(automaticWorkload = !manualWorkload)
        directCompletionGeneration.incrementAndGet()
        CrashCapture.crumb(this, "service start received")
        // Invalidate old ownership BEFORE releasing previous resources:
        // release() itself triggers an async library onDisconnect that must
        // not touch the session built below (both outputs).
        val sessionToken = callbackRouter.beginSession()
        secondarySessionToken = secondaryCallbackRouter.beginSession()
        // Retained: reauthorization reuses this token (no beginSession),
        // so the RTMP session identity survives capture recovery.
        activeSessionToken = sessionToken
        // H9 TIMER epoch: every startBroadcast is a new session.
        sessionStartElapsedMs = SystemClock.elapsedRealtime()
        diagnosticFailureLedger.reset()
        // N6 notification epoch (wall clock for the chronometer).
        sessionWallStartMs = System.currentTimeMillis()
        captureState = CaptureSessionPolicy.onStopped(captureState)
        handler.removeCallbacks(startupTimeout)
        handler.removeCallbacks(streamHealthWatchdog)
        handler.removeCallbacks(sessionHeartbeat)
        handler.removeCallbacks(reauthTimeout)
        handler.removeCallbacks(secondaryReconnectRunnable)
        stopExtraSlots()
        pendingExtraUrls = emptyList()
        pendingExtraLabels = emptyList()
        primaryProviderIdentity = RtmpProviderIdentity.GENERIC_RTMP
        secondaryProviderIdentity = RtmpProviderIdentity.GENERIC_RTMP
        dualProviderIdentities = emptyMap()
        sceneNoFrameFallbackDone = false
        overlayRestoredOnConfirm = false
        recoveryDriver.startSession()
        secondaryRecoveryDriver.startSession()
        healthMonitor.startSession(SystemClock.elapsedRealtime())
        secondaryHealthMonitor.startSession(SystemClock.elapsedRealtime())
        primaryVideoStall.reset()
        secondaryVideoStall.reset()
        primaryLastVideoAtElapsedMs = 0L
        secondaryLastVideoAtElapsedMs = 0L
        lastVideoStallKind = VideoStallDetector.Kind.UNKNOWN
        diagnosticToken = sessionToken
        diagnostics.startSession(sessionToken, SystemClock.elapsedRealtime())
        // A fallback retry explains its provenance in the NEW session (the
        // failed attempt never publishes a terminal report, so recording
        // there would lose the event). Absent on ordinary starts: no-op.
        intent.getStringExtra(EXTRA_SCENE_FALLBACK_REASON)?.let { reason ->
            recordDiagnostic(DiagnosticEventId.VIDEO_SOURCE_FALLBACK, reason)
        }
        lastWatchdogDiagnosisId = null
        // Suppress callbacks from a previous stream while its resources are released.
        stopping = true
        streamingConfirmed = false
        primaryConfirmed = false
        secondaryConfirmed = false
        primaryFailed = false
        secondaryFailed = false
        primaryFailureDetail = ""
        secondaryFailureDetail = ""
        secondaryBitrate = 0L
        secondaryLastPositiveBitrateAt = 0L
        secondaryDetail = ""
        secondaryStartupDeadlineMs = 0L
        lastBitrate = 0L
        lastPositiveBitrateAt = 0L
        lastPositiveFpsAt = 0L
        recentEncoderFps.begin(sessionToken)
        reportedPreparedQuality = ""
        diagnosticSelectedProfiles = emptyList()
        diagnosticRequests = emptyList()
        sharedMeasuredWindowMs = 0L
        sharedMeasuredSampledAtMs = 0L
        sharedPrevSampledAtMs = 0L
        joinRegistry?.releaseAll()
        joinRegistry = com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry(
            sessionToken, com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS)
        qualityStepGate = com.jubersaleem.mobilegamingstreamer.capture.QualityStepGate(
            com.jubersaleem.mobilegamingstreamer.capture.TransactionalQualityRecovery(sessionToken))
        requestedBitrateBps = 0
        appliedBitrateBps = 0
        abrLastProof = ""
        abrLastProofMs = 0L
        liveTransitionFired = false
        connectedYouTubeFeeds.clear()
        // Dashboard stats cadence: the user's persisted choice (normal
        // 5 min / battery saver 10 min / manual), read fresh each session.
        ytStatsMode = YouTubeSessionTelemetry.decodeMode(
            getSharedPreferences("mgs_preferences", MODE_PRIVATE)
                .getString("yt_stats_mode", null)
        )
        // Invalidate and cancel the previous session's stats worker before
        // publishing new ledger/counter references for a replacement session.
        stopDirectWorker()
        ytQuotaExhausted = false
        ytManualPollPending = false
        directStatsConcurrent = null
        directStatsTotal = null
        directStatsLikes = null
        directLiveStartMs = 0L
        directStatsAtMs = 0L
        directSessionUnits = java.util.concurrent.atomic.AtomicInteger(0)
        // Each accepted RTMP session reports its own request estimate. An old
        // canceled worker retains its prior ledger reference and cannot pollute this one.
        ytLedger = YouTubeSessionTelemetry.SessionLedger()
        try {
            ChatManagerHolder.resetChatCountsIfPresent()
        } catch (_: Exception) { }
        try {
            com.jubersaleem.mobilegamingstreamer.chat.ChatBus.resetSessionCounts()
        } catch (_: Exception) { }
        sharedAudioEvidence.invalidate()
        display?.let { previous ->
            try { previous.release() } catch (_: Exception) { }
            display = null
            activeVideoSource = null
        }
        releaseProjection()
        stopping = false
        recordStartupCheckpoint("VALIDATING", "Validating capture result and destination endpoints.")
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = parcelableIntent(intent, EXTRA_RESULT_DATA)
        val rawStreamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
        val streamUrl = rawStreamUrl.takeIf { it.length <= DestinationPlanCodec.MAX_ENDPOINT_CHARS }
            ?.trim().orEmpty()
        if (resultData == null || !StreamUrlValidator.isValidRtmpServerUrl(streamUrl)) {
            publishState(false, BroadcastStatusMessages.INVALID_SETUP, 0L)
            stopSelf()
            return
        }
        // N4: a configured-but-invalid secondary refuses the whole
        // start (loudly) — a session must never silently degrade to
        // single-output.
        val rawSecondaryUrl = intent.getStringExtra(EXTRA_SECONDARY_STREAM_URL).orEmpty()
        val secondaryUrl = rawSecondaryUrl.takeIf { it.length <= DestinationPlanCodec.MAX_ENDPOINT_CHARS }
            ?.trim().orEmpty()
        if (rawSecondaryUrl.length > DestinationPlanCodec.MAX_ENDPOINT_CHARS ||
            (secondaryUrl.isNotBlank() && !StreamUrlValidator.isValidRtmpServerUrl(secondaryUrl))) {
            publishState(false, BroadcastStatusMessages.INVALID_SETUP, 0L)
            stopSelf()
            return
        }
        secondaryStreamUrl = secondaryUrl.ifBlank { null }
        primaryProviderIdentity = RtmpProviderResolver.fromServerUrl(streamUrl)
        secondaryProviderIdentity = secondaryStreamUrl?.let(RtmpProviderResolver::fromServerUrl)
            ?: RtmpProviderIdentity.GENERIC_RTMP
        // Part E: outputs #3+ validate under the same loud rule — a
        // configured-but-invalid URL refuses the whole start (a
        // session must never silently degrade to fewer outputs).
        val suppliedExtraUrls = intent.getStringArrayListExtra(EXTRA_EXTRA_STREAM_URLS) ?: arrayListOf()
        if (suppliedExtraUrls.size > DestinationPlanCodec.MAX_OUTPUTS - 2 ||
            suppliedExtraUrls.any { it.length > DestinationPlanCodec.MAX_ENDPOINT_CHARS }) {
            publishState(false, BroadcastStatusMessages.INVALID_SETUP, 0L)
            stopSelf()
            return
        }
        pendingExtraUrls = suppliedExtraUrls.map { it.trim() }
        pendingExtraLabels = intent.getStringArrayListExtra(EXTRA_EXTRA_LABELS)?.take(
            DestinationPlanCodec.MAX_OUTPUTS - 2
        )?.map { it.take(DestinationPlanCodec.MAX_LABEL_CHARS).trim() } ?: emptyList()
        if ((pendingExtraUrls.isNotEmpty() && secondaryStreamUrl.isNullOrBlank()) ||
            pendingExtraUrls.any { !StreamUrlValidator.isValidRtmpServerUrl(it) }) {
            publishState(false, BroadcastStatusMessages.INVALID_SETUP, 0L)
            stopSelf()
            return
        }
        primaryLabel = intent.getStringExtra(EXTRA_PRIMARY_LABEL).orEmpty()
            .take(DestinationPlanCodec.MAX_LABEL_CHARS).trim().ifBlank { "Stream" }
        secondaryLabel = intent.getStringExtra(EXTRA_SECONDARY_LABEL).orEmpty()
            .take(DestinationPlanCodec.MAX_LABEL_CHARS).trim().ifBlank { "Stream 2" }
        // Validate the reviewed plan against every scalar endpoint before binding
        // chat, provisioning media, or allocating capture/encoder resources.
        val v2Raw = intent.getStringExtra(EXTRA_OUTPUT_PLAN_V2)
        val dualPlan = DestinationPlanCodec.decode(v2Raw)
        if (v2Raw != null && (dualPlan == null || !dualPlan.completeConfiguration)) {
            refuseDualStart("the destination plan is incomplete or could not be read; review the outputs again")
            return
        }
        if (dualPlan != null && !DestinationPlanCodec.matchesScalarEndpoints(
                dualPlan, streamUrl, secondaryStreamUrl, pendingExtraUrls)) {
            refuseDualStart("destination plan endpoints do not match the ordered output handoff; review the outputs again")
            return
        }
        abrEnabled = !manualWorkload && intent.getBooleanExtra(EXTRA_ABR_ENABLED, true)
        ThermalWorkloadMonitor.publishAutoBitrate(abrEnabled)
        directBroadcastId = intent.getStringExtra(EXTRA_DIRECT_BROADCAST_ID)?.ifBlank { null }
        directVideoId = intent.getStringExtra(EXTRA_DIRECT_VIDEO_ID)?.ifBlank { null }
        directExternalCompletionHandled = false
        if (!directBroadcastId.isNullOrBlank()) {
            directPhase = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STARTING
            directPhaseDetail = "Broadcast provisioned; starting encoder…"
            directLiveConfirmed = false
        } else {
            directPhase = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
            directPhaseDetail = ""
            directLiveConfirmed = false
        }
        // Batch 2d: bind the chat session window — the YouTube
        // provider resolves a broadcast only when the session
        // actually feeds YouTube (Direct leg or a YouTube ingest
        // URL); custom-only windows park it (zero quota) while
        // Twitch keeps resolving its own channel. Bound after all
        // validation: a refused start binds nothing.
        try {
            ChatManagerHolder.bindChatSessionIfPresent(
                ChatSessionMode.forSession(
                    directLeg = !directBroadcastId.isNullOrBlank() ||
                        !directVideoId.isNullOrBlank(),
                    outputUrls = listOf(streamUrl) +
                        listOfNotNull(secondaryStreamUrl?.ifBlank { null }) +
                        pendingExtraUrls,
                    startedWallMs = sessionWallStartMs,
                    directBroadcastId = directBroadcastId
                )
            )
        } catch (_: Exception) { }
        CrashCapture.crumb(this, "service validation passed")
        micMuted = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).getBoolean(KEY_MIC_MUTED, false)
        val audioMode = intent.getStringExtra(EXTRA_AUDIO_MODE) ?: AUDIO_MODE_BALANCED
        activeAudioMode = audioMode
        // P3: the catch below must know which source was SELECTED
        // (policy decision), not merely which was explicit — the
        // exception fallback stays available to scene sessions now
        // that the extra means explicit-only.
        publishState(false, BroadcastStatusMessages.PREPARING_ENCODER, 0L)
        try {
            // Already promoted synchronously by onStartCommand, before any early return.
            var activeProfileLabel = "Preparing video profile"
        val checker = object : ConnectChecker {
                override fun onConnectionStarted(url: String) {
                    if (!callbackRouter.onConnectionStarted(sessionToken, stopping)) return
                    update(BroadcastStatusMessages.CONNECTING)
                }
                override fun onConnectionSuccess() {
                    when (callbackRouter.onConnectionSuccess(sessionToken, stopping, SystemClock.elapsedRealtime())) {
                        null -> { }
                        SuccessOutcome.RECOVERED -> {
                            // Restore the library retry budget consumed by the episode
                            // just ended, so a later independent failure gets full
                            // attempts again. RootEncoder only resets its counter on
                            // explicit disconnect, never on success.
                            try {
                                display?.getStreamClient()?.setReTries(StreamConnectionPolicy.MAX_ATTEMPTS)
                            } catch (_: Exception) { }
                            if (!primaryConfirmed) {
                                // A reconnected primary still has to produce frames, even
                                // when another output has already confirmed the session;
                                // re-arm the startup bound that scheduling the retry
                                // had removed. Untouched on a plain first connect.
                                handler.removeCallbacks(startupTimeout)
                                handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
                            }
                            update(BroadcastStatusMessages.RECONNECTED_WAITING)
                            recordDiagnostic(DiagnosticEventId.RECOVERY_SUCCEEDED,
                                "socket re-established within the deadline")
                        }
                        SuccessOutcome.CONNECTED -> update(BroadcastStatusMessages.RTMP_CONNECTED_WAITING)
                        // Strict deadline: a late success revives nothing. The
                        // stop path below tears down even the late-connected
                        // socket; no LIVE is published and no budget is reset.
                        // N4: in dual mode the zombie primary socket is
                        // closed output-scoped and the session continues.
                        SuccessOutcome.EXPIRED -> {
                            recordDiagnostic(DiagnosticEventId.RECOVERY_EXPIRED,
                                "success arrived after the deadline")
                            if (anyOutputKeepsSession()) {
                                try {
                                    display?.stopPrimaryStream()
                                } catch (_: Exception) { }
                                failPrimaryOutput(StreamConnectionPolicy.exhaustedMessage())
                            } else {
                                stopBroadcast(StreamConnectionPolicy.exhaustedMessage())
                            }
                        }
                        SuccessOutcome.IGNORED -> { }
                    }
                }
                override fun onConnectionFailed(reason: String) {
                    val effect = callbackRouter.onConnectionFailed(
                        sessionToken, reason, stopping, display != null,
                        SystemClock.elapsedRealtime()
                    ) ?: return
                    primaryConfirmed = false
                    recomputeAggregate()
                    Log.e(TAG, "RTMP connection failed: " + sanitizeDiagnosticText(reason))
                    recordDiagnostic(DiagnosticEventId.CONNECTION_FAILED, reason)
                    when (effect) {
                        is RecoveryEffect.Publish -> {
                            lastBitrate = 0L
                            lastPositiveBitrateAt = 0L
                            handler.removeCallbacks(startupTimeout)
                            handler.removeCallbacks(streamHealthWatchdog)
                            handler.postDelayed(streamHealthWatchdog, STREAM_HEALTH_CHECK_INTERVAL_MS)
                            update(effect.message, 0L)
                            // The scheduled attempt is attemptsUsed + 1 by
                            // policy construction (the counter increments only
                            // when the backoff fires), with the matching delay.
                            val attempt = recoveryDriver.state.attemptsUsed + 1
                            recordDiagnostic(DiagnosticEventId.RETRY_SCHEDULED,
                                "attempt $attempt of ${StreamConnectionPolicy.MAX_ATTEMPTS} " +
                                    "in ${StreamConnectionPolicy.retryDelayMs(attempt)}ms")
                        }
                        is RecoveryEffect.Stop -> if (anyOutputKeepsSession()) {
                            failPrimaryOutput(effect.message)
                        } else {
                            stopBroadcast(effect.message)
                        }
                        RecoveryEffect.None -> { }
                    }
                }
                override fun onDisconnect() {
                    if (!callbackRouter.onDisconnect(sessionToken, stopping)) return
                    // N4: the async close of a zombie primary socket
                    // (EXPIRED teardown) is observational while
                    // another output keeps the session alive.
                    if (primaryFailed && anyOutputKeepsSession()) {
                        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT,
                            "zombie primary socket closed; session continues")
                        update(currentMessage)
                        return
                    }
                    if (anyOutputKeepsSession()) {
                        onConnectionFailed("RTMP socket disconnected")
                        return
                    }
                    stopping = true
                    handler.removeCallbacks(startupTimeout)
                    handler.removeCallbacks(streamHealthWatchdog)
                    handler.removeCallbacks(sessionHeartbeat)
                    recoveryDriver.onStop()
                    captureState = CaptureSessionPolicy.onStopped(captureState)
                    handler.removeCallbacks(reauthTimeout)
                    streamingConfirmed = false
                    lastBitrate = 0L
                    val disconnected = display
                    val disconnectedSource = activeVideoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource
                    sharedAudioEvidence.invalidate()
                    display = null
                    activeVideoSource = null
                    activeAudioSource = null
                    activeMicSource = AudioRouteLabels.SOURCE_NONE
                    activeHeadset = false
                    try {
                        disconnected?.release()
                        pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, disconnectedSource?.releaseCompletion())
                    } catch (error: Exception) {
                        pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease,
                            java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
                        Log.w(TAG, sanitizeDiagnosticText("Error releasing disconnected stream") + " (" + error.javaClass.simpleName + ")")
                    }
                    releaseProjection()
                    // The session ends here (stopSelf below): free its capture claim.
                    releaseCaptureOwnership()
                    val terminalMessage = BroadcastStatusMessages.DISCONNECTED
                    recordDiagnostic(DiagnosticEventId.STREAM_STOPPED, terminalMessage)
                    persistStreamIncident(terminalMessage)
                    logTerminalReport(terminalMessage)
                    publishState(false, terminalMessage, 0L)
                    // Halt only after the final status event so it preserves
                    // the terminal health verdict instead of UNKNOWN.
                    healthMonitor.onStopped()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    foregroundPromoted = false
                    stopSelf()
                }
                override fun onAuthError() {
                    if (!callbackRouter.onAuthError(sessionToken)) return
                    recordDiagnostic(DiagnosticEventId.AUTH_FAILED, "server rejected the stream key")
                    // Part E isolation: a refused primary key fails the
                    // output over when another output keeps the session
                    // (every other primary Stop path already does);
                    // single-output sessions still stop.
                    if (anyOutputKeepsSession()) {
                        failPrimaryOutput(BroadcastStatusMessages.AUTH_FAILED)
                    } else {
                        stopBroadcast(BroadcastStatusMessages.AUTH_FAILED)
                    }
                }
                override fun onAuthSuccess() {
                    if (!callbackRouter.onAuthSuccess(sessionToken, stopping)) return
                    update(BroadcastStatusMessages.KEY_ACCEPTED)
                }
                override fun onNewBitrate(bitrate: Long) {
                    // Bitrate ticks during a reconnect episode carry no signal:
                    // the sender is stopped while the socket is down, and any
                    // stray tick must neither flap the status message nor fake
                    // a LIVE line while the episode is open. Only a connection
                    // success may end the episode. Guarded inside the router.
                    when (val routing = callbackRouter.onNewBitrate(sessionToken, bitrate, stopping, streamingConfirmed)) {
                        BitrateRouting.None -> { }
                        BitrateRouting.Zero -> {
                            lastBitrate = 0L
                            update(BroadcastStatusMessages.CONNECTED_WAITING, 0L)
                        }
                        is BitrateRouting.Positive -> {
                            lastBitrate = routing.bitrate
                            lastPositiveBitrateAt = SystemClock.elapsedRealtime()
                            // A bitrate tick can be entirely audio; only the heartbeat's
                            // current-generation AVC socket evidence confirms video.
                            if (primaryConfirmed && !CaptureSessionPolicy.isInterrupted(captureState.phase)) {
                                update("LIVE • ${routing.bitrate / 1000} kbps", routing.bitrate)
                            } else if (!streamingConfirmed) {
                                update(BroadcastStatusMessages.CONNECTED_WAITING, routing.bitrate)
                            }
                        }
                    }
                }
            }

            val (screenWidth, screenHeight, dpi) = screenMetrics()
            // Stage 0: the validated plan is the single source of truth
            // when the caller supplied one. The scalars stay as the
            // documented fallback, so nothing that runs today changes
            // when no plan is sent (capture test, adb launches).
            if (dualPlan != null) {
                val mode = VisualQualityPolicy.parseMode(intent.getStringExtra(EXTRA_VISUAL_MODE))
                val rawVisual = intent.getStringExtra(EXTRA_VISUAL_CUSTOM)
                val audio = intent.getStringExtra(EXTRA_AUDIO_MODE)
                val selectedMode = intent.getStringExtra(EXTRA_STREAMING_MODE)
                val interval = intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0)
                if (mode == null || rawVisual == null || rawVisual.split(",").any { it.toFloatOrNull()?.isFinite() != true } ||
                    VisualQualityPolicy.encode(VisualQualityPolicy.decode(rawVisual)) != rawVisual ||
                    StreamingMode.entries.none { it.name == selectedMode } ||
                    audio !in listOf(AUDIO_MODE_MIC, AUDIO_MODE_GAME, AUDIO_MODE_BOTH, AUDIO_MODE_NORMAL, AUDIO_MODE_BALANCED) ||
                    interval !in EncoderConfig.IFRAME_OPTIONS) {
                    refuseDualStart("session audio, picture or keyframe settings are missing or invalid; review the outputs again")
                    return
                }
                val independent = dualPlan.pipelineEntries.isNotEmpty()
                if (independent && VisualQualityPolicy.usesFilter(mode, VisualQualityPolicy.decode(rawVisual))) {
                    refuseDualStart("independent outputs do not support the selected picture filter; choose Standard")
                    return
                }
                if (independent && dualPlan.pipelineEntries.size != dualPlan.entries.size) {
                    refuseDualStart("mixed shared and independent routes are not supported")
                    return
                }
                val problem = MediaExecutionConfig.problem(dualPlan.entries.map {
                    MediaExecutionConfig.Output(it.label, it.toProfile())
                }, independent, requireSelectedBitrate = true)
                if (problem != null) { refuseDualStart(problem); return }
            }
            diagnosticSelectedProfiles = dualPlan?.entries?.map { it.toProfile() }.orEmpty()
            diagnosticRequests = RequestedMediaEvidence.decode(intent.getIntArrayExtra(EXTRA_REQUESTED_MEDIA_EVIDENCE),
                dualPlan?.entries?.size ?: 0).orEmpty()
            // The collector is tied to the exact reviewed configuration and the
            // current ASI session. Legacy/incomplete handoffs cannot teach it.
            if (dualPlan != null) {
                val settings = StartupSessionSettings(
                    intent.getStringExtra(EXTRA_AUDIO_MODE).orEmpty(),
                    intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0),
                    intent.getStringExtra(EXTRA_VISUAL_MODE).orEmpty(),
                    intent.getStringExtra(EXTRA_VISUAL_CUSTOM).orEmpty(),
                    intent.getStringExtra(EXTRA_STREAMING_MODE).orEmpty())
                val profiles = dualPlan.entries.associate { it.destinationId to it.toProfile() }
                val expectedGroups = if (dualPlan.pipelineEntries.isEmpty()) setOf("shared") else
                    EncoderGroupPlan.groups(dualPlan.pipelineEntries.map {
                        EncoderGroupPlan.Member(it.destinationId, it.toProfile(), settings.iframeSeconds)
                    }).map { it.first().id }.toSet()
                AudioStudioStore.withStableSettings(this) {
                    AdaptiveWorkloadStore.begin(this, ThermalWorkloadMonitor.currentSessionId(),
                        if (ThermalWorkloadMonitor.audioTopologyMonitored)
                            AdaptiveWorkloadStore.key(this, profiles, settings, reviewed = true) else null, expectedGroups,
                        AdaptiveWorkloadStore.captureSize(this, profiles, reviewed = true))
                }
            }
            val plan = LiveOutputPlanCodec.decode(intent.getStringExtra(EXTRA_OUTPUT_PLAN))
            val planEntry = plan?.encoderEntry()
            val selectedEntry = dualPlan?.encoderEntry()
            if (plan != null && planEntry != null) {
                Log.i(
                    TAG,
                    "output plan v1: " + plan.entries.size + " output(s), encoder entry=" +
                        planEntry.destinationId + " " + planEntry.quality +
                        "@" + planEntry.fps + " " + planEntry.orientation
                )
            }
            // v2 selected media is authoritative; v1/scalars remain legacy fallbacks.
            // The same pure resolver is covered by the production integration suite.
            val fallbackOrientation = when (intent.getStringExtra(EXTRA_ORIENTATION)) {
                "PORTRAIT" -> com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT
                "LANDSCAPE" -> com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.LANDSCAPE
                else -> if (screenHeight > screenWidth)
                    com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT
                else com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.LANDSCAPE
            }
            val fallbackProfile = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
                orientation = fallbackOrientation,
                quality = intent.getStringExtra(EXTRA_QUALITY) ?: "1080p",
                fps = intent.getIntExtra(EXTRA_FPS, 30).coerceIn(30, 60),
                scaling = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FILL
            )
            val startupConfig = EncoderStartupConfiguration.resolve(
                selected = selectedEntry,
                legacy = planEntry,
                fallbackProfile = fallbackProfile,
                fallbackBitrateBps = intent.getIntExtra(EXTRA_STREAM_BITRATE, 0),
                iframeSeconds = intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0)
            )
            val quality = startupConfig.profile.quality
            val fps = startupConfig.profile.fps.coerceIn(30, 60)
            // Portrait is a real vertical canvas, not a rotated landscape resolution.
            val portrait = startupConfig.profile.orientation ==
                com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT
            // Preflight already selected the explicit plan: do not downgrade it again.
            val candidates = VideoProfileSelector.build(quality, fps, portrait)
            val profileCandidates = if (selectedEntry != null || planEntry != null) candidates.take(1) else candidates
            val customBitrateBps = startupConfig.initialBitrateBps
            val iframeSeconds = startupConfig.iframeSeconds

            // RtmpDisplay.prepareAudio() captures ONLY the microphone. It never configures
            // AudioPlaybackCapture, which is why BGMI gunshots/game effects were absent.
            // Independent microphone and playback recorders are mixed after mic-only DSP.
            val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            recordStartupCheckpoint("CAPTURE", "Attaching the approved Android screen-capture session.")
            val mediaProjection = projectionManager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("Android did not provide a MediaProjection session")
            activeProjection = mediaProjection
            // Single capture owner: refuse before any VirtualDisplay exists when
            // another capture (for example the diagnostic test) already holds it.
            val ticket = CaptureOwnership.gate.acquire(CaptureOwner.BROADCAST)
            if (ticket == null) {
                Log.e(TAG, "capture refused: another screen capture is running")
                stopBroadcast(
                    BroadcastStatusMessages.UNABLE_TO_START_PREFIX +
                        "another screen capture is running or still releasing. Stop it and wait for cleanup before retrying",
                    armStopLatch = false
                )
                return
            }
            broadcastCaptureTicket = ticket
            captureState = CaptureSessionPolicy.onCaptureStarted(captureState)
            // Per-session callback: captures this session's token so a stale
            // onStop queued from a revoked previous projection cannot stop a
            // newer session. The display check is unchanged for the current
            // session.
            val projectionCallback = object : MediaProjection.Callback() {
                override fun onStop() {
                    handler.post {
                        // P0-C: a dead capture session interrupts video only.
                        // The RTMP broadcast, encoder, and audio pipeline stay
                        // alive; the user reauthorizes or explicitly stops.
                        try { // P0-D TOTAL
                            if (CaptureCallbackGuard.isCurrent(mediaProjection, activeProjection, stopping) &&
                                callbackRouter.onProjectionStop(sessionToken, display != null || activeDualEngine != null)) {
                                // This callback can already be queued when the independent
                                // engine replaces it; do not lose projection termination.
                                if (activeDualEngine != null) {
                                    recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                                        "component=shared_capture stage=projection_terminated source=android_onStop affected=all_outputs")
                                }
                                interruptCapture()
                            }
                        } catch (error: Throwable) {
                            Log.e(TAG, sanitizeDiagnosticText("capture stop handling failed; broadcast retained") + " (" + error.javaClass.simpleName + ")")
                        }
                    }
                }
            }
            activeProjectionCallback = projectionCallback
            mediaProjection.registerCallback(projectionCallback, handler)

            recordStartupCheckpoint("ENCODER", "Preparing capture inputs, audio and output encoders.")
            val builtAudio = buildAudioSource(mediaProjection)
            val audioSource = builtAudio.source
            val micSource = builtAudio.micSource
            val accessibilityMicConnected = builtAudio.accessibilityConnected

            activeAudioSource = audioSource
            val streamMuted = getSharedPreferences(STATE_PREFS, MODE_PRIVATE).getBoolean(KEY_STREAM_AUDIO_MUTED, false)
            if (streamMuted) setAudioSourceMuted(audioSource, true)
            if (micMuted) setAudioSourceMicMuted(audioSource, true)

            // ------------------------------------------------------------
            // Phase 3: if the plan asks for genuinely independent outputs,
            // start the dual engine and RETURN. Capture has exactly one
            // owner per session: this engine creates the single
            // VirtualDisplay, and RootEncoder's ScreenSource (which creates
            // its own) must not run at all. On API 34+ a second
            // createVirtualDisplay on one projection throws, and even below
            // that two owners would fight over the display.
            //
            // A single destination, or several that want the same output,
            // never takes this branch: it falls through to the proven
            // shared path unchanged.
            // ------------------------------------------------------------
            if (dualPlan != null && dualPlan.entries.map { it.orientation }.distinct().size > 1 &&
                dualPlan.pipelineEntries.size != dualPlan.entries.size) {
                refuseDualStart("Landscape and portrait outputs require separate encoder canvases; the handoff incorrectly requested a shared encoder.")
                return
            }
            if (dualPlan != null && dualPlan.entries.map { it.sceneId }.distinct().size > 1 &&
                dualPlan.pipelineEntries.size != dualPlan.entries.size) {
                refuseDualStart("Different scenes require independent composition pipelines; reviewed assignments cannot share one canvas.")
                return
            }
            val sceneProblem = com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.assignmentProblem(this,
                dualPlan?.entries?.map { it.label to it.toProfile() }.orEmpty(), useReviewed = true)
            if (sceneProblem != null) { refuseDualStart(sceneProblem); return }
            if (startDualIfPlanned(dualPlan, mediaProjection, audioSource, dpi, intent)) {
                return
            }

            sharedCaptureProfile = dualPlan?.sharedProfile() ?:
                com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
                    scaling = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FILL)

            // The reference library is the only programme scene format. Legacy pixel
            // payloads and ADB scene-source flags cannot select a different renderer.
            lastSceneConfig = null
            lastSceneText = null
            lastSceneText2 = null
            Log.i(TAG, "ReferenceSceneSource selected; destination scaling retained")
            val videoSource = buildVideoSource(mediaProjection)
            // Phase 08 (service-level preflight): the shared encoder serves
            // every planned destination. Run the resource-aware pre-start
            // admission BEFORE the encoder/EGL/transport allocation below.
            // Refused sessions never allocate anything.
            val plannedOrientation = if (portrait) com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.PORTRAIT
                else com.jubersaleem.mobilegamingstreamer.destinations.OutputOrientation.LANDSCAPE
            val plannedProfile = com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile(
                quality = quality,
                fps = fps,
                orientation = plannedOrientation,
                scaling = com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode.FILL
            )
            classicPlannedProfile = plannedProfile
            val plannedDestinations = buildList {
                add("primary" to plannedProfile)
                if (!secondaryStreamUrl.isNullOrBlank()) add("secondary" to plannedProfile)
                pendingExtraUrls.forEachIndexed { index, _ -> add("extra-$index" to plannedProfile) }
            }
            val preAdmission = com.jubersaleem.mobilegamingstreamer.capture.SessionAdmission.evaluate(
                plannedDestinations,
                thermalEvidence = com.jubersaleem.mobilegamingstreamer.capture.DeviceVitals.readThermalConstraints(this),
                capacity = com.jubersaleem.mobilegamingstreamer.capture.SessionAdmission.CapacityContext(
                    maxDestinations = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS),
                iframeSeconds = startupConfig.iframeSeconds
            )
            if (preAdmission.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.UNSUPPORTED ||
                preAdmission.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.TEMPORARILY_REFUSED) {
                Log.w(TAG, sanitizeDiagnosticText("classic preflight admission refused: ${preAdmission.verdict}: ${preAdmission.reason}"))
                stopBroadcast(
                    BroadcastStatusMessages.UNABLE_TO_START_PREFIX +
                        "Pre-start admission ${preAdmission.verdict}: ${preAdmission.reason}",
                    armStopLatch = false
                )
                return
            }
            Log.i(TAG, "classic preflight admission: ${preAdmission.verdict} (${preAdmission.groupCount} group(s), ${preAdmission.workloadPixelsPerSecond} px/s, ${preAdmission.uploadKbps} kbps)")

            // N2: the dual-output engine. Only the primary connects
            // (behavior-identical to the previous GenericStream); the
            // secondary output stays parked until the N4 destination
            // UI can select it.
            val stream = MultiRtmpStream(
                this,
                checker,
                secondaryChecker(),
                videoSource,
                audioSource
            )
            (videoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)?.apply {
                attachVideoLineage(stream.sharedVideoLineage)
                encodedFrameCount = { stream.encodedFrameCount() }
                encodedOutputSnapshot = { stream.encodedOutputSnapshot() }
                audioEvidence = { now -> sharedAudioEvidence.sample(this, now,
                    { input -> audioInputProgress(input, now) }, { stream.sampleAudioProgress(now).state }) }
                destinationMediaReady = { now -> sharedDestinationsMediaReady(stream, this, now) }
            }
            stream.forceCodecType(CodecUtil.CodecType.HARDWARE, CodecUtil.CodecType.FIRST_COMPATIBLE_FOUND)
            // RootEncoder's BT.709 VUI is opt-in (forceBt709Color defaults false).
            // Without it hardware AVC encoders typically emit BT.601/SMPTE170M,
            // so receivers decode 720p/1080p with the wrong colour matrix.
            stream.forceBt709Color(true)

            var selectedProfile: VideoProfile? = null
            var selectedBitrate = 0
            for ((index, candidate) in profileCandidates.withIndex()) {
                // M3: the manual bitrate applies to the requested
                // profile only (clamped into its safe range);
                // fallbacks keep their table defaults so a step-down
                // never carries an oversized bitrate with it.
                val nextCandidateWillRun = index + 1 < profileCandidates.size
                val attemptBitrate = if (index == 0 && customBitrateBps > 0) {
                    if (selectedEntry != null) customBitrateBps
                    else BitratePolicy.clampBitrate(candidate.quality, candidate.fps, customBitrateBps)
                } else {
                    candidate.bitrate
                }
                val prepared = try {
                    stream.prepareVideo(
                        candidate.width, candidate.height, attemptBitrate, candidate.fps,
                        iframeSeconds, 0
                    )
                } catch (error: Exception) {
                    val fallbackNote = if (nextCandidateWillRun) "trying next profile" else "no alternate profile was planned"
                    Log.w(TAG, sanitizeDiagnosticText("Encoder rejected ${candidate.label}; $fallbackNote") + " (" + error.javaClass.simpleName + ")")
                    false
                }
                if (prepared) {
                    selectedProfile = candidate
                    selectedBitrate = attemptBitrate
                    break
                }
                val fallbackNote = if (nextCandidateWillRun) "trying fallback" else "no fallback rung will be tried"
                Log.w(TAG, sanitizeDiagnosticText("Hardware H.264 encoder cannot prepare ${candidate.label}; $fallbackNote"))
            }
            val activeProfile = selectedProfile
                ?: throw IllegalStateException("Hardware H.264 could not prepare $quality at $fps fps. Try 720p30 or select another lower profile explicitly; planned outputs were not silently lowered.")
            activeProfileLabel = activeProfile.label
            activeProfileQuality = activeProfile.quality
            reportedPreparedQuality = activeProfile.quality
            activeProfileFps = activeProfile.fps
            // N6: the prepared rate is both the ceiling and the
            // applied truth until a manual tap or governor step
            // moves them apart.
            requestedBitrateBps = selectedBitrate
            appliedBitrateBps = selectedBitrate
            val echoCancellation = audioMode != AUDIO_MODE_GAME
            val noiseSuppression = audioMode != AUDIO_MODE_GAME
            Log.i(TAG, "Audio effects requested: AEC=$echoCancellation, NS=$noiseSuppression; microphone source=$micSource; accessibility=$accessibilityMicConnected")
            val audioPrepared = stream.prepareAudio(sharedCaptureProfile.audioSampleRate, sharedCaptureProfile.audioStereo,
                sharedCaptureProfile.audioBitrateKbps * 1000, echoCancellation, noiseSuppression)
            if (!audioPrepared) {
                throw IllegalStateException("Audio source preparation failed for mode: $audioMode")
            }
            val preparedLabels = dualPlan?.entries?.map { it.label }?.takeIf { it.isNotEmpty() } ?: listOf(primaryLabel)
            recordPreparedEncoders(preparedLabels.joinToString("\n") { label ->
                "$label: ${if (portrait) "PORTRAIT" else "LANDSCAPE"} · ${activeProfile.quality} (${activeProfile.width} × ${activeProfile.height}) · ${activeProfile.fps} FPS · ${selectedBitrate / 1000} kbps initial target · shared encoder prepared"
            })
            // Apply the requested output orientation to the encoder renderer.
            // This is a single-source scene for now; custom top/bottom scene layers
            // require the separate scene-compositor milestone.
            stream.getGlInterface().setStreamIsPortrait(portrait)
            // Keep encoder limiter, GL timestamps and static-screen fallback frames
            // coherently on the same cadence as the selected stream profile.
            stream.setRuntimeEncodedFpsCap(activeProfile.fps)
            appliedForceRenderFps = activeProfile.fps
            ThermalWorkloadMonitor.publishForceRender(activeProfile.fps, appliedForceRenderFps, true)
            display = stream
            activeVideoSource = videoSource
            bindSharedAudioEvidence(stream, videoSource, audioSource)
            // Enhanced SDR: apply the persisted picture mode (Standard =
            // no extra grade filter; compositor single-pass clarity only).
            // Fail-safe inside.
            try {
                val prefs = getSharedPreferences(VisualQualityPolicy.PREFS_NAME, MODE_PRIVATE)
                applyVisualQuality(
                    intent.getStringExtra(EXTRA_VISUAL_MODE) ?: prefs.getString(VisualQualityPolicy.KEY_MODE, null),
                    intent.getStringExtra(EXTRA_VISUAL_CUSTOM) ?: prefs.getString(VisualQualityPolicy.KEY_CUSTOM, null)
                )
            } catch (_: Exception) {
            }
            stream.setFpsListener { outputFps ->
                // Timestamp on the codec callback thread, not after handler queueing.
                val sampledAt = SystemClock.elapsedRealtime()
                handler.post {
                    val now = SystemClock.elapsedRealtime()
                    if (display !== stream || stopping || activeSessionToken != sessionToken ||
                        !recentEncoderFps.record(sessionToken, outputFps, sampledAt, now)) return@post
                    sharedMeasuredWindowMs = if (sharedPrevSampledAtMs > 0L) sampledAt - sharedPrevSampledAtMs else 0L
                    sharedMeasuredSampledAtMs = sampledAt
                    sharedPrevSampledAtMs = sampledAt
                    lastPositiveFpsAt = sampledAt
                    if (streamingConfirmed && recoveryDriver.state.phase != StreamPhase.RECONNECTING &&
                        !CaptureSessionPolicy.isInterrupted(captureState.phase)
                    ) {
                        update("LIVE • $activeProfileLabel • ${lastBitrate / 1000} kbps", lastBitrate)
                    }
                }
            }
            handler.removeCallbacks(sessionHeartbeat)
            handler.post(sessionHeartbeat)
            // M4/M7: name the fallback when the ladder stepped down
            // from the requested profile; the plain line is unchanged.
            val requestedLabel = profileCandidates.first().label
            val readyMessage = if (activeProfileLabel != requestedLabel) {
                recordDiagnostic(DiagnosticEventId.PROFILE_FALLBACK,
                    "$requestedLabel -> $activeProfileLabel")
                BroadcastStatusMessages.encoderFallbackMessage(activeProfileLabel, requestedLabel)
            } else {
                BroadcastStatusMessages.encoderReadyMessage(activeProfileLabel)
            }
            publishState(false, readyMessage, 0L)
            update(readyMessage)
            // Library-level backstop for the policy above: RootEncoder refuses
            // further reTry calls once this counter is consumed, so the two
            // bounds always agree even if a callback arrives unexpectedly.
            stream.getStreamClient().setReTries(StreamConnectionPolicy.MAX_ATTEMPTS)
            stream.startStream(streamUrl)
            recordDiagnostic(DiagnosticEventId.SESSION_STARTED,
                "$activeProfileLabel • ${if (portrait) "portrait" else "landscape"} • $audioMode")
            // N4/N3: the second output attaches to the running
            // encoder, and the Direct control plane (transitions +
            // stats) starts its worker. Both are isolated: their
            // failures warn but never stop the primary.
            startSecondaryIfConfigured(stream)
            startExtrasIfConfigured(stream)
            startDirectControlPlane()
            handler.postDelayed(startupTimeout, STARTUP_TIMEOUT_MS)
            Log.i(TAG, sanitizeDiagnosticText("RTMP broadcast requested: $activeProfileLabel, orientation=${if (portrait) "PORTRAIT" else "LANDSCAPE"}, audio=$audioMode, dpi=$dpi"))
        } catch (error: Exception) {
            // A consumed MediaProjection grant is never retried with another source.
            // Fail explicitly; the next user attempt obtains fresh Android consent.
            Log.e(TAG, "Reference broadcast startup failed (${error.javaClass.simpleName})")
            stopBroadcast(BroadcastStatusMessages.UNABLE_TO_START_PREFIX +
                sanitizeDiagnosticText(error.message ?: "encoder error"))
        }
    }

    /**
     * Phase 3: start genuinely independent output pipelines.
     *
     * ## Contract
     *
     * Returns **true** only when this engine has taken ownership of the
     * session's capture and the streams are running. In that case the
     * caller must return immediately without touching RootEncoder.
     *
     * Returns **false** for every "not applicable" case — no plan, a
     * single destination, all destinations agreeing, or the device
     * refusing — so the caller continues to the proven shared path
     * exactly as before. It never throws: a failure here must degrade to
     * the shared path, not kill the broadcast.
     */
    private fun startDualIfPlanned(
        plan: DestinationPlanCodec.Decoded?,
        projection: MediaProjection,
        audioSource: AudioSource,
        densityDpi: Int,
        intent: Intent
    ): Boolean {
        if (plan == null) return false
        val independent = plan.pipelineEntries
        if (independent.isEmpty()) return false
        val iframeSeconds = EncoderConfig.iframeOrDefault(intent.getIntExtra(EXTRA_IFRAME_SECONDS, 0))

        // Preflight: the shared audio source opens a microphone AudioRecord in
        // every audio mode. Refuse here, with the step to take, instead of an
        // audio start failure further down that names no cause.
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return refuseDualStart(
                "microphone access is not allowed for this app. Allow it in Android " +
                    "settings, then start again"
            )
        }

        // From here the plan REQUIRES its own pipelines. Every failure ends the
        // session with a named reason. It never falls back to the shared encoder,
        // because that would send one destination another destination's profile.
        independent.firstOrNull { it.url.isBlank() }?.let { entry ->
            return refuseDualStart("${entry.label} has no stream URL")
        }

        // Phase 08 (service-level preflight): run the resource-aware, honest
        // pre-start admission BEFORE the engine/EGL/codec/transport allocation
        // below. Refused sessions never construct anything. The engine keeps
        // its OWN admission as the authoritative fence; this is the visible,
        // user-facing gate that runs before any allocation.
        val preAdmission = com.jubersaleem.mobilegamingstreamer.capture.SessionAdmission.evaluate(
            independent.map { entry -> entry.destinationId to entry.toProfile() },
            thermalEvidence = com.jubersaleem.mobilegamingstreamer.capture.DeviceVitals.readThermalConstraints(this),
            capacity = com.jubersaleem.mobilegamingstreamer.capture.SessionAdmission.CapacityContext(
                maxDestinations = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS),
            iframeSeconds = iframeSeconds
        )
        if (preAdmission.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.UNSUPPORTED ||
            preAdmission.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.TEMPORARILY_REFUSED) {
            return refuseDualStart(
                "Pre-start admission ${preAdmission.verdict}: ${preAdmission.reason} No encoders were allocated."
            )
        }
        Log.i(TAG, "pre-start admission: ${preAdmission.verdict} (${preAdmission.groupCount} group(s), ${preAdmission.workloadPixelsPerSecond} px/s, ${preAdmission.uploadKbps} kbps)")

        // The engine performs one joint tri-state workload admission before any
        // EGL or codec allocation. Do not pre-empt it with a second boolean
        // codec probe: unreadable capabilities are not proof of unsupported.
        com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.beginProgrammes(this, independent.map { it.toProfile() })
        // The capture source is the DEVICE display, not the scene's output canvas.
        // Using the portrait scene's 1080x1920 aspect here forced a destructive
        // VirtualDisplay detach/resize/reattach on start (and repeated flashes
        // whenever the captured app's real size differed from the output shape).
        val (sourceWidth, sourceHeight, _) = screenMetrics()

        // The workspace I-frame setting applies to every output. Each output
        // gets its own copy in its own PipelineInput, and each encoder is
        // configured from that copy, so no output's setting overwrites another's.
        val inputs = StartupOutputInputs.independent(plan, iframeSeconds).map { output ->
            DualOutputEngine.PipelineInput(
                id = output.id,
                label = output.label,
                profile = output.profile,
                url = output.url,
                iframeSeconds = output.iframeSeconds
            )
        }

        // A new session identity for this engine. Its callbacks are accepted
        // only while this token is the current one.
        val sessionToken = dualGate.begin()
        val engine = DualOutputEngine(
            inputs = inputs,
            audioSource = audioSource,
            audioBitrate = independent.first().toProfile().audioBitrateKbps * 1000,
            audioSampleRate = independent.first().toProfile().audioSampleRate,
            audioStereo = independent.first().toProfile().audioStereo,
            mediaProjection = projection,
            densityDpi = densityDpi,
            referenceContext = applicationContext,
            callbacks = SessionScopedCallbacks(dualGate, sessionToken, DualCallbacks(sessionToken))
        )
        dualVerifiedCanvases.clear()
        activeDualEngine = engine

        val started = try {
            engine.start(sourceWidth, sourceHeight)
        } catch (error: Throwable) {
            Log.e(TAG, sanitizeDiagnosticText("dual engine start failed") + " (" + error.javaClass.simpleName + ")")
            false
        }
        if (!started) {
            // The engine refuses unless EVERY output got its encoder. Name each
            // refused destination with its cause, release what it created, then
            // fail the session. Async release: this is the main looper.
            val summary = engine.refusalSummary()
            try {
                pendingDualRelease = CaptureCleanup.combine(pendingDualRelease, engine.releaseAsync())
            } catch (error: Throwable) {
                pendingDualRelease = CaptureCleanup.combine(pendingDualRelease,
                    java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
            }
            activeDualEngine = null
            // Callbacks from the refused engine must not reach any later session.
            dualGate.invalidate()
            dualOverallLive = false
            val reason = if (summary.isBlank()) {
                "the outputs could not all start together"
            } else {
                "could not start: $summary"
            }
            return refuseDualStart("$reason. Nothing was started.")
        }

        reportedPreparedQuality = inputs.firstOrNull()?.profile?.quality.orEmpty()
        recordPreparedEncoders("Picture: STANDARD · independent encoder path (enhancement unsupported)\n" + inputs.joinToString("\n") { input ->
            val (w, h) = input.profile.dimensions()
            "${input.label}: ${input.profile.orientation.name} · ${input.profile.quality} ($w × $h) · ${input.profile.fps} FPS · ${input.profile.effectiveVideoBitrateKbps()} kbps initial target · independent encoder prepared"
        })

        // Android gives no stop reason. Retain the independent encoder/transport
        // session and require fresh user consent for a replacement projection.
        // Intentional cleanup unregisters before calling projection.stop().
        val captureCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                handler.post {
                    try {
                        if (!dualGate.accepts(sessionToken) ||
                            !CaptureCallbackGuard.isCurrent(projection, activeProjection, stopping)) return@post
                        recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,
                            "component=shared_capture stage=projection_terminated source=android_onStop affected=all_outputs")
                        interruptCapture()
                    } catch (error: Throwable) {
                        Log.e(TAG, "dual capture stop handling failed; broadcast retained (" + error.javaClass.simpleName + ")")
                    }
                }
            }
        }
        val previousCaptureCallback = activeProjectionCallback
        projection.registerCallback(captureCallback, handler)
        activeProjectionCallback = captureCallback
        // Register the replacement first; a queued old callback remains guarded
        // and handles the independent engine if termination raced this handoff.
        if (previousCaptureCallback != null) projection.unregisterCallback(previousCaptureCallback)

        dualLabels = inputs.associate { it.id to it.label }
        dualProviderIdentities = inputs.associate { it.id to RtmpProviderResolver.fromServerUrl(it.url) }
        dualFullyLive = false
        dualOverallLive = false
        dualRecovering.clear()
        // Not live yet. LIVE is published only when a transport actually connects.
        streamingConfirmed = false
        sharedAudioEvidence.invalidate()
        display = null
        captureState = CaptureSessionPolicy.onCaptureStarted(captureState)
        handler.postDelayed(dualStartupDeadline, STARTUP_TIMEOUT_MS)
        publishState(false, BroadcastStatusMessages.CONNECTING, 0L)
        update(BroadcastStatusMessages.CONNECTING)
        // Independent encoders need the SAME stats worker as shared output.
        startDirectControlPlane()
        handler.removeCallbacks(sessionHeartbeat)
        handler.post(sessionHeartbeat)
        recordDiagnostic(DiagnosticEventId.SESSION_STARTED, "dual output starting: " + plan.describeSafe())
        Log.i(TAG, sanitizeDiagnosticText("dual output starting: ${plan.describeSafe()}"))
        return true
    }

    /** Fail a session whose plan needs independent outputs. Always returns true (handled). */
    private fun refuseDualStart(reason: String): Boolean {
        val safeReason = sanitizeDiagnosticText(reason)
        recordDiagnostic(DiagnosticEventId.PROFILE_FALLBACK, "dual output refused: $safeReason")
        Log.e(TAG, "dual output refused: $safeReason")
        stopBroadcast(
            BroadcastStatusMessages.UNABLE_TO_START_PREFIX + safeReason,
            armStopLatch = false
        )
        return true
    }

    /** Dual label per pipeline id, for every status line that names an output. */
    private var dualLabels: Map<String, String> = emptyMap()
    private var dualProviderIdentities: Map<String, RtmpProviderIdentity> = emptyMap()
    private val dualMeasuredBitrates = mutableMapOf<String, Long>()
    private val dualVerifiedCanvases = mutableMapOf<String, Pair<Int, Int>>()

    /** Headline matches the first planned output; per-output values are in status. */
    private fun dualPrimaryBitrate(): Long = dualMeasuredBitrates[dualLabels.keys.firstOrNull()] ?: 0L

    /** True once any dual output has delivered media; partial delivery stays visible. */
    private var dualFullyLive = false

    /** Initial status checkpoint; each output owns its bounded transport/media deadlines.
     * Never cancel healthy or recovering siblings at this checkpoint.
     */
    private val dualStartupDeadline = Runnable {
        val engine = activeDualEngine ?: return@Runnable
        if (stopping) return@Runnable
        recomputeDualAggregate()
        if (!engine.lifecycle().sessionShouldContinue) {
            stopBroadcast("All outputs ended during startup")
        }
    }

    /**
     * Session identity for the dual engine. A new engine takes a new token, and
     * releasing the engine invalidates it. Any callback still queued from an old
     * engine is dropped before it can change this session's state.
     */
    private val dualGate = DualSessionGate()

    /** True only when every dual output is LIVE. [update] reads this in dual mode. */
    @Volatile
    private var dualOverallLive = false

    /** Outputs currently inside a bounded recovery. Used only to report a recovery once. */
    private val dualRecovering = HashSet<String>()

    /** Callbacks from one dual session, marshalled onto the service handler. */
    private inner class DualCallbacks(private val token: Long) : DualOutputEngine.Callbacks {
        override fun onCaptureEvent(detail: String) {
            // Engine events are bounded lifecycle edges, never per-frame posts.
            val at = SystemClock.elapsedRealtime()
            handler.post {
                if (!dualGate.accepts(token)) return@post
                guardDiagnosticAction {
                    diagnostics.record(diagnosticToken, DiagnosticEventId.CAPTURE_STAGE,
                        detail, at)
                }
            }
        }

        override fun onCaptureInterrupted(projection: Any?, reason: String) {
            handler.post {
                if (dualGate.accepts(token) && !stopping && activeDualEngine != null &&
                    projection != null && activeProjection === projection)
                    interruptCaptureFrom("dual_" + reason)
            }
        }

        override fun onCaptureFrame(projection: Any) {
            handler.post {
                if (!dualGate.accepts(token) || stopping || activeProjection !== projection || activeDualEngine == null) return@post
                val advanced = CaptureSessionPolicy.onFramesResumed(captureState)
                if (advanced != captureState) {
                    captureState = advanced
                    handler.removeCallbacks(reauthTimeout)
                    recordDiagnostic(DiagnosticEventId.CAPTURE_RECOVERED,
                        "fresh independent projection producer frame acquired; encoder and delivery unverified")
                    update("Screen capture resumed • verifying video output")
                }
            }
        }

        override fun onVideoFormat(id: String, encoderGeneration: Long, width: Int, height: Int, error: String?) {
            handler.post {
                if (!dualGate.accepts(token) || stopping ||
                    activeDualEngine?.isCurrentEncoderGeneration(id, encoderGeneration) != true) return@post
                if (error != null) {
                    stopBroadcast("Output orientation mismatch · ${dualLabels[id] ?: id}: $error")
                    return@post
                }
                dualVerifiedCanvases[id] = width to height
                recordPreparedEncoders(dualLabels.entries.joinToString("\n") { (outputId, label) ->
                    dualVerifiedCanvases[outputId]?.let { (w, h) ->
                        "$label: ${if (w > h) "LANDSCAPE" else "PORTRAIT"} · ${w}x$h · codec output format verified"
                    } ?: "$label: waiting for codec output format"
                })
                update(currentMessage)
            }
        }

        override fun onPipelineBitrate(id: String, bps: Long) {
            handler.post {
                if (!dualGate.accepts(token) || stopping) return@post
                if (activeDualEngine?.lifecycle()?.byId(id)?.state != PipelineState.LIVE) return@post
                dualMeasuredBitrates[id] = bps
                lastBitrate = dualPrimaryBitrate()
                update(currentMessage)
            }
        }

        override fun onPipelineLive(id: String) {
            handler.post {
                if (!dualGate.accepts(token)) return@post
                connectedYouTubeFeeds.add(id)
                val broadcastId = directBroadcastId
                val verticalSelected = dualLabels.containsKey(YouTubeDualVerticalSettings.OUTPUT_ID)
                if (!broadcastId.isNullOrBlank() && !liveTransitionFired && !stopping &&
                    YouTubeDualStreamPolicy.readyForLiveTransition(connectedYouTubeFeeds, verticalSelected)
                ) {
                    liveTransitionFired = true
                    recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION,
                        "selected YouTube feeds connected; requesting YouTube LIVE")
                    startDirectLiveVerification(broadcastId)
                }
                if (dualRecovering.remove(id)) {
                    recordDiagnostic(
                        DiagnosticEventId.RECOVERY_SUCCEEDED,
                        "output ${dualLabels[id] ?: id} recovered and is live again"
                    )
                }
                recomputeDualAggregate()
            }
        }

        override fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason) {
            handler.post {
                if (!dualGate.accepts(token) || stopping) return@post
                connectedYouTubeFeeds.remove(id)
                dualMeasuredBitrates.remove(id)
                lastBitrate = dualPrimaryBitrate()
                val label = dualLabels[id] ?: id
                dualRecovering.add(id)
                recordDiagnostic(
                    DiagnosticEventId.RETRY_SCHEDULED,
                    "output $label reconnecting, attempt $attempt of ${OutputReconnectPolicy.MAX_ATTEMPTS}: " +
                        reason.describe()
                )
                recomputeDualAggregate()
            }
        }

        override fun onPipelineFailed(id: String, reason: FailureReason) {
            handler.post {
                if (!dualGate.accepts(token)) return@post
                connectedYouTubeFeeds.remove(id)
                dualMeasuredBitrates.remove(id)
                lastBitrate = dualPrimaryBitrate()
                val label = dualLabels[id] ?: id
                recordDiagnostic(
                    DiagnosticEventId.SECONDARY_FAILED,
                    "output $label failed: " + reason.describe()
                )
                val engine = activeDualEngine
                // A failed destination must not stop healthy or recovering siblings.
                recomputeDualAggregate()
                if (engine != null && !engine.lifecycle().sessionShouldContinue) {
                    stopBroadcast("All outputs stopped: " + reason.describe())
                }
            }
        }

        override fun onRenderFps(fps: Double) {
            handler.post {
                if (!dualGate.accepts(token)) return@post
                currentDualFps = fps
            }
        }

        override fun onAllPipelinesEnded() {
            handler.post {
                if (!dualGate.accepts(token)) return@post
                recomputeDualAggregate()
            }
        }
    }

    /**
     * Honest per-output status while the dual engine runs. LIVE only when
     * every output is connected. A partial state names how many are live.
     */
    private fun recomputeDualAggregate() {
        // A late callback from an engine this service already released
        // must never repaint "LIVE" over a stopped session.
        if (stopping) return
        val engine = activeDualEngine ?: return
        val lifecycle = engine.lifecycle()
        val total = lifecycle.pipelines.size
        val live = lifecycle.pipelines.count { it.state == PipelineState.LIVE }
        if (lifecycle.anyLive) dualFullyLive = true
        // Full LIVE still requires every output. Once media flows, report PARTIAL
        // honestly while a sibling starts, recovers, or has failed.
        val overall = lifecycle.sessionOverall(startupComplete = dualFullyLive)
        val message = when {
            captureState.phase == CapturePhase.RECOVERING ->
                CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE + " · " + lifecycle.describe()
            CaptureSessionPolicy.isInterrupted(captureState.phase) ->
                CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE + " · " + lifecycle.describe()
            else -> when (overall) {
            SessionOverall.LIVE -> "Sending encoded video · " + lifecycle.describe()
            SessionOverall.PARTIAL ->
                BroadcastStatusMessages.partlyLive(live, total) + " · " + lifecycle.describe()
            SessionOverall.ENDED -> "All outputs ended · " + lifecycle.describe()
            // Nothing is live right now, but at least one output is retrying on its own.
            SessionOverall.RECONNECTING ->
                BroadcastStatusMessages.DUAL_RECONNECTING_PREFIX + lifecycle.describe()
            SessionOverall.CONNECTING -> when {
                // Never the word "live" on its own while startup is incomplete.
                live > 0 -> "Connecting, $live of $total live · " + lifecycle.describe()
                // Connected but no media yet: say exactly that.
                lifecycle.pipelines.any { it.state == PipelineState.CONNECTED } ->
                    "Connected, waiting for media · " + lifecycle.describe()
                else -> BroadcastStatusMessages.CONNECTING
            }
            }
        }
        dualOverallLive = overall == SessionOverall.LIVE
        streamingConfirmed = live > 0
        publishState(dualOverallLive, message, 0L)
        // update() reads [dualOverallLive] in dual mode, so it cannot overwrite
        // the aggregate with the single-output formula.
        update(message)
    }

    @Volatile
    private var currentDualFps: Double = 0.0

    /**
     * Each dual feed's own state, taken from the dual lifecycle. The single-output
     * primary is never set on the dual path, so it cannot report the real state.
     */
    private fun dualOutputStatuses(): List<OutputAggregate.OutputStatus> {
        val engine = activeDualEngine ?: return emptyList()
        val requiredIds = mutableSetOf<String>()
        val verifiedIds = mutableSetOf<String>()
        val statuses = engine.lifecycle().pipelines.mapIndexed { slot, pipeline ->
            val state = when (pipeline.state) {
                PipelineState.IDLE -> OutputAggregate.OutputState.IDLE
                PipelineState.STARTING, PipelineState.CONNECTED -> OutputAggregate.OutputState.CONNECTING
                PipelineState.LIVE -> OutputAggregate.OutputState.LIVE
                PipelineState.RECONNECTING -> OutputAggregate.OutputState.RECONNECTING
                PipelineState.FAILED -> OutputAggregate.OutputState.FAILED
                PipelineState.STOPPED -> OutputAggregate.OutputState.STOPPED
            }
            if (!pipeline.state.isTerminal) requiredIds += pipeline.id
            val now = SystemClock.elapsedRealtime()
            val observation = engine.deliveryWithLineage(slot, now)
            val delivery = observation?.first
            val base = OutputAggregate.OutputStatus(
                label = dualLabels[pipeline.id] ?: pipeline.id,
                state = state,
                bitrateBps = dualMeasuredBitrates[pipeline.id] ?: 0L,
                reconnects = pipeline.reconnectAttempts,
                providerIdentity = dualProviderIdentities[pipeline.id] ?: RtmpProviderIdentity.GENERIC_RTMP,
                detail = pipeline.failure?.describe() ?: dualVerifiedCanvases[pipeline.id]?.let { (w, h) ->
                    "${w}x$h codec · ${if (w > h) "landscape" else "portrait"}" +
                        (dualMeasuredBitrates[pipeline.id]?.takeIf { it > 0L }?.let { " · ${it / 1000} kbps measured" } ?: "")
                } ?: dualMeasuredBitrates[pipeline.id]?.takeIf { pipeline.state == PipelineState.LIVE && it > 0L }?.let { "${it / 1000} kbps measured" } ?: ""
            )
            val audioMatch = engine.audioLineage(slot, observation, now)
            val assessed = SessionMediaAssessment.direct(base, captureState.phase, engine.captureHealthName == "RUNNING",
                delivery, observation?.second, engine.audioRequired, engine.audioEvidence(), audioMatch, slot,
                SystemClock.elapsedRealtime(), now)
            if (assessed.directMediaReady) verifiedIds += pipeline.id
            assessed.output
        }
        if (requiredIds.isNotEmpty() && captureState.awaitingDownstreamProof) {
            val nextCaptureState = CaptureSessionPolicy.onDownstreamMediaVerified(captureState, verifiedIds, requiredIds)
            if (!nextCaptureState.awaitingDownstreamProof && nextCaptureState.phase == CapturePhase.ACTIVE) {
                recordDiagnostic("DOWNSTREAM_RECOVERY_VERIFIED", "generation=${nextCaptureState.captureGeneration} destinations=${verifiedIds.size}/${requiredIds.size}")
            }
            captureState = nextCaptureState
        }
        return statuses
    }

    /**
     * The per-output aggregate for the status line, notification and saved state.
     * Dual sessions report every feed; the single-output path is unchanged.
     */
    private fun currentOutputAggregate(): OutputAggregate.Aggregate {
        val statuses = dualOutputStatuses()
        return if (statuses.isNotEmpty()) {
            OutputAggregate.combineAll(statuses.first(), statuses.drop(1))
        } else {
            OutputAggregate.combineAll(
                primaryOutputStatus(), listOf(secondaryOutputStatus()) + extraOutputStatuses()
            )
        }
    }

    /**
     * Phase 08 (live-join revalidation) helpers — honest, measured.
     *
     * The service never fabricates a live-join measurement: the shared encoder's
     * own samples (recentFps + real window) are fenced by session identity.
     */
    private fun liveJoinMembershipIds(excludeId: String? = null): List<String> = buildList {
        // The planned profile is a single shared picture; the membership is the set
        // of destination slots this session intends to keep alive.
        if (excludeId != "primary") add("primary")
        if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed && excludeId != "secondary") add("secondary")
        for (slot in extraSlots) {
            val id = "extra-${slot.index}"
            if (!slot.failed && id != excludeId) add(id)
        }
    }

    /**
     * Honest per-destination socket-write throughput across the live session
     * (kbps), gated by real freshness windows. Absent evidence stays null.
     */
    private fun measuredSocketThroughputKbps(stream: MultiRtmpStream, nowMs: Long): Long? {
        var total = 0.0
        fun isFresh(sampledAtMs: Long?): Boolean =
            sampledAtMs != null && sampledAtMs >= 0L && nowMs - sampledAtMs <= 15_000L
        val primaryRate = healthMonitor.socketWriteBps
        if (primaryRate != null && isFresh(healthMonitor.lastSampleAtMs)) total += primaryRate
        val secondaryRate = secondaryHealthMonitor.socketWriteBps
        if (!secondaryStreamUrl.isNullOrBlank() && !secondaryFailed && secondaryRate != null &&
            isFresh(secondaryHealthMonitor.lastSampleAtMs)) total += secondaryRate
        for (slot in extraSlots) {
            if (slot.failed) continue
            val snapshot = try { stream.deliveryReadinessSnapshot(slot.index + 2) } catch (_: Exception) { null }
            val rate = slot.sharedNetworkEvidence(slot.index + 2, snapshot?.generation, requireGeneration = true).socketWriteBps
            if (rate != null && rate.isFinite() && rate >= 0.0) total += rate
        }
        if (total <= 0.0) return null
        return (total / 1_000.0).toLong()
    }

    /**
     * Measured aggregate workload for the live full batch (membership × shared picture).
     * Built from the service's own honest FPS window; never fabricated. Fresh evidence
     * is what makes a future VERIFIED claim possible — absent here, admission proceeds
     * as ADMITTED_UNVERIFIED (honest).
     */
    private fun measuredLiveSummary(nowMs: Long, excludeId: String? = null): com.jubersaleem.mobilegamingstreamer.capture.ActiveWorkloadSummary.Summary {
        val planned = classicPlannedProfile
        if (planned == null) return com.jubersaleem.mobilegamingstreamer.capture.ActiveWorkloadSummary.summarize(
            emptyList(), nowMs, currentGenerations = emptyMap())
        val ids = liveJoinMembershipIds(excludeId)
        val sharedFps = recentEncoderFps.value(activeSessionToken, nowMs)
        val windowMs = if (sharedMeasuredWindowMs > 0L && sharedMeasuredSampledAtMs > 0L)
            sharedMeasuredWindowMs else 0L
        val atMs = if (sharedMeasuredSampledAtMs > 0L) sharedMeasuredSampledAtMs else -1L
        val entries = ids.map { id ->
            val transportUp = when (id) {
                "primary" -> primaryConfirmed
                "secondary" -> secondaryConfirmed
                else -> extraSlots.firstOrNull { "extra-${it.index}" == id }?.status()?.state ==
                    OutputAggregate.OutputState.LIVE
            }
            com.jubersaleem.mobilegamingstreamer.capture.WorkloadSummaryBuilder.Input(
                id = id,
                profile = planned,
                running = !stopping,
                active = true,
                terminal = false,
                transportUp = transportUp,
                measuredFps = sharedFps,
                encoderGeneration = activeSessionToken,
                lastMeasuredAtMs = atMs,
                windowMs = if (sharedFps > 0 && atMs >= 0L) windowMs else 0L,
                failure = null
            )
        }
        val rows = com.jubersaleem.mobilegamingstreamer.capture.WorkloadSummaryBuilder.entries(entries)
        return com.jubersaleem.mobilegamingstreamer.capture.ActiveWorkloadSummary.summarize(
            rows, nowMs, currentGenerations = ids.associateWith { activeSessionToken })
    }

    /**
     * Full-aggregate live-join evaluation with measured existing evidence.
     * Never-refuse path supplies loud refusals for the candidate only; the
     * healthy siblings are never touched.
     */
    private fun evaluateLiveJoin(
        candidateId: String,
        stream: MultiRtmpStream,
        planned: com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile,
        existing: com.jubersaleem.mobilegamingstreamer.capture.ActiveWorkloadSummary.Summary,
        nowMs: Long
    ): com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Decision {
        val capacity = com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Capacity(
            maxDestinations = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS,
            measuredUplinkKbps = measuredSocketThroughputKbps(stream, nowMs),
            safety = com.jubersaleem.mobilegamingstreamer.capture.SessionAdmission.safetyFrom(
                DeviceVitals.readThermalConstraints(this)))
        return com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.evaluate(
            existing, planned, capacity, nowMs)
    }

    /** Loud, armed-but-never-harmful refusal for a candidate join. */
    private fun refuseLiveJoin(candidateLabel: String, id: String, reason: String) {
        recordDiagnostic(DiagnosticEventId.SECONDARY_FAILED, "$candidateLabel: $id — $reason")
        Log.w(TAG, sanitizeDiagnosticText("$id refused: $reason"))
    }

    /**
     * N4: attach the second output to the running encoder (one
     * capture, one encoder, two independent RTMP sockets). Runs
     * after the primary `startStream`; the secondary handshake
     * proceeds in parallel on its own checker/driver/budget.
     */
    private fun startSecondaryIfConfigured(stream: MultiRtmpStream) {
        val url = secondaryStreamUrl
        if (url.isNullOrBlank()) {
            secondaryDetail = ""
            return
        }
        // Phase 08 (live-join revalidation): before the secondary output
        // commits to the running encoder, confirm the full measured aggregate
        // still fits the session. Refused joins fail loudly WITHOUT touching the
        // healthy primary; the reservation is held atomically across allocation
        // and revalidated before the commit, and released on success/failure.
        val shared = classicPlannedProfile
        if (shared != null) {
            val nowMs = SystemClock.elapsedRealtime()
            val existing = measuredLiveSummary(nowMs, excludeId = "secondary")
            val decision = evaluateLiveJoin("secondary", stream, shared, existing, nowMs)
            if (decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.UNSUPPORTED ||
                decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.TEMPORARILY_REFUSED ||
                decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE) {
                refuseLiveJoin(secondaryLabel, "secondary", decision.reason)
                secondaryDetail = "not started: ${decision.reason}"
                failSecondaryOutput("not started: ${decision.reason}")
                return
            }
            val registry = joinRegistry ?: com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry(
                activeSessionToken, com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS).also { joinRegistry = it }
            val reservation = registry.tryAcquire("secondary", activeSessionToken)
            if (reservation == null || !registry.isValid(reservation, activeSessionToken) ||
                stopping || activeSessionToken != reservation.sessionId) {
                registry.release(reservation)
                refuseLiveJoin(secondaryLabel, "secondary",
                    "concurrent-join capacity reservation refused; the secondary destination was not committed")
                secondaryDetail = "not started: concurrent-join capacity reservation refused"
                failSecondaryOutput("not started: concurrent-join capacity reservation refused")
                return
            }
            Log.i(TAG, "secondary live-join admission: ${decision.verdict} (${decision.projection?.groupCount} group(s), ${decision.projection?.encoderPixelsPerSecond} px/s, ${decision.projection?.uplinkKbps} kbps)")
            try {
                secondaryConfirmed = false
                secondaryFailed = false
                secondaryFailureDetail = ""
                secondaryBitrate = 0L
                secondaryLastPositiveBitrateAt = 0L
                secondaryDetail = "connecting…"
                secondaryRecoveredAwaitingVideo = false
                secondaryStartupDeadlineMs = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS
                recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel attaching to live encoder")
                stream.startSecondaryStream(url)
            } catch (error: Exception) {
                Log.w(TAG, sanitizeDiagnosticText("secondary start failed") + " (" + error.javaClass.simpleName + ")")
                failSecondaryOutput("start failed")
            } finally {
                registry.release(reservation)
            }
            return
        }
        // Legacy path (no planned profile): no admission achievable — delegate to the
        // historical behavior.
        secondaryConfirmed = false
        secondaryFailed = false
        secondaryFailureDetail = ""
        secondaryBitrate = 0L
        secondaryLastPositiveBitrateAt = 0L
        secondaryDetail = "connecting…"
        secondaryRecoveredAwaitingVideo = false
        secondaryStartupDeadlineMs = SystemClock.elapsedRealtime() + STARTUP_TIMEOUT_MS
        recordDiagnostic(DiagnosticEventId.SECONDARY_OUTPUT, "$secondaryLabel attaching to live encoder")
        try {
            stream.startSecondaryStream(url)
        } catch (error: Exception) {
            Log.w(TAG, sanitizeDiagnosticText("secondary start failed") + " (" + error.javaClass.simpleName + ")")
            failSecondaryOutput("start failed")
        }
    }

    /**
     * Part E: attach outputs #3+ to the running encoder. Every URL was
     * validated before the start (an invalid one refuses the whole
     * session, same as the secondary rule); every slot owns its
     * checker, retry budget, driver, and confirmation. A slot failure
     * is loud and output-scoped (see [failExtraOutput]).
     */
    private fun startExtrasIfConfigured(stream: MultiRtmpStream) {
        stopExtraSlots()
        val urls = pendingExtraUrls
        pendingExtraUrls = emptyList()
        val labels = pendingExtraLabels
        pendingExtraLabels = emptyList()
        urls.forEachIndexed { position, url ->
            if (stopping) return@forEachIndexed
            val label = labels.getOrNull(position)?.ifBlank { null } ?: "Stream ${position + 3}"
            // Phase 08 (live-join revalidation): before a new extra output
            // commits to the running encoder, confirm the MEASURED full aggregate
            // still fits the session's budget. Refused outputs fail loudly WITHOUT
            // touching the healthy siblings; the capacity view is re-derived from
            // the live measured aggregate, never from stale numbers.
            val candidateId = "extra-$position"
            val shared = classicPlannedProfile
            var reservation: com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry.Token? = null
            var registry: com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry? = null
            if (shared != null) {
                val nowMs = SystemClock.elapsedRealtime()
                val existing = measuredLiveSummary(nowMs)
                val decision = evaluateLiveJoin(candidateId, stream, shared, existing, nowMs)
                if (decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.UNSUPPORTED ||
                    decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.TEMPORARILY_REFUSED ||
                    decision.verdict == com.jubersaleem.mobilegamingstreamer.capture.AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE) {
                    refuseLiveJoin(label, candidateId, decision.reason)
                    return@forEachIndexed
                }
                registry = joinRegistry ?: com.jubersaleem.mobilegamingstreamer.capture.JoinReservationRegistry(
                    activeSessionToken, com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS).also { joinRegistry = it }
                reservation = registry.tryAcquire(candidateId, activeSessionToken)
                if (reservation == null || !registry.isValid(reservation, activeSessionToken) ||
                    stopping || activeSessionToken != reservation.sessionId) {
                    registry.release(reservation)
                    refuseLiveJoin(label, candidateId,
                        "concurrent-join capacity reservation refused; the extra destination was not committed")
                    return@forEachIndexed
                }
                Log.i(TAG, "extra live-join admission: ${decision.verdict} (${decision.projection?.groupCount} group(s), ${decision.projection?.encoderPixelsPerSecond} px/s, ${decision.projection?.uplinkKbps} kbps)")
            }
            // The checker needs the slot and the slot needs the engine
            // index: the box breaks the cycle (no callback can fire
            // before the socket connects, so the null window is safe).
            val slotRef = arrayOfNulls<ExtraOutputSlot>(1)
            val index = try {
                stream.addExtraOutput(extraChecker(slotRef))
            } catch (_: Exception) {
                registry?.release(reservation)
                recordDiagnostic(DiagnosticEventId.SECONDARY_FAILED, "$label: engine refused the output")
                return@forEachIndexed
            }
            val slot = ExtraOutputSlot(
                label = label,
                index = index,
                socket = extraSocket(stream, index),
                timer = extraTimer(index, slotRef),
                clockMs = { SystemClock.elapsedRealtime() },
                stopping = { stopping },
                listener = extraListener()
            )
            slotRef[0] = slot
            extraSlots.add(slot)
            try {
                slot.start(url)
            } finally {
                // Once the destination is committed to the session it is tracked by
                // the aggregate, not the reservation — release exactly once.
                registry?.release(reservation)
            }
        }
    }

    /** Thin library adapter: forwards one slot's callbacks into its `onXxx` methods. */
    private fun extraChecker(slotRef: Array<ExtraOutputSlot?>): ConnectChecker {
        return object : ConnectChecker {
            override fun onConnectionStarted(url: String) {
                try {
                    slotRef[0]?.onConnectionStarted()
                } catch (_: Exception) {
                }
            }

            override fun onConnectionSuccess() {
                try {
                    slotRef[0]?.onConnectionSuccess()
                } catch (_: Exception) {
                }
            }

            override fun onConnectionFailed(reason: String) {
                try {
                    slotRef[0]?.onConnectionFailed(reason, display != null)
                } catch (_: Exception) {
                }
            }

            override fun onDisconnect() {
                try {
                    slotRef[0]?.onDisconnect()
                } catch (_: Exception) {
                }
            }

            override fun onAuthError() {
                try {
                    slotRef[0]?.onAuthError()
                } catch (_: Exception) {
                }
            }

            override fun onAuthSuccess() {
                try {
                    slotRef[0]?.onAuthSuccess()
                } catch (_: Exception) {
                }
            }

            override fun onNewBitrate(bitrate: Long) {
                try {
                    slotRef[0]?.onNewBitrate(bitrate)
                } catch (_: Exception) {
                }
            }
        }
    }

    /** Socket seam behind one extra engine output. */
    private fun extraSocket(stream: MultiRtmpStream, index: Int): ExtraOutputSocket {
        return object : ExtraOutputSocket {
            override fun connect(url: String) = stream.startExtraStream(index, url)

            override fun disconnect() {
                try {
                    stream.stopExtraStream(index)
                } catch (_: Exception) {
                }
            }

            override fun setReTries(count: Int) {
                try {
                    stream.getExtraStreamClient(index)?.setReTries(count)
                } catch (_: Exception) {
                }
            }

            override fun reTry(reason: String): Boolean {
                return try {
                    stream.getExtraStreamClient(index)?.reTry(0L, reason) == true
                } catch (_: Exception) {
                    false
                }
            }
        }
    }

    /** Retry-timer seam behind one extra output (one runnable per slot). */
    private fun extraTimer(index: Int, slotRef: Array<ExtraOutputSlot?>): RecoveryTimer {
        return object : RecoveryTimer {
            override fun schedule(delayMs: Long) {
                val runnable = extraRunnables.getOrPut(index) {
                    Runnable {
                        try {
                            slotRef[0]?.onRetryTimerFired(display != null)
                        } catch (_: Exception) {
                        }
                    }
                }
                handler.removeCallbacks(runnable)
                handler.postDelayed(runnable, delayMs)
            }

            override fun cancel() {
                extraRunnables[index]?.let { handler.removeCallbacks(it) }
            }
        }
    }

    /** Slot listener: aggregate truth, loud failure, diagnostics, keyframes. */
    private fun extraListener(): ExtraOutputSlot.Listener {
        return object : ExtraOutputSlot.Listener {
            override fun onStatusChanged(slot: ExtraOutputSlot) {
                recomputeAggregate()
                maybeFireLiveTransition()
                maybeRestoreOverlayOnConfirm()
                update(currentMessage)
            }

            override fun onFailed(slot: ExtraOutputSlot, message: String) {
                failExtraOutput(slot, message)
            }

            override fun onDiagnostic(slot: ExtraOutputSlot, id: String, detail: String) {
                recordDiagnostic(id, detail)
            }

            override fun onRequestKeyframe() {
                try {
                    display?.requestKeyframe()
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Fail one extra output (any terminal slot event). Loud: the
     * aggregate republishes with the failure named. Ends the session
     * only when nothing live-capable remains anywhere.
     */
    private fun failExtraOutput(slot: ExtraOutputSlot, message: String) {
        recomputeAggregate()
        recordDiagnostic(DiagnosticEventId.SECONDARY_FAILED, "${slot.label}: $message")
        Log.e(TAG, "Extra output failed: " + sanitizeDiagnosticText(message))
        val extras = listOf(secondaryOutputStatus()) + extraOutputStatuses()
        if (OutputAggregate.sessionExhaustedAll(primaryOutputStatus(), extras)) {
            stopBroadcast(
                "${slot.label} output failed (${slot.failureDetail}). " +
                    "No live output remains — tap GO LIVE for a fresh session."
            )
        } else {
            val survivor = when {
                !primaryFailed -> primaryLabel
                secondaryKeepsSession() -> secondaryLabel
                else -> extraSlots.firstOrNull { !it.failed }?.label ?: primaryLabel
            }
            update("${slot.label} output failed (${slot.failureDetail}). Continuing on $survivor.")
        }
    }

    /**
     * Extra-output observational sampling (same tick, same monitor
     * math as the primary/secondary); bytes alone do not confirm video.
     */
    private fun sampleExtraOutputs() {
        val stream = display ?: return
        for (slot in extraSlots) {
            val client = try {
                stream.getExtraStreamClient(slot.index)
            } catch (_: Exception) {
                null
            } ?: continue
            val telemetry = object : ExtraOutputTelemetry {
                override fun transportGeneration(): Long? = stream.deliveryReadinessSnapshot(slot.index + 2)?.generation
                override fun bytesSend(): Long = client.getBytesSend()
                override fun sentVideo(): Long = client.getSentVideoFrames()
                override fun sentAudio(): Long = client.getSentAudioFrames()
                override fun droppedVideo(): Long = client.getDroppedVideoFrames()
                override fun droppedAudio(): Long = client.getDroppedAudioFrames()
                override fun queueItems(): Int = client.getItemsInCache()
                override fun queueBytesOut(): Long = client.getQueueBytesOut()
                override fun congested(): Boolean = client.hasCongestion()
                override fun deliveryGeneration(): Long? =
                    stream.deliveryReadinessSnapshot(slot.index + 2)?.generation
                override fun lastVideoMs(): Long? =
                    stream.deliveryReadinessSnapshot(slot.index + 2)?.lastVideoMs
                override fun lastAudioMs(): Long? =
                    stream.deliveryReadinessSnapshot(slot.index + 2)?.lastAudioMs
            }
            try {
                slot.sample(telemetry, lastPositiveFpsAt)
            } catch (_: Exception) {
            }
        }
    }

    /** Detach every extra output (teardown + session reset). Never throws. */
    private fun stopExtraSlots() {
        for ((_, runnable) in extraRunnables) {
            try {
                handler.removeCallbacks(runnable)
            } catch (_: Exception) {
            }
        }
        extraRunnables.clear()
        for (slot in extraSlots) {
            try {
                slot.stop()
            } catch (_: Exception) {
            }
        }
        extraSlots.clear()
        // Release any in-flight join reservations: teardown is a release-all path.
        joinRegistry?.releaseAll()
    }

    /** Short tails for outputs #3+ ("Kick live • Backup retry 1/5"). */
    private fun extrasCompactLine(): String = extraOutputStatuses()
        .filter { it.state != OutputAggregate.OutputState.IDLE }
        .joinToString(" • ") { OutputAggregate.describe(it) }

    /**
     * N3/N6 Direct control plane: best-effort live/complete
     * transitions plus the 1-unit/minute stats poll on ONE worker
     * thread. Runs only when the session provisioned a YouTube
     * broadcast; every failure path warns (diagnostics + dashboard)
     * and never touches the RTMP session.
     */
    private fun startDirectControlPlane() {
        stopDirectWorker()
        val broadcastId = directBroadcastId
        if (broadcastId.isNullOrBlank()) return
        WidgetMetricsBus.markViewerCount(null)
        WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.LOADING)
        directWorkerStop = false
        val workerToken = directStatsGate.begin()
        val worker = Thread({
            // Quota-optimization task pacing (YouTubeSessionTelemetry,
            // unit-tested): the user's mode — 5 min normal (default),
            // 10 min battery saver, or MANUAL (no automatic polls; the
            // REFRESH action wakes this worker). Failures back off
            // 10 min; quota exhaustion retries every 5 min with the
            // cached values kept and marked stale. External-end
            // detection rides the SAME combined videos.list response
            // (actualEndTime) — no second liveBroadcasts.list per
            // cycle. Exactly ONE stats poll job exists per session and
            // it dies with the session (stopDirectWorker).
            var first = true
            var softFails = 0
            while (!directWorkerStop && directStatsGate.accepts(workerToken)) {
                val delay = if (first) {
                    YouTubeSessionTelemetry.FIRST_POLL_DELAY_MS
                } else {
                    YouTubeSessionTelemetry.statsIntervalMs(
                        ytStatsMode, softFails, ytQuotaExhausted
                    ) ?: Long.MAX_VALUE
                }
                // MANUAL (or exhausted-with-manual) parks the loop on a
                // 1 s granularity wait until a manual refresh or stop.
                if (delay == Long.MAX_VALUE) {
                    var waited = 0L
                    while (!directWorkerStop && directStatsGate.accepts(workerToken) && !ytManualPollPending && waited < 600_000L) {
                        try { Thread.sleep(1_000L) } catch (_: InterruptedException) {
                            if (directWorkerStop || !directStatsGate.accepts(workerToken)) return@Thread
                        }
                        waited += 1_000L
                    }
                    if (directWorkerStop || !directStatsGate.accepts(workerToken)) break
                    if (!ytManualPollPending) continue
                } else {
                    try {
                        Thread.sleep(delay)
                    } catch (_: InterruptedException) {
                        // A manual refresh (or stop) interrupts the sleep:
                        // fall through — the flags below decide.
                    }
                }
                if (directWorkerStop || !directStatsGate.accepts(workerToken)) break
                first = false
                val manual = ytManualPollPending
                ytManualPollPending = false
                try {
                    when (pollDirectStatsOnce(broadcastId, workerToken)) {
                        true -> softFails = 0
                        false -> softFails += 1
                    }
                } catch (_: Exception) {
                }
                if (manual) handler.post { if (directStatsGate.accepts(workerToken)) update(currentMessage) }
                if (directWorkerStop || stopping || !directStatsGate.accepts(workerToken)) break
            }
        }, "MGS-DirectStats")
        worker.isDaemon = true
        directWorker = worker
        worker.start()
    }

    private val directStatsGate = DualSessionGate()

    private fun stopDirectWorker() {
        directStatsGate.invalidate()
        directWorkerStop = true
        try {
            directWorker?.interrupt()
        } catch (_: Exception) { }
        // Interrupt does not reliably unblock HttpURLConnection; close this
        // session's stats socket before a replacement worker can begin.
        try { directStatsTransport.cancelActiveRequests() } catch (_: Exception) { }
        directWorker = null
    }

    private fun stopDirectLiveVerification() {
        directLiveVerifyStop = true
        try {
            directLiveVerifyWorker?.interrupt()
        } catch (_: Exception) { }
        directLiveVerifyWorker = null
    }

    private fun setDirectPhase(
        phase: String,
        detail: String = directPhaseDetail,
        liveConfirmed: Boolean = directLiveConfirmed,
        publish: Boolean = true
    ) {
        directPhase = phase
        directPhaseDetail = sanitizeDiagnosticText(detail)
        directLiveConfirmed = liveConfirmed
        recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION, "phase=$phase $detail".trim())
        if (publish) {
            handler.post { try { update(currentMessage) } catch (_: Exception) { } }
        }
    }

    /** First confirmed encoder frames: start authoritative YouTube LIVE verification. */
    private fun maybeFireLiveTransition() {
        val broadcastId = directBroadcastId
        if (broadcastId.isNullOrBlank() || liveTransitionFired) return
        liveTransitionFired = true
        if (directPhase == com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STARTING ||
            directPhase == com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.RECONNECTING
        ) {
            setDirectPhase(
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STARTING,
                "Encoder output confirmed; verifying YouTube broadcast is live…",
                liveConfirmed = directLiveConfirmed
            )
        }
        startDirectLiveVerification(broadcastId)
    }

    /**
     * Authoritative Direct verification: do not treat first frames as
     * proof. Poll the exact broadcast until YouTube reports it live,
     * fails terminally, or stop/timeout occurs. Best-effort LIVE
     * transition requests are retried while waiting.
     */
    private fun startDirectLiveVerification(broadcastId: String) {
        stopDirectLiveVerification()
        directLiveVerifyStop = false
        val worker = Thread({
            fun ownsVerification(): Boolean = directLiveVerifyWorker === Thread.currentThread() && !directLiveVerifyStop && !stopping
            fun verifyPhase(phase: String, detail: String, liveConfirmed: Boolean) {
                if (ownsVerification()) setDirectPhase(phase, detail, liveConfirmed)
            }
            val startup = com.jubersaleem.mobilegamingstreamer.direct.YouTubeLiveStartup(broadcastId)
            val deadlineMs = SystemClock.elapsedRealtime() + DIRECT_LIVE_VERIFY_TIMEOUT_MS
            while (ownsVerification()) {
                if (SystemClock.elapsedRealtime() >= deadlineMs) {
                    verifyPhase(com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED,
                        startup.timeoutDetail(), liveConfirmed = false)
                    return@Thread
                }
                val token = when (val auth = ChatManagerHolder.directTokens(this).authorizeSilently()) {
                    is SilentAuth.Granted -> auth.accessToken
                    else -> {
                        // Sign-in needs a user action, so YouTube status is
                        // unavailable. The deadline still applies here: the
                        // old path skipped it and left CONNECTING forever.
                        if (com.jubersaleem.mobilegamingstreamer.direct.DirectLiveConfirmation
                                .verifyDeadlinePassed(SystemClock.elapsedRealtime(), deadlineMs)
                        ) {
                            verifyPhase(
                                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED,
                                com.jubersaleem.mobilegamingstreamer.direct.DirectLiveConfirmation.SIGN_IN_UNAVAILABLE_DETAIL,
                                liveConfirmed = false
                            )
                            return@Thread
                        }
                        verifyPhase(
                            com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STARTING,
                            "Waiting for YouTube sign-in to verify broadcast…",
                            liveConfirmed = false
                        )
                        if (!sleepDirectVerify(DIRECT_LIVE_VERIFY_POLL_MS)) return@Thread
                        continue
                    }
                }
                if (!ownsVerification()) return@Thread
                val result = startup.poll(
                    UrlConnectionTransport(), token, SystemClock.elapsedRealtime(),
                    ownsSession = ::ownsVerification,
                    spend = { cost -> ownsVerification() && directSpend(cost) }
                )
                if (!ownsVerification()) return@Thread
                if (result.authRejected) ChatManagerHolder.directTokens(this).dropCached(token)
                when (result.state) {
                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeLiveStartup.State.CANCELLED -> return@Thread
                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeLiveStartup.State.LIVE -> {
                        verifyPhase(com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.LIVE,
                            result.detail, liveConfirmed = true)
                        return@Thread
                    }
                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeLiveStartup.State.FAILED -> {
                        verifyPhase(com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED,
                            result.detail, liveConfirmed = false)
                        return@Thread
                    }
                    com.jubersaleem.mobilegamingstreamer.direct.YouTubeLiveStartup.State.WAITING -> {
                        val phase = if (recoveryDriver.state.phase == StreamPhase.RECONNECTING)
                            com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.RECONNECTING
                        else com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STARTING
                        verifyPhase(phase, "Waiting for YouTube LIVE confirmation: ${result.detail}", liveConfirmed = false)
                    }
                }
                if (SystemClock.elapsedRealtime() >= deadlineMs) {
                    verifyPhase(
                        com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED,
                        startup.timeoutDetail(),
                        liveConfirmed = false
                    )
                    return@Thread
                }
                if (!sleepDirectVerify(startup.nextPollDelayMs())) return@Thread
            }
        }, "MGS-DirectLiveVerify")
        worker.isDaemon = true
        directLiveVerifyWorker = worker
        worker.start()
    }

    private fun sleepDirectVerify(ms: Long): Boolean {
        return try {
            Thread.sleep(ms)
            !directLiveVerifyStop && !stopping
        } catch (_: InterruptedException) {
            false
        }
    }

    private fun requestDirectCompleteAsync(broadcastId: String) {
        val generation = directCompletionGeneration.get()
        Thread({
            var ok = false
            var last = "not attempted"
            for (attempt in 1..3) {
                if (directCompletionGeneration.get() != generation) return@Thread
                if (attempt > 1) {
                    try {
                        Thread.sleep(2_000L * attempt)
                    } catch (_: InterruptedException) {
                        return@Thread
                    }
                }
                val token = when (val auth = ChatManagerHolder.directTokens(this).authorizeSilently()) {
                    is SilentAuth.Granted -> auth.accessToken
                    else -> {
                        last = "YouTube sign-in needed"
                        continue
                    }
                }
                // Re-read on every retry: auto-stop may already have ended it,
                // or the user may have stopped before ingest ever became live.
                if (!directSpend(YouTubeDirectApi.COST_BROADCAST_GET)) {
                    last = "Direct quota guardrail (completion lifecycle read)"
                    break
                }
                val read = YouTubeDirectApi.getBroadcast(UrlConnectionTransport(), token, broadcastId)
                if (directCompletionGeneration.get() != generation) return@Thread
                if (read !is YouTubeChatApi.ApiOutcome.Ok) {
                    last = if (read is YouTubeChatApi.ApiOutcome.Error) DirectErrors.fromApi(read.error).message else "network unreachable during completion check"
                    continue
                }
                val lifecycle = read.value?.lifeCycleStatus
                when (com.jubersaleem.mobilegamingstreamer.direct.DirectCompletionPolicy.action(lifecycle)) {
                    com.jubersaleem.mobilegamingstreamer.direct.DirectCompletionPolicy.Action.ALREADY_ENDED -> {
                        ok = true
                        last = "already ended on YouTube ($lifecycle)"
                        break
                    }
                    com.jubersaleem.mobilegamingstreamer.direct.DirectCompletionPolicy.Action.NOT_ON_AIR -> {
                        ok = true
                        last = "local stream stopped; YouTube broadcast is $lifecycle, not on air; no COMPLETE request sent"
                        break
                    }
                    com.jubersaleem.mobilegamingstreamer.direct.DirectCompletionPolicy.Action.WAIT -> {
                        last = "YouTube lifecycle ${lifecycle ?: "unavailable"}; completion not yet safe"
                        continue
                    }
                    com.jubersaleem.mobilegamingstreamer.direct.DirectCompletionPolicy.Action.REQUEST_COMPLETE -> Unit
                }
                if (!directSpend(YouTubeDirectApi.COST_TRANSITION)) {
                    last = "Direct quota guardrail"
                    break
                }
                when (val outcome = YouTubeDirectApi.transitionBroadcast(
                    UrlConnectionTransport(), token, broadcastId, YouTubeDirectApi.Transition.COMPLETE
                )) {
                    is YouTubeChatApi.ApiOutcome.Ok -> {
                        ok = true
                        last = outcome.value ?: "complete"
                        break
                    }
                    is YouTubeChatApi.ApiOutcome.Error -> {
                        last = DirectErrors.fromApi(outcome.error).message
                        if (outcome.error.isQuota()) break
                    }
                    YouTubeChatApi.ApiOutcome.TransportFailed -> {
                        last = "network unreachable"
                    }
                }
            }
            val phase = if (ok) {
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.COMPLETED
            } else {
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.FAILED
            }
            val detail = if (ok) {
                "YouTube stop result: $last."
            } else {
                "YouTube broadcast completion failed: $last"
            }
            // All UI/prefs mutation on the main looper and scoped to the session.
            handler.post {
                if (directCompletionGeneration.get() != generation) return@post
                directPhase = phase
                directPhaseDetail = sanitizeDiagnosticText(detail)
                directLiveConfirmed = false
                recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION, "complete phase=$phase $detail")
                try { update(currentMessage) } catch (_: Exception) { }
            }
        }, "MGS-DirectComplete").apply { isDaemon = true; start() }
    }

    /** Poll exact broadcast lifecycle; detect external end/revocation (worker thread). */
    private fun handleDirectExternalCompletion(detail: String, workerToken: Long) {
        if (directExternalCompletionHandled || stopping || !directStatsGate.accepts(workerToken)) return
        directExternalCompletionHandled = true
        recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION, "external end detected: $detail")
        handler.post {
            if (stopping || !directStatsGate.accepts(workerToken)) return@post
            stopBroadcast("YouTube broadcast ended on YouTube", skipDirectComplete = true)
        }
    }

    /**
     * One low-quota stats poll (worker thread only). Returns true when a
     * fresh reading landed, false on a soft failure (the caller counts
     * consecutive failures to set the pace).
     */
    private fun pollDirectStatsOnce(broadcastId: String, workerToken: Long): Boolean {
        if (!directStatsGate.accepts(workerToken)) return false
        if (!directStatsRequestInFlight.compareAndSet(false, true)) {
            recordDiagnostic(DiagnosticEventId.DIRECT_STATS, "poll skipped: previous videos.list request still in flight")
            return false
        }
        try {
            val sessionLedger = ytLedger
            val sessionUnits = directSessionUnits
            // Explicit video id wins (provisioning supplies it); the
            // broadcast id is the documented fallback — the Live
            // Streaming API defines the liveBroadcast and its video as
            // one resource sharing one ID, so the two are equal.
            val videoId = directVideoId?.ifBlank { null } ?: broadcastId
            val token = when (val auth = ChatManagerHolder.directTokens(this).authorizeSilently()) {
                is SilentAuth.Granted -> auth.accessToken
                else -> {
                    if (!directStatsGate.accepts(workerToken)) return false
                    recordDiagnostic(DiagnosticEventId.DIRECT_STATS, "poll skipped: sign-in needed")
                    WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.DISCONNECTED)
                    handler.post { if (directStatsGate.accepts(workerToken)) update(currentMessage) }
                    return false
                }
            }
            if (!directStatsGate.accepts(workerToken) || directWorkerStop || stopping) return false
            // Stats must not restart a timed-out verification window. Otherwise every stats
            // tick renews the deadline and the UI can wait forever. A new capture/connection
            // attempt owns verification; viewer polling only reads viewer telemetry.
            // The guardrail decides whether a request may reach transport:
            // a local refusal is recorded separately, never as a request/unit.
            var reserved = false
            var localReservationRefused = false
            val outcome = DirectStats.fetch(
                directStatsTransport, token, videoId,
                ownsSession = { directStatsGate.accepts(workerToken) && !directWorkerStop && !stopping },
                spend = { cost ->
                    val ownsCurrentSession = directStatsGate.accepts(workerToken) &&
                        !directWorkerStop && !stopping
                    if (!ownsCurrentSession) {
                        reserved = false
                        localReservationRefused = false
                        false
                    } else {
                        reserved = directStatsSpend(cost, sessionUnits, workerToken)
                        // A stop/fence race also makes the spend callback return false;
                        // report a local reservation refusal only if ownership still holds,
                        // not as a misleading quota refusal on teardown.
                        localReservationRefused = !reserved &&
                            directStatsGate.accepts(workerToken) && !directWorkerStop && !stopping
                        reserved
                    }
                }
            )
            // Record the request outcome even when teardown invalidated its UI fence:
            // an already-invoked request is still an application-observed attempt.
            // Pre-I/O local refusals/cancellations are not counted as sent requests.
            if (outcome is DirectStats.Outcome.Unavailable && outcome.localRefusal &&
                localReservationRefused
            ) {
                sessionLedger.localRefusal("videos.list")
                recordDiagnostic(DiagnosticEventId.DIRECT_STATS,
                    "local stats reservation refused; no videos.list transport attempt")
            }
            if (reserved && outcome.requestAttempted) {
                val responseReceived = when (outcome) {
                    is DirectStats.Outcome.Ok -> true
                    is DirectStats.Outcome.Unavailable -> outcome.responseReceived
                }
                sessionLedger.record(
                    "videos.list", YouTubeSessionTelemetry.SessionLedger.Costs.VIDEOS_LIST,
                    ok = outcome is DirectStats.Outcome.Ok,
                    nowMs = System.currentTimeMillis(),
                    cause = if (responseReceived) "stats_http_response" else "stats_transport_unknown"
                )
            }
            if (!directStatsGate.accepts(workerToken)) return false
            when (outcome) {
                is DirectStats.Outcome.Ok -> {
                    ytQuotaExhausted = false
                    directStatsConcurrent = outcome.stats.concurrentViewers
                    directStatsTotal = outcome.stats.totalViews
                    directStatsLikes = outcome.stats.likes
                    directStatsAtMs = outcome.stats.polledAtMs
                    // Latched, not re-read: actualStartTime is the moment
                    // YouTube began the broadcast, so later polls returning
                    // the same value must not restart the clock, and a
                    // transient null must not erase a known start.
                    if (directLiveStartMs <= 0L) {
                        directLiveStartMs = outcome.stats.actualStartMs ?: 0L
                    }
                    // External-end detection from the combined response
                    // (quota-optimization task): actualEndTime published =
                    // YouTube ended the broadcast — no second
                    // liveBroadcasts.list per cycle.
                    if (outcome.stats.actualEndMs != null &&
                        !directExternalCompletionHandled && !stopping
                    ) {
                        val decision = DirectExternalEndPolicy.decide(
                            lifecycle = "complete",
                            broadcastMissing = false,
                            stopping = stopping,
                            alreadyHandled = directExternalCompletionHandled,
                            apiError = false
                        )
                        if (decision.action != DirectExternalEndPolicy.Action.NONE) {
                            handleDirectExternalCompletion(
                                "YouTube ended the broadcast (stats poll)", workerToken
                            )
                        }
                    }
                    WidgetMetricsBus.markViewerCount(outcome.stats.concurrentViewers)
                    if (WidgetMetricsBus.current.viewerState == SceneLiveWidgets.ViewerState.DISCONNECTED) {
                        // A successful poll after a drop reads as recovery.
                        WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.LOADING)
                    }
                    recordDiagnostic(DiagnosticEventId.DIRECT_STATS,
                        "watching=${outcome.stats.concurrentViewers ?: "counting"} " +
                            "likes=${outcome.stats.likes ?: "—"} " +
                            "total=${outcome.stats.totalViews ?: "—"}")
                    handler.post { if (directStatsGate.accepts(workerToken)) update(currentMessage) }
                    return true
                }
                is DirectStats.Outcome.Unavailable -> {
                    // Quota-optimization failure policy: quota exhaustion is
                    // DISTINCT from auth/permission/network trouble — slow
                    // bounded retry, cached values kept, honest stale line.
                    if (outcome.failure.kind == DirectErrors.Kind.QUOTA &&
                        outcome.failure.message != DirectErrors.quotaGuardrail().message &&
                        !ytQuotaExhausted
                    ) {
                        ytQuotaExhausted = true
                        handler.post {
                            update(
                                YouTubeSessionTelemetry.failureMessage(
                                    YouTubeSessionTelemetry.FailureAction.SLOW_RETRY_KEEP_CACHE
                                )
                            )
                        }
                    }
                    recordDiagnostic(DiagnosticEventId.DIRECT_STATS,
                        "poll soft-failed: ${outcome.failure.message}")
                    if (outcome.failure.kind == DirectErrors.Kind.AUTH ||
                        outcome.failure.kind == DirectErrors.Kind.QUOTA
                    ) {
                        WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.DISCONNECTED)
                    }
                    handler.post { if (directStatsGate.accepts(workerToken)) update(currentMessage) }
                    return false
                }
            }
        } finally {
            directStatsRequestInFlight.set(false)
        }
    }

    /** Direct guardrail spend (caller persists the ledger first). */
    private fun directSpend(cost: Int): Boolean =
        directSpendCapped(cost, DirectQuota.CONTROL_CAP, DirectQuota.KEY_LEDGER)

    /**
     * Viewer stats spend from their own partition (cap
     * [DirectQuota.STATS_CAP], own ledger slot): polling can never
     * consume the control-plane budget the LIVE transitions need.
     */
    @Synchronized
    private fun directStatsSpend(
        cost: Int,
        sessionUnits: java.util.concurrent.atomic.AtomicInteger,
        workerToken: Long
    ): Boolean {
        // Recheck under the same monitor as read-reserve-persist. A teardown can
        // invalidate the worker between its outer fence check and this callback.
        if (directWorkerStop || stopping || !directStatsGate.accepts(workerToken)) return false
        return directSpendCapped(
            cost, DirectQuota.STATS_CAP, DirectQuota.KEY_STATS_LEDGER, sessionUnits
        )
    }

    @Synchronized
    private fun snapshotDirectSessionUnits(): Int = directSessionUnits.get()

    @Synchronized
    private fun directSpendCapped(
        cost: Int,
        cap: Int,
        key: String,
        sessionUnits: java.util.concurrent.atomic.AtomicInteger? = null
    ): Boolean {
        return try {
            val accepted = DirectQuota.withReservationLock {
                val prefs = getSharedPreferences(DirectQuota.PREFS, MODE_PRIVATE)
                val spent = DirectQuota.spend(
                    prefs.getString(key, null),
                    System.currentTimeMillis(), cost, cap
                ) ?: return@withReservationLock false
                prefs.edit().putString(key, spent.second).commit()
            }
            if (accepted) (sessionUnits ?: directSessionUnits).addAndGet(cost)
            accepted
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Video-specific stall observation for one classic/shared destination.
     * Reads ONLY the authoritative DeliveryStats generation and its
     * lastVideoMs/lastAudioMs socket-write timestamps; rejects a changed
     * generation mid-snapshot and never consults aggregate bytes/bitrate.
     */
    private fun observeSharedVideoStall(
        slot: Int,
        detector: VideoStallDetector,
        nowElapsedMs: Long,
        primary: Boolean
    ): VideoStallDetector.Verdict {
        val stream = display ?: return VideoStallDetector.Verdict(false, false, VideoStallDetector.Kind.UNKNOWN)
        val first = stream.deliveryReadinessSnapshot(slot) ?: return detector.observe(-1L, null, null, SystemClock.elapsedRealtime())
        val generation = first.generation
        val second = stream.deliveryReadinessSnapshot(slot) ?: return detector.observe(-1L, null, null, SystemClock.elapsedRealtime())
        if (second.generation != generation) {
            // Replacement transport mid-read: re-baseline on next tick.
            if (primary) primaryLastVideoAtElapsedMs = 0L else secondaryLastVideoAtElapsedMs = 0L
            return VideoStallDetector.Verdict(false, false, VideoStallDetector.Kind.UNKNOWN)
        }
        val previousGeneration = detector.currentGeneration()
        val verdict = detector.observe(generation, second.lastVideoMs, second.lastAudioMs,
            SystemClock.elapsedRealtime())
        if (previousGeneration != generation) {
            // New transport baseline: never borrow the old socket's elapsed timestamp.
            if (primary) primaryLastVideoAtElapsedMs = 0L else secondaryLastVideoAtElapsedMs = 0L
        }
        if (verdict.videoFresh) {
            if (primary) primaryLastVideoAtElapsedMs = nowElapsedMs
            else secondaryLastVideoAtElapsedMs = nowElapsedMs
        }
        return verdict
    }

    /**
     * Feed one observational health sample from the live pipeline. Runs only
     * on the existing watchdog tick, before the authoritative driver
     * decision; a sampling failure skips the tick and never affects the
     * session. Health transitions are logged for device debugging and ride
     * along the next status broadcast as an extra.
     */
    private fun sampleStreamHealth() {
        val stream = display ?: return
        val previous = healthMonitor.state
        val sample = try {
            val client = stream.getStreamClient()
            val generation = stream.deliveryReadinessSnapshot(0)?.generation ?: return
            val videoVerdict = observeSharedVideoStall(0, primaryVideoStall, SystemClock.elapsedRealtime(), true)
            lastPrimaryVideoStallVerdict = videoVerdict
            lastVideoStallKind = videoVerdict.kind
            val observed = StreamHealthSample(
                nowMs = SystemClock.elapsedRealtime(),
                bitrateBps = lastBitrate,
                bytesSendTotal = client.getBytesSend(),
                sentVideoTotal = client.getSentVideoFrames(),
                sentAudioTotal = client.getSentAudioFrames(),
                droppedVideoTotal = client.getDroppedVideoFrames(),
                droppedAudioTotal = client.getDroppedAudioFrames(),
                queueItems = client.getItemsInCache(),
                queueBytesOut = client.getQueueBytesOut(),
                congested = client.hasCongestion(),
                lastPositiveBitrateMs = lastPositiveBitrateAt,
                lastEncoderFpsMs = lastPositiveFpsAt,
                recovering = recoveryDriver.state.phase == StreamPhase.RECONNECTING,
                transportGeneration = generation,
                videoStallVerdict = videoVerdict
            )
            if (stream.deliveryReadinessSnapshot(0)?.generation != generation) return
            observed
        } catch (_: Exception) {
            return
        }
        val next = healthMonitor.onSample(sample)
        if (next != previous) {
            Log.i(TAG, "Stream health: $previous -> $next")
            recordDiagnostic(DiagnosticEventId.HEALTH_TRANSITION, "$previous -> $next")
        }
        // M6: recommendation-only surface hint (the engine never acts
        // on it; the UI offers the existing manual Reconnect capture).
        lastSurfaceHint = SurfaceRecoveryPolicy.recommendRecreation(
            sessionActive = !stopping,
            encoderProducedOnce = lastPositiveFpsAt > 0L,
            encoderQuietPastWindow = lastPositiveFpsAt > 0L &&
                sample.nowMs - lastPositiveFpsAt >= StreamHealthThresholds.STALL_NO_PROGRESS_MS,
            captureInterruptedOrRecovering = CaptureSessionPolicy.isInterrupted(captureState.phase) ||
                captureState.phase == CapturePhase.RECOVERING
        )
    }

    /**
     * Release the dual engine if this session used it.
     *
     * Order matters: the engine releases the VirtualDisplay first, then
     * the encoder surfaces, then the transports, then the GL objects.
     * Releasing GL before the display leaves a producer writing into a
     * destroyed surface.
     */
    private fun releaseDualEngine() {
        // End the session identity first, so no callback from this engine can
        // be applied after the release, even if one is already queued.
        dualGate.invalidate()
        dualAttachSequence += 1
        sharedAttachSequence += 1
        pendingDualDetach = null
        pendingDualAudioSource = null
        dualMeasuredBitrates.clear()
        dualProviderIdentities = emptyMap()
        dualOverallLive = false
        val engine = activeDualEngine ?: return
        activeDualEngine = null
        try {
            // releaseAsync, not release: this runs on the main looper from
            // stopBroadcast/onDestroy, and release() joins the render
            // thread for up to 1.5 s. Blocking here would be an ANR.
            pendingDualRelease = CaptureCleanup.combine(pendingDualRelease, engine.releaseAsync())
            Log.i(TAG, "dual engine release requested (not yet complete)")
        } catch (error: Throwable) {
            pendingDualRelease = CaptureCleanup.combine(pendingDualRelease,
                    java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
            Log.e(TAG, sanitizeDiagnosticText("dual engine release failed") + " (" + error.javaClass.simpleName + ")")
        }
        currentDualFps = 0.0
    }

    private fun stopBroadcast(
        message: String = BroadcastStatusMessages.STOPPED,
        skipDirectComplete: Boolean = false,
        armStopLatch: Boolean = true
    ) {
        if (stopping) return
        // P2: a STOP with no live session arms the latch so a racing
        // START aborts instead of launching a cancelled session. A
        // STOP that tears down a REAL session never arms: a later GO
        // LIVE is an explicit new request, not a race.
        //
        // Phase 3: a dual session is a REAL session even though
        // `display` (RootEncoder) is deliberately null, so the engine
        // must count as live here. Without this, stopping a dual stream
        // would arm the veto latch and the next GO LIVE would be
        // cancelled.
        // A refused start is not a user STOP, so it must not arm the latch and
        // silently swallow the user's immediate retry.
        if (armStopLatch && display == null && activeDualEngine == null) {
            stopLatch.markStopped(SystemClock.elapsedRealtime())
        }
        if (message != BroadcastStatusMessages.STOPPED) persistStreamIncident(message)
        stopping = true
        sharedAudioEvidence.invalidate()
        ThermalWorkloadMonitor.retireSession()
        CrashCapture.crumb(this, "service stop")
        handler.removeCallbacks(startupTimeout)
        handler.removeCallbacks(dualStartupDeadline)
        handler.removeCallbacks(streamHealthWatchdog)
        handler.removeCallbacks(sessionHeartbeat)
        handler.removeCallbacks(secondaryReconnectRunnable)
        stopExtraSlots()
        // Quality-step gate: teardown resolves the armed machine explicitly — a
        // submission in flight must never leak into the next session. The next
        // session owns a fresh gate.
        qualityStepGate?.cancelInFlight("session retired", SystemClock.elapsedRealtime())
        qualityStepGate = null
        // Phase 3: the dual engine owns its own encoders, EGL surfaces,
        // transports AND the session's VirtualDisplay, so it must be
        // released here or every one of those leaks for the next session.
        releaseDualEngine()
        recoveryDriver.onStop()
        secondaryRecoveryDriver.onStop()
        // Direct STOP/EXTERNAL END: request completion reliably (bounded retries)
        // only when this app is initiating stop. Never block local teardown.
        val completedBroadcast = directBroadcastId
        val externallyCompleted = skipDirectComplete && !completedBroadcast.isNullOrBlank()
        stopDirectWorker()
        val sessionUnits = snapshotDirectSessionUnits()
        if (sessionUnits > 0) {
            recordDiagnostic(
                DiagnosticEventId.DIRECT_STATS,
                "Direct session reserved $sessionUnits local estimate units (transitions, stats, lifecycle)"
            )
        }
        stopDirectLiveVerification()
        if (!completedBroadcast.isNullOrBlank()) {
            if (externallyCompleted) {
                directExternalCompletionHandled = true
                setDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.COMPLETED,
                    "YouTube broadcast ended externally; local stream stopped.",
                    liveConfirmed = false,
                    publish = false
                )
                recordDiagnostic(DiagnosticEventId.DIRECT_TRANSITION, "external complete: $message")
            } else {
                setDirectPhase(
                    com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.STOPPING,
                    "Stopping YouTube broadcast…",
                    liveConfirmed = directLiveConfirmed,
                    publish = false
                )
                requestDirectCompleteAsync(completedBroadcast)
            }
            WidgetMetricsBus.markViewerCount(null)
            WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.UNAVAILABLE)
        } else {
            directPhase = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
            directPhaseDetail = ""
            directLiveConfirmed = false
        }
        directBroadcastId = null
        directVideoId = null
        // Batch 2d: the session window ends — chat resolution
        // unparks (idempotent; onDestroy repeats it for teardown
        // paths that never entered a session).
        try {
            ChatManagerHolder.bindChatSessionIfPresent(null)
        } catch (_: Exception) { }
        // The session is over: drop the previous stream's chat ring so no
        // stale messages appear on the overlay or in the chat status panel.
        com.jubersaleem.mobilegamingstreamer.chat.ChatBus.clearMessages()
        directStatsConcurrent = null
        directStatsTotal = null
        directStatsLikes = null
        directLiveStartMs = 0L
        directStatsAtMs = 0L
        captureState = CaptureSessionPolicy.onStopped(captureState)
        handler.removeCallbacks(reauthTimeout)
        streamingConfirmed = false
        primaryConfirmed = false
        secondaryConfirmed = false
        secondaryBitrate = 0L
        secondaryLastPositiveBitrateAt = 0L
        lastBitrate = 0L
        val active = display
        val sourceToRelease = activeVideoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource
        sharedAudioEvidence.invalidate()
        display = null
        visualFilter = null
        visualFilterInstalled = false
        activeVideoSource = null
        activeAudioSource = null
        activeMicSource = AudioRouteLabels.SOURCE_NONE
        activeHeadset = false
        try {
            active?.release()
            pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, sourceToRelease?.releaseCompletion())
        } catch (error: Exception) {
            pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease,
                    java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
            Log.w(TAG, sanitizeDiagnosticText("Error while releasing RTMP stream") + " (" + error.javaClass.simpleName + ")")
        }
        releaseProjection()
        com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.endProgramme()
        releaseCaptureOwnership()
        recordDiagnostic(DiagnosticEventId.STREAM_STOPPED, message)
        logTerminalReport(message)
        publishState(false, message, 0L)
        // Halt only after the final status event so it preserves the
        // terminal health verdict (e.g. STALLED) instead of UNKNOWN.
        healthMonitor.onStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
                    foregroundPromoted = false
        stopSelf()
    }

    /**
     * DEFAULT allows Android's platform AEC/NS effects to be attached by RootEncoder.
     * VOICE_RECOGNITION commonly bypasses or disables those effects.
     */
    private fun choosePreferredMicrophoneDevice(): AudioDeviceInfo? {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= 31 && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
    }

    private fun setAudioSourceMuted(source: AudioSource?, muted: Boolean) {
        when (source) {
            is MicrophoneSource -> if (muted) source.mute() else source.unMute()
            is InternalAudioSource -> if (muted) source.mute() else source.unMute()
            is ObservedGameAudioSource -> if (muted) source.mute() else source.unMute()
            is ProcessedMixAudioSource -> if (muted) source.mute() else source.unMute()
        }
    }

    private fun setStreamAudioMuted(muted: Boolean) {
        AdaptiveWorkloadStore.retire()
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_STREAM_AUDIO_MUTED, muted).apply()
        val pending = pendingDualAudioSource
        val current = activeDualEngine?.currentAudioInput()
        pending?.takeIf { it !== activeAudioSource }?.let { setAudioSourceMuted(it, muted) }
        current?.takeIf { it !== activeAudioSource && it !== pending }?.let { setAudioSourceMuted(it, muted) }
        setAudioSourceMuted(activeAudioSource, muted)
        update(if (muted) "Stream audio muted" else "Stream audio unmuted")
    }

    /**
     * N6 independent mic mute: the microphone leg zeroes while the
     * game leg keeps flowing (ProcessedMix only). GAME audio mode
     * carries no mic, so the toggle honestly no-ops there instead
     * of pretending.
     */
    private fun setMicMuted(muted: Boolean) {
        AdaptiveWorkloadStore.retire()
        getSharedPreferences(STATE_PREFS, MODE_PRIVATE).edit().putBoolean(KEY_MIC_MUTED, muted).apply()
        micMuted = muted
        val pending = pendingDualAudioSource
        val current = activeDualEngine?.currentAudioInput()
        val pendingHandled = pending?.takeIf { it !== activeAudioSource }
            ?.let { setAudioSourceMicMuted(it, muted) } ?: false
        val currentHandled = current?.takeIf { it !== activeAudioSource && it !== pending }
            ?.let { setAudioSourceMicMuted(it, muted) } ?: false
        val activeHandled = setAudioSourceMicMuted(activeAudioSource, muted)
        if (activeHandled || pendingHandled || currentHandled) {
            update(if (muted) "Microphone muted (game audio continues)" else "Microphone live")
        } else if (display != null || activeDualEngine != null) {
            update("Mic mute needs a mic in the mix (GAME mode carries none)")
        } else {
            publishState(false, BroadcastStatusMessages.NO_ACTIVE_STREAM, 0L)
        }
    }

    /** True when the live source actually has a mic leg to mute. */
    private fun setAudioSourceMicMuted(source: AudioSource?, muted: Boolean): Boolean {
        return when (source) {
            is ProcessedMixAudioSource -> {
                source.setMicMuted(muted)
                true
            }
            else -> false
        }
    }

    /** Frees this session's capture claim. Only the ticket it acquired can free it. */
    private fun releaseCaptureOwnership() {
        val ticket = broadcastCaptureTicket ?: return
        broadcastCaptureTicket = null
        val completions = listOfNotNull(pendingDualRelease, pendingSharedRelease)
        val pending = completions.takeIf { it.isNotEmpty() }?.let {
            java.util.concurrent.CompletableFuture.allOf(*it.toTypedArray()).thenApply { Unit }
        }
        pendingDualRelease = null
        pendingSharedRelease = null
        if (pending == null) {
            handler.removeCallbacks(stuckCleanupRestart)
            CaptureOwnership.gate.release(ticket)
        } else {
            // Fail closed while cleanup is in flight; if it never proves
            // completion, bounded process reset reclaims the hung native
            // worker instead of leaving the user stuck with a zombie session.
            cleanupGraceStartedAtMs = android.os.SystemClock.elapsedRealtime()
            handler.removeCallbacks(stuckCleanupRestart)
            handler.postDelayed(stuckCleanupRestart, StuckCleanupRecoveryPolicy.CLEANUP_GRACE_MS)
            CaptureOwnership.gate.releaseAfter(ticket, pending).whenComplete { _, failure ->
                handler.removeCallbacks(stuckCleanupRestart)
                if (failure != null) {
                    Log.e(TAG, "dual cleanup failed; capture claim retained: " + failure.javaClass.simpleName)
                }
            }
        }
    }

    private fun releaseProjection() {
        val projection = activeProjection ?: return
        activeProjection = null
        val callback = activeProjectionCallback
        activeProjectionCallback = null
        try { if (callback != null) projection.unregisterCallback(callback) } catch (_: Exception) { }
        try { projection.stop() } catch (_: Exception) { }
    }

    /** Short second-output tail for dual status lines ("Manual live", "Manual retry 2/5"). */
    private fun secondaryCompact(): String? {
        if (secondaryStreamUrl.isNullOrBlank()) return null
        val status = secondaryOutputStatus()
        return if (status.state == OutputAggregate.OutputState.IDLE) null else OutputAggregate.describe(status)
    }

    private fun update(message: String, bitrate: Long = 0L, delivery: String? = null) {
        // A session whose socket dropped is never reported live, even though
        // the confirmation flag from before the outage is retained. A capture
        // interruption never un-lives the broadcast: the RTMP session is up
        // (audio may still flow) even when no video bitrate arrives.
        // Each output must have local AVC write confirmation on its own
        // settled socket. Capture interruption preserves only an already
        // confirmed output, never invents a LIVE session.
        val primarySettled = recoveryDriver.state.phase != StreamPhase.RECONNECTING
        val secondarySettled = secondaryStreamUrl == null ||
            secondaryRecoveryDriver.state.phase != StreamPhase.RECONNECTING
        val primaryLive = primarySettled && primaryConfirmed
        val secondaryLive = secondarySettled && secondaryConfirmed
        // Extra slots confirm only after current-generation AVC socket writes.
        // This is local progression, not receiver playback.
        val extrasLive = extraSlots.any { it.confirmed }
        // Dual sessions: the aggregate decides, and it is LIVE only when every
        // output is LIVE. The single-output flags are never set on that path,
        // so using them here would overwrite the aggregate with "not live".
        val transportLive = if (activeDualEngine != null) {
            dualOverallLive
        } else {
            primaryLive || secondaryLive || extrasLive
        }
        val live = transportLive && (directBroadcastId.isNullOrBlank() || directLiveConfirmed)
        var text = message
        if (activeDualEngine == null && (!secondaryStreamUrl.isNullOrBlank() || extraSlots.isNotEmpty())) {
            // Shared-encoder sessions only: dual engine has its own authoritative
            // aggregate. Never overwrite it with idle legacy primary/secondary flags.
            // Multi-output sessions name every extra output on each
            // line, and a starting line flips to the LIVE aggregate
            // the moment any output confirms (e.g. an extra wins the
            // race while the primary still handshakes).
            if (live && isStartingBroadcastMessage(text)) {
                text = "LIVE • " + OutputAggregate.combineAll(
                    primaryOutputStatus(),
                    listOf(secondaryOutputStatus()) + extraOutputStatuses()
                ).outputsLine
            } else {
                val compact = secondaryCompact()
                if (compact != null && !text.contains(secondaryLabel)) {
                    text = "$text • $compact"
                }
                val extrasLine = extrasCompactLine()
                if (extrasLine.isNotBlank()) {
                    text = "$text • $extrasLine"
                }
            }
        }
        text = com.jubersaleem.mobilegamingstreamer.direct.DirectPublicationStatus.message(
            text, !directBroadcastId.isNullOrBlank(), directLiveConfirmed, directPhase)
        publishState(live, text, if (bitrate > 0L) bitrate else lastBitrate, delivery)
        // P0-D: a Binder fault here (dead system service under memory
        // pressure) must never crash the caller — every interruption,
        // attach, denial, and timeout path publishes through update().
        try {
            notifications.notify(NOTIFICATION_ID, notification(currentMessage))
        } catch (error: Exception) {
            Log.w(TAG, sanitizeDiagnosticText("status notification update failed") + " (" + error.javaClass.simpleName + ")")
        }
    }

    /**
     * Map engine statuses to stable diagnostics/ledger slots. Extra outputs use
     * the engine-assigned `ExtraOutputSlot.index` (not list position), so adding,
     * removing or reordering outputs never aliases another destination's counter.
     */
    private fun buildDiagnosticDestinations(dualStatuses: List<OutputAggregate.OutputStatus>):
        List<DiagnosticDestination> {
        val max = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS
        val raw = if (dualStatuses.isNotEmpty()) {
            dualStatuses.mapIndexed { transportSlot, status ->
                DiagnosticDestination(status, transportSlot + 1, transportSlot)
            }
        } else {
            listOf(DiagnosticDestination(primaryOutputStatus(), 1, 0),
                DiagnosticDestination(secondaryOutputStatus(), 2, 1)) +
                extraOutputStatuses().zip(extraSlots).map { (status, slot) ->
                    DiagnosticDestination(status, slot.index + 3, slot.index + 2)
                }
        }
        return raw.filter { it.destinationSlot in 1..max && it.transportSlot >= 0 }
            .sortedBy { it.destinationSlot }.take(max)
    }

    private fun publishState(active: Boolean, message: String, bitrate: Long, delivery: String? = null) {
        val safeMessage = sanitizeDiagnosticText(message)
        val safeAbrProof = sanitizeDiagnosticText(abrLastProof)
        val safeDirectDetail = sanitizeDiagnosticText(directPhaseDetail)
        val statusOwner = ThermalWorkloadMonitor.statusOwnerId
        currentActive = active
        currentMessage = safeMessage
        val voice = activeAudioSource as? ProcessedMixAudioSource
        val aec = voice?.aecAttached == true
        val ns = voice?.nsAttached == true
        val voiceOptimized = voice?.voiceOptimizerActive == true
        val captureRunning = activeAudioSource?.isRunning() == true
        val streamMuted = getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_STREAM_AUDIO_MUTED, false)
        // N4/N6 dashboard truth, computed once per publish.
        // Dual sessions: the first two feeds are the primary and secondary
        // slots, reporting their own lifecycle state.
        val dualStatuses = dualOutputStatuses()
        val primary = dualStatuses.getOrNull(0) ?: primaryOutputStatus()
        val secondary = dualStatuses.getOrNull(1) ?: secondaryOutputStatus()
        val projectedOutputs = if (dualStatuses.isNotEmpty()) dualStatuses else listOf(primary, secondary) + extraOutputStatuses()
        // Use one set of projected observations for the aggregate, message and health.
        val aggregate = OutputAggregate.combineAll(projectedOutputs.first(), projectedOutputs.drop(1))
        val degradedOutputs = projectedOutputs.filter { it.state == OutputAggregate.OutputState.DEGRADED }
        val outputMediaDegraded = degradedOutputs.isNotEmpty()
        val publishedHealth = when {
            degradedOutputs.any { it.health == StreamHealth.DEGRADED || it.health == StreamHealth.STALLED } -> StreamHealth.DEGRADED
            outputMediaDegraded || (active && !aggregate.live) -> StreamHealth.UNKNOWN
            else -> healthMonitor.state
        }
        if (!CaptureSessionPolicy.isInterrupted(captureState.phase)) lastCaptureInterruptionSource = null
        val captureInterrupted = CaptureSessionPolicy.isInterrupted(captureState.phase) && aggregate.alive
        val mediaMessage = when {
            captureInterrupted -> CaptureOutputHealth.message(captureState.phase, aggregate.alive, safeMessage)
            active && outputMediaDegraded ->
                BroadcastStatusMessages.DEGRADED_PREFIX + "video delivery needs attention. " + aggregate.outputsLine
            active && !aggregate.live -> "Current video delivery unverified. " + aggregate.outputsLine
            else -> safeMessage
        }
        val stage = when {
            captureInterrupted -> "PARTIAL"
            active && !aggregate.live -> "PARTIAL"
            active -> "LIVE"
            safeMessage.startsWith(BroadcastStatusMessages.PARTLY_LIVE_PREFIX) -> "PARTIAL"
            safeMessage == BroadcastStatusMessages.STOPPED || safeMessage == BroadcastStatusMessages.SERVICE_STOPPED -> "STOPPED"
            isStartingBroadcastMessage(safeMessage) -> if (safeMessage.contains("connect", true)) "CONNECTING" else startupCheckpoint
            else -> "ERROR"
        }
        recordStartupCheckpoint(stage, mediaMessage)
        currentMessage = mediaMessage
        // T06 aggregate workload: group count, aggregate encoded pixels/s and total uplink,
        // computed from the same profiles the destinations use. Diagnostics-only — reports
        // configured cost, never changes any streaming behaviour.
        val diagnosticDestinations = buildDiagnosticDestinations(dualStatuses)
        // Part 4: publish workload from the REAL engine runtime objects when a dual
        // engine is live. Entries without real measurement stay UNKNOWN — never a fabricated
        // "healthy" total. Falls back to the configured aggregate when no engine is live.
        val liveAggregate = activeDualEngine?.workloadSummary()
        val workloadSummary = liveAggregate?.let {
            com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.fromLive(it)
        } ?: com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.summarizeEligible(
            diagnosticDestinations.map { descriptor ->
                val profile = activeDualEngine?.diagnosticProfile(descriptor.transportSlot)
                    ?: sharedCaptureProfile.takeIf { activeDualEngine == null }
                val eligible = active && descriptor.status.state in setOf(
                    OutputAggregate.OutputState.CONNECTING, OutputAggregate.OutputState.LIVE,
                    OutputAggregate.OutputState.DEGRADED, OutputAggregate.OutputState.RECONNECTING)
                com.jubersaleem.mobilegamingstreamer.capture.WorkloadAggregate.EligibleDestination(
                    "destination-${descriptor.destinationSlot}", profile, eligible)
            })
        val publishNowMs = SystemClock.elapsedRealtime()
        // Failure counters are keyed on the unique active session token,
        // never on a wall-clock epoch that could repeat across sessions.
        val sessionEpoch = activeSessionToken.takeIf { it > 0L && active }
        val sessionMatches = sessionEpoch != null
        // Classic/shared evidence is owner-scoped to THIS StreamBase instance;
        // never look up a global "current codec" shared with dual owners.
        val codecGeneration = display?.diagnosticCodecEvidenceGeneration() ?: 0L
        val codecEvidence = display?.diagnosticCodecEvidence()
        val classicFormat = display?.diagnosticVideoFormat(codecGeneration)
        val classicCanvas = classicFormat?.let { format ->
            val w = try { format.getInteger(android.media.MediaFormat.KEY_WIDTH) } catch (_: Exception) { -1 }
            val h = try { format.getInteger(android.media.MediaFormat.KEY_HEIGHT) } catch (_: Exception) { -1 }
            if (w > 0 && h > 0) {
                val cropRight = try { format.getInteger("crop-right") } catch (_: Exception) { w - 1 }
                val cropLeft = try { format.getInteger("crop-left") } catch (_: Exception) { 0 }
                val cropBottom = try { format.getInteger("crop-bottom") } catch (_: Exception) { h - 1 }
                val cropTop = try { format.getInteger("crop-top") } catch (_: Exception) { 0 }
                val cw = cropRight - cropLeft + 1
                val ch = cropBottom - cropTop + 1
                if (cw > 0 && ch > 0) cw to ch else null
            } else null
        }
        val classicMime = classicFormat?.let { format ->
            try { format.getString(android.media.MediaFormat.KEY_MIME) } catch (_: Exception) { null }
        }
        val sharedAudioActive = display?.audioEncoderActive()?.takeIf { activeDualEngine == null }
        val sharedAudioState = display?.sampleAudioProgress(publishNowMs)?.state?.takeIf { activeDualEngine == null }
        val dualAudio = activeDualEngine?.diagnosticAudioLifecycle()
        if (!sessionMatches) diagnosticFailureLedger.reset()
        com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.publish(
            activeDualEngine != null,
            diagnosticDestinations.map { descriptor ->
                    val index = descriptor.transportSlot
                    val value = descriptor.status
                    val destinationSlot = descriptor.destinationSlot
                    val profile = activeDualEngine?.diagnosticProfile(index)
                        ?: diagnosticSelectedProfiles.getOrNull(index).takeIf { activeDualEngine == null }
                    val requested = profile?.dimensions()
                    // Verified codec canvas only; never promoted to producer source geometry.
                    val verified = activeDualEngine?.diagnosticVerifiedCanvas(index)
                        ?: classicCanvas?.takeIf { activeDualEngine == null }
                    // DualOutputEngine records the actual captured frame dimensions; the
                    // classic/shared path has no independent producer-source measurement.
                    val producerSourceDims = activeDualEngine?.diagnosticSourceDimensions()
                    val sourceBasis = if (producerSourceDims != null) "PRODUCER_MEASURED"
                        else if (verified != null) "CODEC_CANVAS_ONLY" else "NOT_AVAILABLE"
                    // Geometry ONLY from the active rendering path: the exact
                    // OutputTransform.Placement passed to OutputGlProgram.draw for
                    // dual, or DirectSceneGlRenderer's actual drawn pixels for
                    // classic. Never resolve a hypothetical transform.
                    val placement = activeDualEngine?.diagnosticActualPlacement(index)
                    val classicGeometry = (activeVideoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource)
                        ?.diagnosticActualGeometry()?.takeIf { activeDualEngine == null }
                    val geometryBasis = when {
                        placement != null -> "OUTPUT_GL_PROGRAM_ACTUAL"
                        classicGeometry != null -> classicGeometry.basis
                        else -> "NOT_AVAILABLE"
                    }
                    val actualCropRect = placement?.sourceCrop?.let { "(${it.left},${it.top},${it.width},${it.height})" }
                        ?: classicGeometry?.let {
                            "(${it.screenLeft.toInt()},${it.screenTop.toInt()}," +
                                "${(it.screenRight - it.screenLeft).toInt()},${(it.screenBottom - it.screenTop).toInt()})"
                        }
                    val actualDestRect = placement?.destination?.let { "(${it.left},${it.top},${it.width},${it.height})" }
                        ?: classicGeometry?.let { "(${it.screenLeft.toInt()},${it.screenTop.toInt()}," +
                            "${(it.screenRight - it.screenLeft).toInt()},${(it.screenBottom - it.screenTop).toInt()})" }
                    val driver = if (index == 0) recoveryDriver else secondaryRecoveryDriver
                    val delivery = activeDualEngine?.deliverySnapshot(index) ?: display?.deliverySnapshot(index)
                    val expectedGeneration = activeDualEngine?.diagnosticTransportGeneration(index)
                        ?: display?.diagnosticTransportGeneration(index)
                    val generationStatus = com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence
                        .generationMatch(delivery, expectedGeneration)
                    val generationMatches = sessionMatches && generationStatus ==
                        com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence.GenerationMatch.MATCH
                    val stallMs = com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence.videoStallMs(
                        delivery = delivery,
                        nowMs = publishNowMs,
                        expectedGeneration = expectedGeneration,
                        sessionMatches = generationMatches
                    )
                    val writeFailures = diagnosticFailureLedger.counter(destinationSlot)?.observe(
                        delivery = delivery,
                        expectedGeneration = expectedGeneration,
                        sessionEpochMs = sessionEpoch,
                        sessionMatches = sessionMatches
                    )
                    // Resolve dual evidence to this destination's own group owner;
                    // classic/shared evidence to this StreamBase owner.
                    val destinationCodecEvidence = activeDualEngine?.diagnosticCodecEvidence(index)
                        ?: codecEvidence
                    val codecSelection = com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence
                        .codecEvidence(
                            requestedName = profile?.videoCodec,
                            verifiedMime = destinationCodecEvidence?.formatMime ?: classicMime,
                            verifiedCodecName = destinationCodecEvidence?.formatCodecName,
                            observedParameterSet = destinationCodecEvidence?.parameterSetCodec
                        )
                    val audioActive = if (activeDualEngine != null) dualAudio?.first else sharedAudioActive
                    val audioEncodedState = if (activeDualEngine != null) dualAudio?.second else sharedAudioState
                    val audioAtMs = if (activeDualEngine != null) dualAudio?.third else null
                    val audioFresh = audioAtMs != null && publishNowMs >= audioAtMs &&
                        publishNowMs - audioAtMs <= 15_000L
                    val audioStatus = com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence.audioStatus(
                        com.jubersaleem.mobilegamingstreamer.diagnostics.DiagnosticEvidence.AudioLifecycle(
                            encoderActive = audioActive,
                            packetProgress = audioEncodedState,
                            audioPackets = delivery?.audioPackets?.takeIf { generationMatches },
                            stateFresh = audioFresh
                        )
                    ).label
                    com.jubersaleem.mobilegamingstreamer.diagnostics.PipelineRecording.Destination(
                        destinationSlot, DeliveryHealth.present(value, delivery, publishNowMs).state.name,
                        value.bitrateBps, value.reconnects,
                        requested?.first, requested?.second, profile?.fps, profile?.effectiveVideoBitrateKbps(),
                        verified?.first, verified?.second,
                        originalRequest = diagnosticRequests.getOrNull(index),
                        sentVideoTotal = try {
                            val engine = activeDualEngine
                            if (engine != null) engine.diagnosticSentFrames(index)
                            else when (index) {
                                0 -> display?.getStreamClient()?.getSentVideoFrames()
                                1 -> display?.getSecondaryStreamClient()?.getSentVideoFrames()
                                else -> extraSlots.getOrNull(index - 2)?.let { slot ->
                                    display?.getExtraStreamClient(slot.index)?.getSentVideoFrames()
                                }
                            }
                        } catch (_: Exception) { null },
                        delivery = delivery,
                        sourceWidth = producerSourceDims?.first,
                        sourceHeight = producerSourceDims?.second,
                        sourceDimensionsBasis = sourceBasis,
                        geometryEvidenceBasis = geometryBasis,
                        canvasWidth = verified?.first,
                        canvasHeight = verified?.second,
                        scaling = if (geometryBasis != "NOT_AVAILABLE") profile?.scaling?.name else null,
                        rotationDegrees = placement?.rotationDegrees,
                        cropRect = actualCropRect,
                        destinationRect = actualDestRect,
                        frameSizeMismatch = when {
                            requested != null && verified != null -> requested != verified
                            else -> null
                        },
                        selectedCodec = codecSelection.selected?.label,
                        verifiedCodec = codecSelection.verified?.label,
                        verifiedCodecMime = if (codecSelection.verified != null)
                            (destinationCodecEvidence?.formatMime ?: classicMime) else null,
                        observedCodecParameterSet = destinationCodecEvidence?.parameterSetCodec,
                        recoveryPhase = driver.state.phase.name.takeIf { index <= 1 },
                        retryAttemptsUsed = driver.state.attemptsUsed.takeIf { index <= 1 },
                        retryBudgetRemaining = StreamConnectionPolicy.attemptsRemaining(driver.state.attemptsUsed)
                            .takeIf { index <= 1 },
                        stalledMs = stallMs,
                        writeFailureCount = writeFailures,
                        audioEncoderActive = audioActive,
                        audioEncodedState = audioEncodedState?.name,
                        audioStateFresh = audioFresh,
                        audioStatus = audioStatus,
                        expectedEncoderGeneration = null,
                        transportGenerationMatches = generationMatches,
                        generationMatch = generationStatus.name)
                }, sessionEpochMs = sessionEpoch, aggregate = workloadSummary)
        val measuredBps = if (activeDualEngine != null) dualPrimaryBitrate()
            else ThermalWorkloadMonitor.asi.measuredSocketBitrateBps()
        // K9: the service owns the live bit (same truth as the status
        // broadcast); the provider half persists so a recreated UI shows
        // the last-known count instead of UNAVAILABLE. Live itself is
        // never restored from disk (decode forces live=false).
        WidgetMetricsBus.markLive(active)
        getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ACTIVE, active)
            .putString(KEY_STATUS_OWNER, statusOwner)
            .putString(KEY_MESSAGE, mediaMessage)
            .putLong(KEY_BITRATE, bitrate)
            .putString(KEY_HEALTH, publishedHealth.name)
            .putString(KEY_CAPTURE_STATE, captureState.phase.name)
            .putString(KEY_CAPTURE_SOURCE, lastCaptureInterruptionSource.takeIf { CaptureSessionPolicy.isInterrupted(captureState.phase) })
            .putString(KEY_OUTPUT_ORIENTATIONS, outputOrientationsLine())
            .putLong(KEY_DROPPED_VIDEO, healthMonitor.sessionDroppedVideo)
            .putLong(KEY_DROPPED_AUDIO, healthMonitor.sessionDroppedAudio)
            .putBoolean(KEY_ENCODER_OK, healthMonitor.encoderProgressing)
            .putBoolean(KEY_SENDER_OK, healthMonitor.senderProgressing)
            .putBoolean(KEY_NETWORK_OK, healthMonitor.transmissionProgressing)
            .putBoolean(KEY_SURFACE_HINT, lastSurfaceHint)
            .putLong(KEY_HEARTBEAT, System.currentTimeMillis())
            .putString(KEY_WIDGET_METRICS, WidgetMetricsBus.encodeSnapshot(WidgetMetricsBus.current))
            // N4/N6 persisted dashboard truth (last-known while the UI recreates).
            .putString(KEY_OUTPUTS_LINE, aggregate.outputsLine)
            .putString(KEY_OUTPUTS_CODEC, aggregate.outputsCodec)
            .putString(KEY_PRIMARY_STATE, primary.state.name)
            .putString(KEY_SECONDARY_STATE, secondary.state.name)
            .putLong(KEY_SECONDARY_BITRATE, secondary.bitrateBps)
            .putString(KEY_SECONDARY_HEALTH, secondary.health.name)
            .putLong(KEY_SECONDARY_DROPPED_VIDEO, secondaryHealthMonitor.sessionDroppedVideo)
            .putLong(KEY_SECONDARY_DROPPED_AUDIO, secondaryHealthMonitor.sessionDroppedAudio)
            .putInt(KEY_RECONNECTS_PRIMARY, primary.reconnects)
            .putInt(KEY_RECONNECTS_SECONDARY, secondary.reconnects)
            .putString(KEY_EXTRA_OUTPUTS_LINE, extrasCompactLine())
            .putInt(KEY_REQUESTED_BITRATE, requestedBitrateBps)
            .putInt(KEY_APPLIED_BITRATE, reportedBitrateTargetBps())
            .putLong(KEY_MEASURED_BITRATE, measuredBps)
            .putBoolean(KEY_ABR_ENABLED, abrEnabled)
            .putString(KEY_ABR_PROOF, safeAbrProof)
            .putLong(KEY_ABR_PROOF_MS, abrLastProofMs)
            .putBoolean(KEY_MIC_MUTED, micMuted)
            .putInt(KEY_OUTPUT_FPS, recentEncoderFps.value(activeSessionToken, SystemClock.elapsedRealtime()))
            .putLong(KEY_OUTPUT_FPS_AT, recentEncoderFps.sampledAt(activeSessionToken))
            .putString(KEY_OUTPUT_RESOLUTION, reportedPreparedQuality)
            .putLong(KEY_SESSION_WALL_START, sessionWallStartMs)
            .putLong(KEY_STATS_CONCURRENT, directStatsConcurrent ?: -1L)
            .putLong(KEY_STATS_TOTAL, directStatsTotal ?: -1L)
            .putLong(KEY_STATS_LIKES, directStatsLikes ?: -1L)
            .putLong(KEY_STATS_AT, directStatsAtMs)
            .putInt(KEY_YT_QUOTA_UNITS, ytLedger.totalUnits())
            .putLong(KEY_LIVE_START, directLiveStartMs)
            .putString(KEY_DIRECT_PHASE, directPhase)
            .putString(KEY_DIRECT_DETAIL, safeDirectDetail)
            .putBoolean(KEY_DIRECT_LIVE_CONFIRMED, directLiveConfirmed)
            .apply()
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName).apply {
            putExtra(EXTRA_STATUS_ACTIVE, active)
            putExtra(EXTRA_STATUS_OWNER, statusOwner)
            putExtra(EXTRA_STATUS_MESSAGE, mediaMessage)
            putExtra(StartupPipeline.EXTRA_ATTEMPT, startupAttempt)
            putExtra(EXTRA_ASI_SESSION, ThermalWorkloadMonitor.currentSessionId())
            putExtra(StartupPipeline.EXTRA_STAGE, startupCheckpoint)
            putExtra(EXTRA_STATUS_BITRATE, bitrate)
            putExtra(EXTRA_STATUS_HEALTH, publishedHealth.name)
            putExtra(EXTRA_STATUS_AEC, aec)
            putExtra(EXTRA_STATUS_NS, ns)
            putExtra(EXTRA_STATUS_VOICE, voiceOptimized)
            putExtra(EXTRA_STATUS_MIC_SOURCE, activeMicSource)
            putExtra(EXTRA_STATUS_HEADSET, activeHeadset)
            putExtra(EXTRA_STATUS_STREAM_MUTED, streamMuted)
            putExtra(EXTRA_STATUS_CAPTURE, captureRunning)
            putExtra(EXTRA_STATUS_VIDEO_PAUSED, (activeVideoSource as? SceneSource)?.isVideoPaused == true)
            putExtra(EXTRA_STATUS_CAPTURE_STATE, captureState.phase.name)
            putExtra(EXTRA_STATUS_CAPTURE_SOURCE, lastCaptureInterruptionSource.takeIf { CaptureSessionPolicy.isInterrupted(captureState.phase) })
            putExtra(EXTRA_STATUS_OUTPUT_ORIENTATIONS, outputOrientationsLine())
            // M6: measured telemetry (sender drops are network
            // backpressure; the encoder exposes no drop counter).
            putExtra(EXTRA_STATUS_DROPPED_VIDEO, healthMonitor.sessionDroppedVideo)
            putExtra(EXTRA_STATUS_DROPPED_AUDIO, healthMonitor.sessionDroppedAudio)
            putExtra(EXTRA_STATUS_ENCODER_OK, healthMonitor.encoderProgressing)
            putExtra(EXTRA_STATUS_SENDER_OK, healthMonitor.senderProgressing)
            putExtra(EXTRA_STATUS_NETWORK_OK, healthMonitor.transmissionProgressing)
            putExtra(EXTRA_STATUS_SURFACE_HINT, lastSurfaceHint)
            // N4/N6 dashboard truth: per-output states, the bitrate
            // triple (requested/effective/measured), governor proof,
            // mic truth, fps, session epoch, and Direct stats.
            putExtra(EXTRA_STATUS_OUTPUTS_LINE, aggregate.outputsLine)
            putExtra(EXTRA_STATUS_OUTPUTS_CODEC, aggregate.outputsCodec)
            putExtra(EXTRA_STATUS_PRIMARY_STATE, primary.state.name)
            putExtra(EXTRA_STATUS_SECONDARY_STATE, secondary.state.name)
            putExtra(EXTRA_STATUS_SECONDARY_BITRATE, secondary.bitrateBps)
            putExtra(EXTRA_STATUS_SECONDARY_HEALTH, secondary.health.name)
            putExtra(EXTRA_STATUS_SECONDARY_DROPPED_VIDEO, secondaryHealthMonitor.sessionDroppedVideo)
            putExtra(EXTRA_STATUS_SECONDARY_DROPPED_AUDIO, secondaryHealthMonitor.sessionDroppedAudio)
            putExtra(EXTRA_STATUS_RECONNECTS_PRIMARY, primary.reconnects)
            putExtra(EXTRA_STATUS_RECONNECTS_SECONDARY, secondary.reconnects)
            putExtra(EXTRA_STATUS_EXTRA_OUTPUTS, extrasCompactLine())
            putExtra(EXTRA_STATUS_REQUESTED_BITRATE, requestedBitrateBps)
            putExtra(EXTRA_STATUS_APPLIED_BITRATE, reportedBitrateTargetBps())
            putExtra(EXTRA_STATUS_MEASURED_BITRATE, measuredBps)
            putExtra(EXTRA_STATUS_ABR_ENABLED, abrEnabled)
            putExtra(EXTRA_STATUS_ABR_PROOF, safeAbrProof)
            putExtra(EXTRA_STATUS_MIC_MUTED, micMuted)
            putExtra(EXTRA_STATUS_FPS, recentEncoderFps.value(activeSessionToken, SystemClock.elapsedRealtime()))
            putExtra(EXTRA_STATUS_FPS_AT, recentEncoderFps.sampledAt(activeSessionToken))
            putExtra(EXTRA_STATUS_SESSION_WALL_START, sessionWallStartMs)
            putExtra(EXTRA_STATUS_STATS_CONCURRENT, directStatsConcurrent ?: -1L)
            putExtra(EXTRA_STATUS_STATS_TOTAL, directStatsTotal ?: -1L)
            putExtra(EXTRA_STATUS_STATS_LIKES, directStatsLikes ?: -1L)
            putExtra(EXTRA_STATUS_STATS_AT, directStatsAtMs)
            putExtra(EXTRA_STATUS_YT_QUOTA_UNITS, ytLedger.totalUnits())
            putExtra(EXTRA_STATUS_YT_QUOTA_REQUESTS, ytLedger.totalRequests())
            putExtra(EXTRA_STATUS_YT_DAILY_UNITS, ytDailyEstimateUnits())
            putExtra(EXTRA_STATUS_LIVE_START, directLiveStartMs)
            putExtra(EXTRA_STATUS_DIRECT_PHASE, directPhase)
            putExtra(EXTRA_STATUS_DIRECT_DETAIL, safeDirectDetail)
            putExtra(EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, directLiveConfirmed)
            // R9 delivery ack: present ONLY on scene-delivery outcomes
            // (every other publish omits it, so the activity resolves
            // exactly one pending push per ack).
            if (delivery != null) putExtra(EXTRA_STATUS_DELIVERY, delivery)
        })
    }

    private fun notification(message: String): Notification {
        ensureChannel()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Different PendingIntent identities prevent an old notification from
        // acquiring a later session's token through FLAG_UPDATE_CURRENT.
        val stopIntent = StopCommandIntent.notification(this, startupAttempt)
        val stop = PendingIntent.getBroadcast(
            this, 1, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // N6: elapsed-time chronometer from the session wall epoch
        // (set once per session — reconnects never reset it) plus an
        // expanded view with the actual destinations and status.
        val aggregate = currentOutputAggregate()
        val safeMessage = sanitizeDiagnosticText(message)
        val destinations = sanitizeDiagnosticText(buildString {
            append(primaryLabel)
            if (!secondaryStreamUrl.isNullOrBlank()) append(" + $secondaryLabel")
            for (slot in extraSlots) append(" + ${slot.label}")
        }.toString())
        val verification = sanitizeDiagnosticText(if (directBroadcastId.isNullOrBlank()) {
            "RTMP delivery only · receiving event/video not verified by this app"
        } else {
            "YouTube event: $directBroadcastId · API lifecycle: $directPhase\n$directPhaseDetail"
        })
        val expanded = sanitizeDiagnosticText(safeMessage + "\nRTMP outputs: " + aggregate.outputsLine +
            "\n" + verification + "\nDestinations: $destinations" +
            "\n" + ThermalWorkloadMonitor.state.value.message +
            "\n" + ThermalWorkloadMonitor.outputState.value.values.distinct().joinToString("\n") +
            (activeDualEngine?.captureHealthName?.let { "\nCapture: $it (QUIET = no recent producer progress; static content or stall not distinguishable from silence alone)" } ?: ""))
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.jubersaleem.mobilegamingstreamer.R.drawable.ic_stat_mgs)
            .setContentTitle(sanitizeDiagnosticText("Mobile Gaming Streamer • $destinations"))
            .setContentText(safeMessage)
            .setStyle(Notification.BigTextStyle().bigText(expanded))
            .setContentIntent(open)
            .setOngoing(true)
            .setWhen(if (sessionWallStartMs > 0L) sessionWallStartMs else System.currentTimeMillis())
            .setShowWhen(true)
            .setUsesChronometer(sessionWallStartMs > 0L)
            .addAction(Notification.Action.Builder(null, "Stop broadcast", stop).build())
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Live broadcast", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    @Suppress("DEPRECATION")
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // API 34+ reports the selected app's bounds, which may differ from the
        // physical display. Do not overwrite that authoritative callback.
        if (Build.VERSION.SDK_INT >= 34) return
        val (w, h, _) = screenMetrics()
        activeDualEngine?.onDisplaySizeChanged(w, h)
        when (val source = activeVideoSource) {
            is ScreenSource -> source.onDisplaySizeChanged(w, h)
            is SceneSource -> source.onDisplaySizeChanged(w, h)
            is com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource -> source.onDisplaySizeChanged(w, h)
        }
    }

    private fun screenMetrics(): Triple<Int, Int, Int> {
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        // Use physical display metrics, not this app window's bounds. GO LIVE may be
        // launched from portrait while the selected capture app (e.g. BGMI) is landscape.
        wm.defaultDisplay.getRealMetrics(metrics)
        return Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
    }

    @Suppress("DEPRECATION")
    private fun parcelableIntent(intent: Intent, key: String): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(key, Intent::class.java)
        else intent.getParcelableExtra(key)

    // Do not end a live broadcast when the launcher removes the Activity task.
    // The foreground service owns the broadcast until explicit STOP or projection revocation.

    override fun onDestroy() {
        sharedAudioEvidence.invalidate()
        ThermalWorkloadMonitor.stop()
        AudioStudioStore.attached=false
        AudioStudioStore.nativeAec=false;AudioStudioStore.nativeNs=false
        AudioStudioStore.masterPeak=0f;AudioStudioStore.microphonePeak=0f
        // Terminal invalidation first: the display release below triggers an
        // async library onDisconnect that posts after destruction and must
        // not overwrite the terminal state published here.
        callbackRouter.invalidate()
        secondaryCallbackRouter.invalidate()
        handler.removeCallbacksAndMessages(null)
        recoveryDriver.onDestroyed()
        secondaryRecoveryDriver.onDestroyed()
        stopExtraSlots()
        stopDirectWorker()
        stopDirectLiveVerification()
        try {
            ChatManagerHolder.bindChatSessionIfPresent(null)
        } catch (_: Exception) { }
        if (commandReceiverRegistered) {
            try { unregisterReceiver(commandReceiver) } catch (_: IllegalArgumentException) { }
            commandReceiverRegistered = false
        }
        captureState = CaptureSessionPolicy.onStopped(captureState)
        streamingConfirmed = false
        lastBitrate = 0L
        // Phase 3: destroy the dual engine here too. onDestroy can run
        // without stopBroadcast (system kill, task removal), and the
        // engine holds a VirtualDisplay, encoders, EGL surfaces and
        // sockets that must not outlive the service.
        releaseDualEngine()
        val destroyedSource = activeVideoSource as? com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource
        try {
            display?.release()
            pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease, destroyedSource?.releaseCompletion())
        } catch (error: Exception) {
            pendingSharedRelease = CaptureCleanup.combine(pendingSharedRelease,
                java.util.concurrent.CompletableFuture<Unit>().apply { completeExceptionally(error) })
            Log.e(TAG, "Destroy cleanup failed: ${error.javaClass.simpleName}")
        }
        sharedAudioEvidence.invalidate()
        display = null
        visualFilter = null
        visualFilterInstalled = false
        activeVideoSource = null
        activeAudioSource = null
        activeMicSource = AudioRouteLabels.SOURCE_NONE
        activeHeadset = false
        releaseProjection()
        com.jubersaleem.mobilegamingstreamer.scene.ReferenceScenes.endProgramme()
        releaseCaptureOwnership()
        // Publish before halting so the destruction event preserves the
        // terminal verdict already published by stopBroadcast/onDisconnect
        // (or the last live state when the system kills an active session)
        // instead of UNKNOWN. Same message scope as before; only the health
        // extra keeps its terminal value.
        // Never erase a failure with generic destruction: the Activity may have
        // missed the earlier broadcast while returning from Android's picker.
        val destroyMessage = when (startupCheckpoint) {
            "ERROR" -> currentMessage
            "STOPPED" -> BroadcastStatusMessages.STOPPED
            else -> "Stream service ended before a confirmed stop. Last stage: $startupCheckpoint. Review permissions, output settings and network, then retry."
        }
        if (startupCheckpoint != "STOPPED" && startupCheckpoint != "ERROR") persistStreamIncident(destroyMessage)
        recordDiagnostic(DiagnosticEventId.SERVICE_DESTROYED, destroyMessage)
        logTerminalReport(destroyMessage)
        publishState(false, destroyMessage, 0L)
        healthMonitor.onStopped()
        super.onDestroy()
    }

    /**
     * Failure-isolated diagnostic recording. An ordinary recording failure
     * can never suppress, delay or change the surrounding streaming action;
     * fatal errors are never caught.
     */
    private fun recordDiagnostic(id: String, detail: String) {
        guardDiagnosticAction {
            diagnostics.record(diagnosticToken, id, detail, SystemClock.elapsedRealtime())
            // Persist major failures, not every bitrate tick or retry (bounded I/O).
            when (id) {
                DiagnosticEventId.PRIMARY_FAILED, DiagnosticEventId.SECONDARY_FAILED,
                DiagnosticEventId.AUTH_FAILED, DiagnosticEventId.RECOVERY_EXPIRED,
                DiagnosticEventId.CAPTURE_REAUTH_FAILED -> persistStreamIncident("$id: $detail")
            }
        }
    }

    /**
     * Log the concise terminal session report. Observational only: runs
     * after the teardown above, and a reporting failure can never affect
     * the terminal state already being published.
     */
    private fun persistStreamIncident(reason: String) {
        if (!diagnostics.hasSession) return
        guardDiagnosticAction {
            val outputs = activeDualEngine?.lifecycle()?.describe() ?: "shared/single output"
            CrashCapture.streamIncident(this, "Outputs: $outputs\n" + diagnostics.terminalReport(
                reason, SystemClock.elapsedRealtime(), recoveryDriver.state.phase,
                healthMonitor.state, recoveryDriver.state.attemptsUsed, callbackRouter.staleDropped))
        }
    }

    private fun logTerminalReport(reason: String) {
        if (!diagnostics.hasSession) return
        guardDiagnosticAction {
            Log.i(TAG, "Session report:\n" + diagnostics.terminalReport(
                reason = reason,
                endMs = SystemClock.elapsedRealtime(),
                phase = recoveryDriver.state.phase,
                health = healthMonitor.state,
                attemptsUsed = recoveryDriver.state.attemptsUsed,
                staleDropped = callbackRouter.staleDropped
            ))
        }
    }

    companion object {
        private val directCompletionGeneration = java.util.concurrent.atomic.AtomicLong(0L)
        const val ACTION_START = "com.jubersaleem.mobilegamingstreamer.action.START_RTMP"
        const val ACTION_STOP = "com.jubersaleem.mobilegamingstreamer.action.STOP_RTMP"
        const val ACTION_SET_BITRATE = "com.jubersaleem.mobilegamingstreamer.action.SET_BITRATE"
        const val ACTION_SET_AUTO_BITRATE = "com.jubersaleem.mobilegamingstreamer.action.SET_AUTO_BITRATE"
        const val ACTION_SET_VISUAL_QUALITY = "com.jubersaleem.mobilegamingstreamer.action.SET_VISUAL_QUALITY"
        const val EXTRA_VISUAL_MODE = "visual_quality_mode"
        const val EXTRA_VISUAL_CUSTOM = "visual_quality_custom"
        const val ACTION_SET_STREAM_AUDIO_MUTED = "com.jubersaleem.mobilegamingstreamer.action.SET_STREAM_AUDIO_MUTED"
        const val ACTION_SET_MIC_MUTED = "com.jubersaleem.mobilegamingstreamer.action.SET_MIC_MUTED"
        const val ACTION_UPDATE_SCENE = "com.jubersaleem.mobilegamingstreamer.action.UPDATE_SCENE"
        const val ACTION_REAUTHORIZE_CAPTURE = "com.jubersaleem.mobilegamingstreamer.action.REAUTHORIZE_CAPTURE"
        const val ACTION_CAPTURE_REAUTH_DENIED = "com.jubersaleem.mobilegamingstreamer.action.CAPTURE_REAUTH_DENIED"
        const val ACTION_RECHECK_YOUTUBE = "com.jubersaleem.mobilegamingstreamer.action.RECHECK_YOUTUBE"
        const val ACTION_MANUAL_STATS_POLL = "com.jubersaleem.mobilegamingstreamer.action.MANUAL_STATS_POLL"
        const val ACTION_SET_STATS_MODE = "com.jubersaleem.mobilegamingstreamer.action.SET_STATS_MODE"
        const val EXTRA_STATS_MODE = "stats_mode"
        const val EXTRA_STREAM_AUDIO_MUTED = "stream_audio_muted"
        const val KEY_STREAM_AUDIO_MUTED = "stream_audio_muted"
        const val EXTRA_MIC_MUTED = "mic_muted"
        const val KEY_MIC_MUTED = "mic_muted"

        /** Shared stop entry point used by the app UI, notification and floating controls. */
        /** Manual stats refresh (dashboard REFRESH button). */
        fun requestYouTubeRecheck(context: Context) {
            context.sendBroadcast(Intent(ACTION_RECHECK_YOUTUBE).setPackage(context.packageName))
        }
        fun requestManualStatsPoll(context: Context) {
            context.sendBroadcast(Intent(ACTION_MANUAL_STATS_POLL).setPackage(context.packageName))
        }
        fun requestStop(context: Context) {
            context.sendBroadcast(Intent(ACTION_STOP).setPackage(context.packageName))
        }
        /** A delayed scoped stop cannot terminate a replacement attempt. */
        internal fun requestStopForAttempt(context: Context, attempt: String) {
            context.sendBroadcast(Intent(ACTION_STOP).setPackage(context.packageName)
                .putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        fun requestAutoBitrate(context: Context, enabled: Boolean) =
            requestAutoBitrateForSession(context, enabled, ThermalWorkloadMonitor.currentSessionId())
        /** The caller supplies the session it actually displayed; stale overlays
         * must not send a request to a replacement broadcast. */
        internal fun requestAutoBitrateForSession(context: Context, enabled: Boolean, sessionId: Long) {
            context.sendBroadcast(Intent(ACTION_SET_AUTO_BITRATE).setPackage(context.packageName)
                .putExtra(EXTRA_ABR_ENABLED, enabled)
                .putExtra(EXTRA_ASI_SESSION, sessionId))
        }
        private fun currentAttempt(context: Context): String? =
            context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE).getString(StartupPipeline.ATTEMPT, null)
        fun requestBitrate(context: Context, bitrate: Int) {
            currentAttempt(context)?.let { requestBitrateForAttempt(context, bitrate, it) }
        }
        internal fun requestBitrateForAttempt(context: Context, bitrate: Int, attempt: String) {
            context.sendBroadcast(Intent(ACTION_SET_BITRATE).setPackage(context.packageName)
                .putExtra(EXTRA_BITRATE, bitrate).putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        fun requestStreamAudioMuted(context: Context, muted: Boolean) {
            currentAttempt(context)?.let { requestStreamAudioMutedForAttempt(context, muted, it) }
        }
        internal fun requestStreamAudioMutedForAttempt(context: Context, muted: Boolean, attempt: String) {
            context.sendBroadcast(Intent(ACTION_SET_STREAM_AUDIO_MUTED).setPackage(context.packageName)
                .putExtra(EXTRA_STREAM_AUDIO_MUTED, muted).putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        fun requestMicMuted(context: Context, muted: Boolean) {
            currentAttempt(context)?.let { requestMicMutedForAttempt(context, muted, it) }
        }
        internal fun requestMicMutedForAttempt(context: Context, muted: Boolean, attempt: String) {
            context.sendBroadcast(Intent(ACTION_SET_MIC_MUTED).setPackage(context.packageName)
                .putExtra(EXTRA_MIC_MUTED, muted).putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        /** P0-C: attach a fresh consent result to the live broadcast (no new session). */
        fun requestCaptureReauth(context: Context, resultCode: Int, resultData: Intent) {
            currentAttempt(context)?.let { requestCaptureReauthForAttempt(context, resultCode, resultData, it) }
        }
        internal fun requestCaptureReauthForAttempt(context: Context, resultCode: Int, resultData: Intent, attempt: String) {
            context.sendBroadcast(Intent(ACTION_REAUTHORIZE_CAPTURE).setPackage(context.packageName)
                .putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_RESULT_DATA, resultData)
                .putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        /** P0-C: the user denied/cancelled reauth consent; need-for-action sticks. */
        fun notifyCaptureReauthDenied(context: Context) {
            currentAttempt(context)?.let { notifyCaptureReauthDeniedForAttempt(context, it) }
        }
        internal fun notifyCaptureReauthDeniedForAttempt(context: Context, attempt: String) {
            context.sendBroadcast(Intent(ACTION_CAPTURE_REAUTH_DENIED).setPackage(context.packageName)
                .putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt))
        }
        /** H8 push: absent extra = "no scene" (swap home to passthrough). */
        fun requestSceneUpdate(context: Context, sceneConfig: String?, transition: String? = null,
            attempt: String? = currentAttempt(context)) {
            if (attempt.isNullOrBlank()) return
            val update = Intent(ACTION_UPDATE_SCENE).setPackage(context.packageName)
                .putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt)
            if (sceneConfig != null) update.putExtra(EXTRA_SCENE_CONFIG, sceneConfig)
            // J4: absent/garbage transition extra = CUT (today's behavior).
            if (transition != null) update.putExtra(EXTRA_SCENE_TRANSITION, transition)
            context.sendBroadcast(update)
        }
        const val EXTRA_BITRATE = "video_bitrate"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_STREAM_URL = "stream_url"
        // N4 dual output: full RTMP URL for the second output (blank =
        // single-output session, historical behavior) + dashboard labels.
        const val EXTRA_SECONDARY_STREAM_URL = "secondary_stream_url"
        const val EXTRA_PRIMARY_LABEL = "primary_label"
        const val EXTRA_SECONDARY_LABEL = "secondary_label"
        // Part E outputs #3+: parallel string-array lists (urls[i] <>
        // labels[i]); absent/empty = single/dual session, historical
        // behavior. A configured-but-invalid URL refuses the start.
        const val EXTRA_EXTRA_STREAM_URLS = "extra_stream_urls"
        const val EXTRA_EXTRA_LABELS = "extra_labels"
        // N6 governor switch (default true) + N3 provisioned ids.
        const val EXTRA_ABR_ENABLED = "abr_enabled"
        internal const val EXTRA_ASI_SESSION = "asi_session"
        const val EXTRA_DIRECT_BROADCAST_ID = "direct_broadcast_id"
        const val EXTRA_DIRECT_VIDEO_ID = "direct_video_id"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_FPS = "fps"
        // M3/M4 workspace selections: bits/sec for the requested
        // profile (<= 0 = profile default) and I-frame interval in
        // seconds (coerced to 1–4, 2 default).
        const val EXTRA_STREAM_BITRATE = "stream_bitrate_bps"
        const val EXTRA_IFRAME_SECONDS = "iframe_seconds"
        const val EXTRA_ORIENTATION = "orientation"

        /** Per-destination output plan description (diagnostics only). */
        /**
         * The validated session plan ([com.jubersaleem.mobilegamingstreamer.destinations.LiveOutputPlanCodec],
         * `v1`). CONSUMED in [startBroadcast]: when present and decodable
         * it is authoritative for the encoder's resolution, frame rate,
         * orientation and bitrate. The scalar extras below remain as the
         * fallback for callers that have no plan (capture test, adb).
         *
         * Stage 0: before this, the extra was written by the activity
         * and never read — two sources of truth, one of them dead.
         */
        const val EXTRA_OUTPUT_PLAN = "output_plan"
        /**
         * Phase 3: the v2 plan (endpoints + routes). Preferred over
         * [EXTRA_OUTPUT_PLAN] when present; the v1 extra stays supported
         * so an older caller still starts a session.
         */
        const val EXTRA_OUTPUT_PLAN_V2 = "output_plan_v2"
        const val EXTRA_STREAMING_MODE = "streaming_mode"
        const val EXTRA_AUDIO_MODE = "audio_mode"
        const val EXTRA_SCENE_SOURCE = "scene_source"
        // P3: true when the delivered scene encoding is exactly the
        // untouched shipped default (capture-only intent — the direct
        // pipeline serves it; the compositor runs for real content).
        const val EXTRA_SCENE_PRISTINE_DEFAULT = "scene_pristine_default"
        const val EXTRA_SCENE_FALLBACK_DONE = "scene_fallback_done"
        const val EXTRA_SCENE_FALLBACK_REASON = "scene_fallback_reason"
        const val EXTRA_SCENE_TEXT = "scene_text"
        const val EXTRA_SCENE_TEXT2 = "scene_text2"
        const val EXTRA_SCENE_TRANSITION = "scene_transition"
        const val EXTRA_SCENE_CONFIG = "scene_config"
        const val AUDIO_MODE_MIC = "MIC"
        const val AUDIO_MODE_GAME = "GAME"
        const val AUDIO_MODE_BOTH = "BOTH"
        const val AUDIO_MODE_NORMAL = "NORMAL"
        const val AUDIO_MODE_BALANCED = "BALANCED"
        const val ACTION_STATUS = "com.jubersaleem.mobilegamingstreamer.action.RTMP_STATUS"
        const val EXTRA_STATUS_ACTIVE = "status_active"
        const val EXTRA_STATUS_MESSAGE = "status_message"
        const val EXTRA_STATUS_BITRATE = "status_bitrate"
        const val EXTRA_STATUS_AEC = "status_aec"
        const val EXTRA_STATUS_NS = "status_ns"
        const val EXTRA_STATUS_VOICE = "status_voice_optimized"
        const val EXTRA_STATUS_MIC_SOURCE = "status_mic_source"
        const val EXTRA_STATUS_HEADSET = "status_headset"
        const val EXTRA_STATUS_STREAM_MUTED = "status_stream_muted"
        const val EXTRA_STATUS_CAPTURE = "status_capture_running"
        const val EXTRA_STATUS_VIDEO_PAUSED = "status_video_paused"
        const val EXTRA_STATUS_CAPTURE_STATE = "status_capture_state"
        /** Bounded diagnostic source recorded when Android ended screen capture. Never an OS reason code. */
        const val EXTRA_STATUS_CAPTURE_SOURCE = "status_capture_source"
        /** Per-output requested/codec-verified orientation line for the live overlay. */
        const val EXTRA_STATUS_OUTPUT_ORIENTATIONS = "status_output_orientations"
        const val EXTRA_STATUS_HEALTH = "status_health"
        // M6 telemetry extras (measured values only; drops are sender
        // queue-full counts, i.e. network backpressure evidence).
        const val EXTRA_STATUS_DROPPED_VIDEO = "status_dropped_video"
        const val EXTRA_STATUS_DROPPED_AUDIO = "status_dropped_audio"
        const val EXTRA_STATUS_ENCODER_OK = "status_encoder_ok"
        const val EXTRA_STATUS_SENDER_OK = "status_sender_ok"
        const val EXTRA_STATUS_NETWORK_OK = "status_network_ok"
        const val EXTRA_STATUS_SURFACE_HINT = "status_surface_hint"
        // N4/N6 dashboard extras (measured values; -1 longs = unknown).
        const val EXTRA_STATUS_OUTPUTS_LINE = "status_outputs_line"
        const val EXTRA_STATUS_OUTPUTS_CODEC = "status_outputs_codec"
        const val EXTRA_STATUS_PRIMARY_STATE = "status_primary_state"
        const val EXTRA_STATUS_SECONDARY_STATE = "status_secondary_state"
        const val EXTRA_STATUS_SECONDARY_BITRATE = "status_secondary_bitrate"
        const val EXTRA_STATUS_SECONDARY_HEALTH = "status_secondary_health"
        const val EXTRA_STATUS_SECONDARY_DROPPED_VIDEO = "status_secondary_dropped_video"
        const val EXTRA_STATUS_SECONDARY_DROPPED_AUDIO = "status_secondary_dropped_audio"
        const val EXTRA_STATUS_RECONNECTS_PRIMARY = "status_reconnects_primary"
        const val EXTRA_STATUS_RECONNECTS_SECONDARY = "status_reconnects_secondary"
        // Part E outputs #3+ compact line ("Kick live • Backup retrying…").
        const val EXTRA_STATUS_EXTRA_OUTPUTS = "status_extra_outputs"
        const val EXTRA_STATUS_REQUESTED_BITRATE = "status_requested_bitrate"
        const val EXTRA_STATUS_APPLIED_BITRATE = "status_applied_bitrate"
        const val EXTRA_STATUS_MEASURED_BITRATE = "status_measured_bitrate"
        const val EXTRA_STATUS_ABR_ENABLED = "status_abr_enabled"
        const val EXTRA_STATUS_ABR_PROOF = "status_abr_proof"
        const val EXTRA_STATUS_MIC_MUTED = "status_mic_muted"
        const val EXTRA_STATUS_FPS = "status_fps"
        internal const val EXTRA_REQUESTED_MEDIA_EVIDENCE = "requested_media_evidence"
        const val EXTRA_STATUS_FPS_AT = "status_fps_at_elapsed"
        internal const val EXTRA_STATUS_OWNER = "status_owner"
        const val EXTRA_STATUS_SESSION_WALL_START = "status_session_wall_start"
        const val EXTRA_STATUS_STATS_CONCURRENT = "status_stats_concurrent"
        const val EXTRA_STATUS_STATS_TOTAL = "status_stats_total"
        const val EXTRA_STATUS_STATS_AT = "status_stats_at"
        const val EXTRA_STATUS_STATS_LIKES = "status_stats_likes"
        const val EXTRA_STATUS_YT_QUOTA_UNITS = "status_yt_quota_units"
        const val EXTRA_STATUS_YT_QUOTA_REQUESTS = "status_yt_quota_requests"
        const val EXTRA_STATUS_YT_DAILY_UNITS = "status_yt_daily_units"
        const val KEY_YT_QUOTA_UNITS = "yt_quota_units"
        const val EXTRA_STATUS_LIVE_START = "status_live_start"
        const val EXTRA_STATUS_DIRECT_PHASE = "status_direct_phase"
        const val EXTRA_STATUS_DIRECT_DETAIL = "status_direct_detail"
        const val EXTRA_STATUS_DIRECT_LIVE_CONFIRMED = "status_direct_live_confirmed"
        /** R9: scene-delivery ack ([DELIVERY_APPLIED]/[DELIVERY_FAILED]); absent on all other publishes. */
        const val EXTRA_STATUS_DELIVERY = "status_delivery"
        const val DELIVERY_APPLIED = "applied"
        const val DELIVERY_FAILED = "failed"
        const val STATE_PREFS = "broadcast_state"
        const val KEY_ACTIVE = "active"
        const val KEY_MESSAGE = "message"
        const val KEY_BITRATE = "bitrate"
        const val KEY_HEALTH = "health"
        const val KEY_CAPTURE_STATE = "capture_state"
        const val KEY_CAPTURE_SOURCE = "capture_source"
        const val KEY_OUTPUT_ORIENTATIONS = "output_orientations"
        // M6 persisted telemetry (last-known while the UI recreates).
        const val KEY_DROPPED_VIDEO = "dropped_video"
        const val KEY_DROPPED_AUDIO = "dropped_audio"
        const val KEY_ENCODER_OK = "encoder_ok"
        const val KEY_SENDER_OK = "sender_ok"
        const val KEY_NETWORK_OK = "network_ok"
        const val KEY_SURFACE_HINT = "surface_hint"
        const val KEY_HEARTBEAT = "service_heartbeat"
        // N4/N6 persisted dashboard truth (last-known across UI recreation).
        const val KEY_OUTPUTS_LINE = "outputs_line"
        const val KEY_OUTPUTS_CODEC = "outputs_codec"
        const val KEY_PRIMARY_STATE = "primary_state"
        const val KEY_SECONDARY_STATE = "secondary_state"
        const val KEY_SECONDARY_BITRATE = "secondary_bitrate"
        const val KEY_SECONDARY_HEALTH = "secondary_health"
        const val KEY_SECONDARY_DROPPED_VIDEO = "secondary_dropped_video"
        const val KEY_SECONDARY_DROPPED_AUDIO = "secondary_dropped_audio"
        const val KEY_RECONNECTS_PRIMARY = "reconnects_primary"
        const val KEY_RECONNECTS_SECONDARY = "reconnects_secondary"
        const val KEY_EXTRA_OUTPUTS_LINE = "extra_outputs_line"
        const val KEY_REQUESTED_BITRATE = "requested_bitrate"
        const val KEY_APPLIED_BITRATE = "applied_bitrate"
        const val KEY_MEASURED_BITRATE = "measured_bitrate"
        const val KEY_ABR_ENABLED = "abr_enabled"
        const val KEY_ABR_PROOF = "abr_proof"
        const val KEY_ABR_PROOF_MS = "abr_proof_ms"
        const val KEY_OUTPUT_FPS = "output_fps"
        const val KEY_OUTPUT_FPS_AT = "output_fps_at_elapsed"
        internal const val KEY_STATUS_OWNER = "status_owner"
        /** Shared encoder prepared rung; not a measured output format. */
        const val KEY_OUTPUT_RESOLUTION = "output_resolution"
        const val KEY_SESSION_WALL_START = "session_wall_start"
        const val KEY_STATS_CONCURRENT = "stats_concurrent"
        const val KEY_STATS_TOTAL = "stats_total"
        const val KEY_STATS_LIKES = "stats_likes"
        const val KEY_STATS_AT = "stats_at"

        /** YouTube's authoritative live start (epoch ms; 0 = unknown). */
        const val KEY_LIVE_START = "live_start"
        const val KEY_DIRECT_PHASE = "direct_phase"
        const val KEY_DIRECT_DETAIL = "direct_detail"
        const val KEY_DIRECT_LIVE_CONFIRMED = "direct_live_confirmed"
        /** K9: persisted provider half of the widget metrics snapshot. */
        const val KEY_WIDGET_METRICS = "widget_metrics"
        private const val STREAM_HEALTH_CHECK_INTERVAL_MS = 5_000L
        private const val STARTUP_TIMEOUT_MS = 25_000L
        private const val DIRECT_LIVE_VERIFY_POLL_MS = 15_000L
        private const val DIRECT_LIVE_VERIFY_TIMEOUT_MS = 180_000L
        private const val TAG = "MGS-RTMP"
        private const val CHANNEL_ID = "live_broadcast"
        private const val NOTIFICATION_ID = 1002
    }
}
