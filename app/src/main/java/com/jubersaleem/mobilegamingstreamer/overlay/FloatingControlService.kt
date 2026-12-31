package com.jubersaleem.mobilegamingstreamer.overlay

import android.app.Service
import android.media.AudioManager
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewTreeObserver
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.jubersaleem.mobilegamingstreamer.R
import com.jubersaleem.mobilegamingstreamer.ThemePrefs
import com.jubersaleem.mobilegamingstreamer.AudioRouteLabels
import com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService
import com.jubersaleem.mobilegamingstreamer.capture.StartupPipeline
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.classifyBroadcastStatus
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import com.jubersaleem.mobilegamingstreamer.capture.SpeakerMutePolicy
import com.jubersaleem.mobilegamingstreamer.capture.SpeakerMuteState
import com.jubersaleem.mobilegamingstreamer.capture.VitalFormats
import kotlin.math.abs
import androidx.compose.ui.graphics.toArgb
import com.jubersaleem.mobilegamingstreamer.MgsPalette

/** Compact recorder-style bubble. The expanded controls are shown only on user tap. */
class FloatingControlService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var destroying = false
    private val windows = OverlayWindowOwner<View>(
        permitted = { !destroying && Settings.canDrawOverlays(this) },
        windowFailure = { it is WindowManager.BadTokenException || it is SecurityException || it is IllegalArgumentException },
        unavailable = {
            // Only floating UI is disabled. Never send STOP or release capture here.
            handler.removeCallbacksAndMessages(null)
            removeOverlayViews()
            stopSelf()
        }
    )
    private val displayRefresh = Runnable {
        if (windows.allowed()) {
            refreshDashboardForDisplay()
            fitPanelToDisplay()
            // Rotation or display-size change must re-clamp every overlay
            // window, not just the compact dashboard and panel.
            chatCards?.fitToDisplay()
            handler.removeCallbacks(themeRefresh)
            handler.post(themeRefresh)
        }
    }
    private val permissionChanged = android.app.AppOpsManager.OnOpChangedListener { op, pkg ->
        if (op == android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW && pkg == packageName) {
            handler.removeCallbacks(displayRefresh)
            handler.post(displayRefresh)
        }
    }
    private fun attachOverlay(view: View, params: WindowManager.LayoutParams): Boolean =
        windows.attach(view) { wm.addView(view, params) }
    private fun detachOverlay(view: View) = windows.detach(view) { wm.removeViewImmediate(view) }
    private fun updateOverlay(view: View, params: WindowManager.LayoutParams) {
        windows.update(view) { wm.updateViewLayout(view, params) }
    }
    private var bubble: ImageView? = null
    private var panel: View? = null
    private val tabContainers = linkedMapOf<String, LinearLayout>()
    private val tabButtons = linkedMapOf<String, Button>()
    private var activeTab = "STREAM"
    private var floatingAudioPanel: FloatingAudioPanel? = null
    private var mergedPanel = false
    private var compact: View? = null
    private var chatController: OverlayChatController? = null
    private var chatCards: OverlayChatCardsController? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var dismissTarget: TextView? = null
    private var dismissingBubble = false
    private var panelParams: WindowManager.LayoutParams? = null
    private var compactParams: WindowManager.LayoutParams? = null
    private var dashWindowType: Int = 0
    private var dashWindowFlags: Int = 0
    private var dashSnapshot: DashSnapshot? = null
    /** Debug-only layout preview. Always false in a release build. */
    private var layoutPreview = false
    private var layoutPreviewDark: Boolean? = null
    /** Debug-only: a sample state to measure, or null for the plain preview. */
    private var layoutSample: FloatingStatus? = null
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            // Post so the new display metrics are settled before measuring.
            if (destroying) return
            handler.removeCallbacks(displayRefresh)
            handler.post(displayRefresh)
        }
        override fun onLowMemory() {}
    }
    private val dimRunnable = Runnable { bubble?.alpha = 0.38f }

    /** Refreshes the card's duration once a second while the card is visible. Stops itself when hidden. */
    private val sessionTicker = object : Runnable {
        override fun run() {
            if (panel?.visibility != View.VISIBLE) return
            refreshBroadcastState()
            renderFooter()
            renderAsi()
            handler.postDelayed(this, OverlayRefreshPolicy.intervalMs(
                com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.value.constrained ||
                    com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.optionalWorkOff))
        }
    }
    private var statusReceiverRegistered = false
    private var stopButton: Button? = null
    private var asiDetails: TextView? = null
    private var asiAutoButton: Button? = null
    private var displayedAsiSession: Long? = null
    private var speakerSwitch: PillSwitchView? = null
    private var statusLabel: TextView? = null
    private var footerLabel: TextView? = null
    private var displayedAttempt: String? = null
    private var broadcastActive = false
    private var broadcastStarting = false
    private var broadcastMessage = "Broadcast setup ready"
    private var micSource = AudioRouteLabels.SOURCE_NONE
    private var speakerMuteState = SpeakerMuteState()
    private var streamAudioMuted = false
    private var streamAudioSwitch: PillSwitchView? = null
    private var micSwitch: PillSwitchView? = null
    private val stopConfirm = StopConfirmation()
    /** True only after the user confirms a stop. Cleared when the broadcast ends. */
    private var stopRequested = false
    /** A STOP command must never leave the button disabled forever. */
    private val stopCompletionTimeout = Runnable {
        if (!stopRequested || (!broadcastActive && !broadcastStarting)) return@Runnable
        stopRequested = false
        broadcastMessage = "Stop did not complete — tap Stop again"
        // Unscoped retry: a stale attempt extra must not discard the user's STOP.
        RtmpBroadcastService.requestStop(this)
        renderBroadcastState()
    }
    // N5/N6 dashboard truth (bounded row codec plus its safe text projection).
    private var outputsLine = ""
    private var outputsCodec: String? = null
    private var outputRows: ArcDestinationListView? = null
    private var orientationLabel: TextView? = null
    private var captureInterruptionCard: LinearLayout? = null
    private var captureInterruptionText: TextView? = null
    private var capturePhase = "NOT_STARTED"
    private var captureSource: String? = null
    private var outputOrientations = ""
    private var requestedBitrate = 0
    private var appliedBitrate = 0
    private var measuredBitrate = 0L
    private var abrProof = ""
    private var micMuted = false
    private val fpsSnapshot = com.jubersaleem.mobilegamingstreamer.capture.FpsStatusSnapshot()
    private fun freshCodecFps(): Int = fpsSnapshot.value(android.os.SystemClock.elapsedRealtime(),
        com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId)
    /** Encoder resolution rung as persisted by the capture service. */
    private var prefsResolution = ""
    private var reconnectsPrimary = 0
    private var reconnectsSecondary = 0
    private var droppedVideo = 0L
    private var droppedAudio = 0L
    private var secondaryDroppedVideo = 0L
    private var secondaryDroppedAudio = 0L
    private var statsConcurrent = -1L
    private var statsTotal = -1L
    private var statsLikes = -1L
    private var statsAt = 0L
    // Quota-optimization task: honest counters from the service's
    // session ledger + the coordinated daily device estimate.
    private var ytQuotaUnits = 0
    private var ytQuotaRequests = 0
    private var ytDailyUnits = 0
    private var sessionWallStart = 0L
    // N5 compact-dashboard session flags: auto-opened once per live
    // session, never against an explicit user hide.
    private var dashAutoShown = false
    private var dashUserHidden = false
    /** Part D single-row dashboard (null until created). */
    private var liveDashboardView: LiveDashboardView? = null
    /** Authoritative LIVE flag from the service (YouTube or custom). */
    private var directLiveConfirmed = false
    /** Authoritative live start (epoch ms; 0 = not live yet). */
    private var liveStartMs = 0L
    /**
     * YouTube Direct lifecycle phase from the service. IDLE means no Direct
     * session (custom RTMP): there is no lifecycle signal, so LIVE is not gated.
     */
    private var directPhase: String = com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
    /** Why the Direct phase is what it is (e.g. sign-in needed); shown while CONNECTING/ERROR. */
    private var directPhaseDetail: String = ""
    /** Direct broadcast title (from the Direct metadata prefs). */
    private var streamTitle = ""
    // Expanded-card metric values and labels (null while the card is not built).
    private var metricWatching: TextView? = null
    private var metricViews: TextView? = null
    private var metricMessages: TextView? = null
    private var metricTitle: TextView? = null
    private var metricDuration: TextView? = null
    private var metricResolution: TextView? = null
    private var metricFps: TextView? = null
    private var metricBitrate: TextView? = null
    private var connectionLabel: TextView? = null
    private var destinationLabel: TextView? = null
    private var chatSectionView: View? = null
    private var lastVitalsMs = 0L
    private var lastAcceptedStatusOwner: String? = null

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != RtmpBroadcastService.ACTION_STATUS) return
            // Activity provisioning messages are patches, NOT complete service
            // snapshots. Missing extras must never erase live confirmation or stats.
            if (!intent.hasExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START)) {
                if (!broadcastActive && !directLiveConfirmed &&
                    com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() !=
                        com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST) {
                    displayedAttempt = intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT)?.takeIf { it.isNotBlank() }
                    directPhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE) ?: directPhase
                    directPhaseDetail = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL) ?: directPhaseDetail
                    broadcastMessage = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE) ?: broadcastMessage
                    broadcastStarting = isStartingBroadcastMessage(broadcastMessage)
                    renderBroadcastState()
                    renderDashboard()
                }
                return
            }
            val currentOwner = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId
            val observedOwner = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OWNER)
            val incomingWallStart = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START, 0L)
            val incomingActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
            val broadcastOwnsCapture = com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
                com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST
            if (lastAcceptedStatusOwner != null && lastAcceptedStatusOwner != currentOwner) {
                fpsSnapshot.clear()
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
                if (lastAcceptedStatusOwner != null && lastAcceptedStatusOwner != currentOwner) {
                    // A new status owner means a new broadcast session: old
                    // chat must not survive into it.
                    chatController?.resetForNewSession()
                    chatCards?.resetForNewSession()
                }
                lastAcceptedStatusOwner = currentOwner
            }
            displayedAttempt = intent.getStringExtra(StartupPipeline.EXTRA_ATTEMPT)?.takeIf { it.isNotBlank() }
            broadcastActive = incomingActive
            broadcastMessage = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE) ?: "Broadcast status updated"
            micSource = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_SOURCE, AudioRouteLabels.SOURCE_NONE)
            broadcastStarting = !broadcastActive && isStartingBroadcastMessage(broadcastMessage)
            if (!broadcastActive && !broadcastStarting) {
                stopRequested = false
                handler.removeCallbacks(stopCompletionTimeout)
                // A previous session's chat must not remain visible after
                // the broadcast ends; the next start begins with a clean tail.
                chatController?.resetForNewSession()
                chatCards?.resetForNewSession()
            }
            outputsCodec = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_CODEC) ?: outputsCodec
            outputsLine = com.jubersaleem.mobilegamingstreamer.capture.OutputStatusCodec.displayLine(
                outputsCodec,
                intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_LINE) ?: outputsLine
            )
            capturePhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_CAPTURE_STATE) ?: capturePhase
            captureSource = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_CAPTURE_SOURCE)
            outputOrientations = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUT_ORIENTATIONS)
                ?: outputOrientations
            renderCaptureInterruption()
            renderOrientationLine()
            requestedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_REQUESTED_BITRATE, 0)
            appliedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_APPLIED_BITRATE, 0)
            measuredBitrate = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_MEASURED_BITRATE, 0L)
            abrProof = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_ABR_PROOF) ?: abrProof
            streamAudioMuted = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_STREAM_MUTED, false)
            micMuted = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_MUTED, false)
            fpsSnapshot.observe(observedOwner.orEmpty(),
                intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_FPS, 0),
                intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_FPS_AT, 0L))
            reconnectsPrimary = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_RECONNECTS_PRIMARY, 0)
            reconnectsSecondary = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_RECONNECTS_SECONDARY, 0)
            droppedVideo = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_DROPPED_VIDEO, 0L)
            droppedAudio = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_DROPPED_AUDIO, 0L)
            secondaryDroppedVideo = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_DROPPED_VIDEO, 0L)
            secondaryDroppedAudio = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SECONDARY_DROPPED_AUDIO, 0L)
            statsConcurrent = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_CONCURRENT, -1L)
            statsTotal = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_TOTAL, -1L)
            statsLikes = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_LIKES, -1L)
            statsAt = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_STATS_AT, 0L)
            ytQuotaUnits = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_QUOTA_UNITS, ytQuotaUnits)
            ytQuotaRequests = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_QUOTA_REQUESTS, ytQuotaRequests)
            ytDailyUnits = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_DAILY_UNITS, ytDailyUnits)
            sessionWallStart = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START, 0L)
            directLiveConfirmed = intent.getBooleanExtra(
                RtmpBroadcastService.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, false
            )
            liveStartMs = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_LIVE_START, 0L)
            directPhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE)
                ?: com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
            directPhaseDetail = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL).orEmpty()
            renderBroadcastState()
            renderStreamAudioState()
            renderMicState()
            renderDashboard()
            renderSession()
            renderFooter()
            maybeAutoShowDash()
            if (!broadcastActive && !broadcastStarting) {
                // Session end re-arms the auto-open for the next one.
                dashAutoShown = false
                dashUserHidden = false
                if (bubble == null) stopSelf()
            }
        }
    }

    /**
     * N5 auto-open: the first confirmed connection of a session
     * raises the compact dashboard over the bubble (once per
     * session, never against an explicit user hide, never over the
     * open full panel). Closing it never touches the stream — the
     * RTMP service owns the session.
     */
    private fun maybeAutoShowDash() {
        if (!broadcastActive || dashAutoShown || dashUserHidden) return
        if (panel?.visibility == View.VISIBLE || compact?.visibility == View.VISIBLE) return
        if (bubble == null) return
        dashAutoShown = true
        showCompact()
    }

    private val themeRefresh = Runnable {
        if (!windows.allowed()) return@Runnable
        // Do not recolour all TextViews: error/live/mute semantics must survive.
        panel?.background = panelSurfaceBackground()
        connectionLabel?.setTextColor(clayPalette.muted.toArgb())
        metricTitle?.setTextColor(clayPalette.text.toArgb())
        outputRows?.applyTheme(clayPalette)
        chatController?.applyTheme(clayPalette)
        chatCards?.applyTheme(clayPalette)
        listOf(speakerSwitch, streamAudioSwitch, micSwitch).forEach { it?.applyTheme(clayPalette) }
        renderBroadcastState()
        bubble?.background = themedOverlaySurface().apply { cornerRadius = dp(100).toFloat() }
        if (compact != null) rebuildDashboard()
        applyPanelLayout()
        renderDashboard()
        compact?.background = themedOverlaySurface()
    }
    private val themeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key?.startsWith("theme_") == true) {
            handler.removeCallbacks(themeRefresh)
            handler.post(themeRefresh)
        }
    }

    @Suppress("UnspecifiedRegisterReceiverFlag") // Pre-33 path is protected by the signature permission below.
    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(RtmpBroadcastService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(broadcastReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(broadcastReceiver, filter, packageName + ".permission.INTERNAL_CONTROL", null)
        statusReceiverRegistered = true
        getSystemService(android.app.AppOpsManager::class.java).startWatchingMode(
            android.app.AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionChanged)
        registerComponentCallbacks(configCallbacks)
        bubblePrefs.registerOnSharedPreferenceChangeListener(themeListener)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow Display over other apps first", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_DEBUG_LAYOUT_PREVIEW) {
            if (isDebuggableBuild()) handleLayoutPreview(intent) else stopSelf()
            return START_NOT_STICKY
        }
        if (layoutPreview) leaveLayoutPreview()
        val prefs = getSharedPreferences("mgs_preferences", MODE_PRIVATE)
        // Direct broadcast title for the pill's info column (the same
        // prefs key the Direct metadata UI owns; blank = app name).
        streamTitle = prefs.getString("direct_title", "").orEmpty()
        if (intent?.action == ACTION_SHOW) prefs.edit().putBoolean(KEY_BUBBLE_DISMISSED, false).apply()
        if (prefs.getBoolean(KEY_BUBBLE_DISMISSED, false)) { stopSelf(); return START_NOT_STICKY }
        refreshBroadcastState()
        if (bubble == null) createBubble()
        refreshDashboardForDisplay()
        try {
            ChatManagerHolder.get(this).startAll()
        } catch (_: Exception) {
        }
        chatController?.start()
        chatCards?.start()
        adoptSpeakerMuteOwnership()
        streamAudioMuted = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE).getBoolean(RtmpBroadcastService.KEY_STREAM_AUDIO_MUTED, false)
        micMuted = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE).getBoolean(RtmpBroadcastService.KEY_MIC_MUTED, false)
        renderBroadcastState()
        renderSpeakerState()
        renderStreamAudioState()
        renderMicState()
        renderDashboard()
        renderSession()
        renderFooter()
        // Restored live session (service restart / overlay rebirth):
        // the compact dashboard is the reopened truth, not the bare
        // bubble — unless the user hid it (dismiss-safe either way).
        if ((broadcastActive || broadcastStarting) && !dashUserHidden && compact?.visibility != View.VISIBLE) {
            dashAutoShown = true
            showCompact()
        } else {
            scheduleDim()
        }
        return START_NOT_STICKY
    }

    private fun createBubble() {
        if (bubble != null || !windows.allowed()) return
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val overlayFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_mgs_clay_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = themedOverlaySurface().apply { cornerRadius = dp(100).toFloat() }
            alpha = 1f
            contentDescription = "Open Mobile Gaming Streamer controls"
        }
        // Gravity TOP|END measures x from the RIGHT, but every drag and
        // clamp below thinks in left/top from the top-left. That mismatch
        // inverted horizontal dragging and made the right edge
        // unreachable. TOP|START makes the stored numbers the real
        // offsets, so drag maths and clamping agree with the window.
        val lp = WindowManager.LayoutParams(dp(48), dp(48), type, overlayFlags, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(180)
        }
        // Restore where the user left it, clamped to the current
        // display so a rotation or a stale value cannot strand it.
        val screenBounds = android.graphics.Rect()
        wm.defaultDisplay.getRectSize(screenBounds)
        val restored = OverlayPosition.restore(
            savedLeft = bubblePrefs.getInt(KEY_BUBBLE_LEFT, -1).takeIf { it >= 0 },
            savedTop = bubblePrefs.getInt(KEY_BUBBLE_TOP, -1).takeIf { it >= 0 },
            screenWidth = screenBounds.width(),
            screenHeight = screenBounds.height(),
            width = dp(48),
            height = dp(48)
        )
        lp.x = restored.left
        lp.y = restored.top
        bubbleParams = lp
        bubble = icon
        if (!attachOverlay(icon, lp)) return
        createDismissTarget(type)
        // N5: created once alongside the bubble/panel (visibility
        // toggles only — never duplicated, never stale).
        if (compact == null) createCompact(type, overlayFlags)
        // Layer-2 chat cards: their own window (created once with
        // the rest, shown only while cards are alive).
        if (chatCards == null) {
            chatCards = OverlayChatCardsController(this, wm, type, overlayFlags, clayPalette)
            chatCards?.start()
        }
        icon.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var initialX = 0
            private var initialY = 0
            private var dragged = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        // Anchor from the position actually on screen, so
                        // the gesture is exact even if something moved the
                        // pill outside our knowledge (rotation, IME).
                        val live = IntArray(2)
                        icon.getLocationOnScreen(live)
                        initialX = live[0]
                        initialY = live[1]
                        lp.x = initialX
                        lp.y = initialY
                        dragged = false
                        dismissingBubble = false
                        brighten()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > dp(5) || abs(dy) > dp(5)) { dragged = true; showDismissTarget() }
                        val bounds = android.graphics.Rect()
                        wm.defaultDisplay.getRectSize(bounds)
                        // One shared, unit-tested geometry core: the same
                        // clamp the tests cover, applied from the
                        // ACTION_DOWN anchor so nothing compounds.
                        val moved = OverlayPosition(initialX, initialY).clampDraggedTo(
                            dx = dx.toInt(),
                            dy = dy.toInt(),
                            screenWidth = bounds.width(),
                            screenHeight = bounds.height(),
                            width = icon.width,
                            height = icon.height
                        )
                        lp.x = moved.left
                        lp.y = moved.top
                        updateOverlay(icon, lp)
                        dismissTarget?.let { target ->
                            val location = IntArray(2); target.getLocationOnScreen(location)
                            val cx = event.rawX.toInt(); val cy = event.rawY.toInt()
                            dismissingBubble = cx >= location[0] && cx <= location[0] + target.width && cy >= location[1] && cy <= location[1] + target.height
                            target.alpha = if (dismissingBubble) 1f else 0.72f
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        val shouldDismiss = dismissingBubble
                        hideDismissTarget()
                        if (dragged && shouldDismiss) {
                            dismissBubbleByDrag()
                        } else {
                            if (dragged) persistBubblePosition(lp.x, lp.y)
                            if (!dragged) togglePanel()
                        }
                        scheduleDim()
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        hideDismissTarget()
                        if (dragged) persistBubblePosition(lp.x, lp.y)
                        scheduleDim()
                        return true
                    }
                }
                return false
            }
        })
        createPanel(type, overlayFlags)
    }

    private fun attachWindowDrag(
        handle: View,
        windowView: View,
        lp: WindowManager.LayoutParams,
        widthPx: Int,
        heightPx: Int,
        widthOf: (() -> Int)? = null
    ) {
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startX = 0
            private var startY = 0
            private var dragged = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = lp.x
                        startY = lp.y
                        dragged = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > dp(6) || abs(dy) > dp(6)) dragged = true
                        if (!dragged) return true
                        val bounds = android.graphics.Rect()
                        wm.defaultDisplay.getRectSize(bounds)
                        // Same verified geometry core as the bubble: no
                        // sign flip, no separate clamp to drift from it.
                        val moved = OverlayPosition(startX, startY).clampDraggedTo(
                            dx = dx.toInt(),
                            dy = dy.toInt(),
                            screenWidth = bounds.width(),
                            screenHeight = bounds.height(),
                            width = widthOf?.invoke() ?: widthPx,
                            height = heightPx
                        )
                        lp.x = moved.left
                        lp.y = moved.top
                        try { updateOverlay(windowView, lp) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragged) {
                            v.isPressed = false
                            // Only the dashboard persists here; the
                            // panel is transient and reopens centred.
                            if (compact != null && windowView === compact) {
                                try {
                                    bubblePrefs.edit()
                                        .putInt(KEY_DASHBOARD_LEFT, lp.x)
                                        .putInt(KEY_DASHBOARD_TOP, lp.y)
                                        .apply()
                                } catch (_: Exception) {
                                }
                                if (layoutPreview) Log.i(BAR_LOG_TAG, "dragged x=${lp.x} y=${lp.y}")
                            }
                            return true
                        }
                        return false
                    }
                }
                return false
            }
        })
    }

    /** Current display width in px, used for centring and clamping. */
    private fun screenWidthPx(): Int {
        val bounds = android.graphics.Rect()
        try { wm.defaultDisplay.getRectSize(bounds) } catch (_: Exception) { }
        return if (bounds.width() > 0) bounds.width() else resources.displayMetrics.widthPixels
    }

    /** Current display height in px. */
    private fun screenHeightPx(): Int {
        val bounds = android.graphics.Rect()
        try { wm.defaultDisplay.getRectSize(bounds) } catch (_: Exception) { }
        return if (bounds.height() > 0) bounds.height() else resources.displayMetrics.heightPixels
    }

    /** Where the pill's position lives; same store as the other UI flags. */
    private val bubblePrefs by lazy { getSharedPreferences("mgs_preferences", MODE_PRIVATE) }

    /**
     * Remember where the user put the pill.
     *
     * Written on gesture end rather than on every MOVE so a drag costs
     * one disk write, and only ever as a plain left/top pair (no
     * credentials, nothing sensitive).
     */
    private fun persistBubblePosition(left: Int, top: Int) {
        try {
            bubblePrefs.edit()
                .putInt(KEY_BUBBLE_LEFT, left)
                .putInt(KEY_BUBBLE_TOP, top)
                .apply()
        } catch (_: Exception) {
            // A failed write costs the user one drag after restart; it
            // must never crash the overlay.
        }
    }

    private fun createPanel(type: Int, flags: Int) {
        if (panel != null || !windows.allowed()) return
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        // Header: real launcher icon, app title and destination, collapse, hide.
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageDrawable(packageManager.getApplicationIcon(applicationInfo))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(10) })
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "Mobile Gaming Streamer"
            setTextColor(clayPalette.text.toArgb())
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        destinationLabel = TextView(this).apply {
            text = FloatingMetrics.UNAVAILABLE
            setTextColor(clayPalette.muted.toArgb())
            textSize = 10f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        titles.addView(destinationLabel)
        header.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(clayOverlayButton("—", 14f).apply {
            contentDescription = "Minimize floating controls"
            setOnClickListener { collapseCard() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(clayOverlayButton("×", 14f).apply {
            contentDescription = "Hide floating controls"
            setOnClickListener { dismissBubbleByDrag() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        content.addView(header)

        // Status: the state word and the service's own message.
        val status = TextView(this).apply {
            text = "○ IDLE"
            setTextColor(clayPalette.muted.toArgb())
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(4), 0, dp(5))
        }
        statusLabel = status
        // Fresh Views in the rebuilt panel: clear the render guards so the
        // first paint is not suppressed.
        lastStatusLabelText = null
        lastStatusLabelColor = null
        content.addView(status)

        // P0-C honest capture-interruption card: Android's onStop() provides no
        // reason code, so state the exact boundary, the retained session and
        // the one-tap reconnect action right on the gaming HUD.
        val interruptionCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(clayPalette.warningSoft.toArgb())
                cornerRadius = dp(16).toFloat()
            }
            visibility = View.GONE
            addView(TextView(this@FloatingControlService).apply {
                text = "⚠ SCREEN CAPTURE ENDED"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(clayPalette.warningDeep.toArgb())
            })
            val explanation = TextView(this@FloatingControlService).apply {
                textSize = 11f
                setTextColor(clayPalette.text.toArgb())
                setPadding(0, dp(4), 0, dp(6))
            }
            captureInterruptionText = explanation
            addView(explanation)
            addView(clayOverlayButton("RECONNECT CAPTURE", 11f).apply {
                contentDescription = "Reconnect Android screen capture for this live broadcast"
                setOnClickListener {
                    val launch = Intent(this@FloatingControlService, com.jubersaleem.mobilegamingstreamer.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(EXTRA_OPEN_PAGE, "STREAM")
                        .putExtra(EXTRA_AUTO_RECONNECT_CAPTURE, true)
                    startActivity(launch)
                }
            }, LinearLayout.LayoutParams(-1, dp(44)))
        }
        captureInterruptionCard = interruptionCard
        content.addView(interruptionCard)

        // Separate STREAM / ASI / CHAT / AUDIO / SETUP surfaces,
        // with a persisted merged layout for users who prefer one scroll card.
        mergedPanel = bubblePrefs.getBoolean("floating_merged_panel", false)
        tabContainers.clear()
        tabButtons.clear()
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("STREAM", "ASI", "CHAT", "AUDIO", "SETUP").forEach { name ->
            val button = clayOverlayButton(name, 10f).apply {
                setOnClickListener { activeTab = name; applyPanelLayout() }
            }
            tabButtons[name] = button
            tabs.addView(button, LinearLayout.LayoutParams(dp(76), dp(48)))
        }
        content.addView(HorizontalScrollView(this@FloatingControlService).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabs)
        })
        content.addView(clayOverlayButton("", 10f).apply {
            fun refreshLabel() { text = if (mergedPanel) "LAYOUT: MERGED · tap for separate tabs" else "⋯  Layout options · separate tabs" }
            refreshLabel()
            setOnClickListener {
                mergedPanel = !mergedPanel
                bubblePrefs.edit().putBoolean("floating_merged_panel", mergedPanel).apply()
                refreshLabel()
                applyPanelLayout()
            }
        })
        val streamSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val setupSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val asiSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val chatContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tabContainers["STREAM"] = streamSection
        tabContainers["ASI"] = asiSection
        tabContainers["CHAT"] = chatContainer
        val audioSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tabContainers["AUDIO"] = audioSection
        tabContainers["SETUP"] = setupSection
        content.addView(streamSection)
        content.addView(asiSection)
        content.addView(chatContainer)
        content.addView(audioSection)
        content.addView(setupSection)

        asiSection.addView(sectionLabel("ADAPTIVE STREAMING INTELLIGENCE"))
        asiDetails = TextView(this).apply {
            textSize = 12f
            setTextColor(clayPalette.text.toArgb())
            setPadding(dp(8), dp(8), dp(8), dp(8))
            text = "ASI observations unavailable"
        }.also { asiSection.addView(it) }
        asiAutoButton = clayOverlayButton("Automatic bitrate unavailable", 11f).apply {
            contentDescription = "Toggle automatic bitrate for the displayed streaming session"
            setOnClickListener {
                val session = displayedAsiSession ?: return@setOnClickListener
                val view = floatingAsi()
                if (!view.canToggle || view.sessionId != session || view.autoEnabled == null) return@setOnClickListener
                RtmpBroadcastService.requestAutoBitrateForSession(this@FloatingControlService, !view.autoEnabled, session)
                isEnabled = false
                text = "Automatic bitrate change requested"
            }
        }.also { asiSection.addView(it, LinearLayout.LayoutParams(-1, dp(48))) }
        asiSection.addView(clayOverlayButton("OPEN ASI CONTROL CENTER", 11f).apply {
            setOnClickListener { openAppPage(com.jubersaleem.mobilegamingstreamer.SettingsRoutes.ASI_CONTROL) }
        }, LinearLayout.LayoutParams(-1, dp(48)))
        renderAsi()

        val overview = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0,dp(8),0,dp(8)) }
        val vitals = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val resolutionRow = LinearLayout(this)
        metricResolution = addMetricTile(resolutionRow, "PREPARED").apply { contentDescription = "RESOLUTION" }
        metricFps = addMetricTile(resolutionRow, "CODEC FPS").apply { contentDescription = "FPS" }
        vitals.addView(resolutionRow)
        val bitrateInfo = LinearLayout(this)
        metricBitrate = addMetricTile(bitrateInfo, "BITRATE")
        vitals.addView(bitrateInfo)
        connectionLabel = TextView(this).apply { text="—";textSize=11f;setTextColor(clayPalette.muted.toArgb());setPadding(dp(5),dp(6),dp(4),dp(6)) }
        vitals.addView(connectionLabel)
        overview.addView(vitals,LinearLayout.LayoutParams(0,-2,0.4f))
        val destinations=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(10),dp(6),dp(10),dp(6)) }
        destinations.addView(sectionLabel("DESTINATIONS / OUTPUTS"))
        orientationLabel = TextView(this).apply {
            textSize = 10f
            setTextColor(clayPalette.muted.toArgb())
            setPadding(dp(2), dp(2), dp(2), dp(4))
            visibility = View.GONE
        }.also { destinations.addView(it) }
        destinationLabel?.let { label -> (label.parent as? android.view.ViewGroup)?.removeView(label);label.maxLines=8;label.textSize=12f;label.visibility=View.GONE;destinations.addView(label) }
        outputRows=ArcDestinationListView(this).also { destinations.addView(it);it.applyTheme(clayPalette);it.render(outputsCodec, outputsLine) }
        metricTitle = TextView(this).apply {contentDescription="TITLE";textSize=12f;setTextColor(clayPalette.text.toArgb());maxLines=2}
        destinations.addView(metricTitle)
        destinations.addView(clayOverlayButton("RECHECK YOUTUBE LIVE",11f).apply {
            contentDescription = "Retry YouTube LIVE verification once; does not restart encoders"
            setOnClickListener { RtmpBroadcastService.requestYouTubeRecheck(this@FloatingControlService) }
        })
        destinations.addView(clayOverlayButton("＋  Manage destinations",11f).apply {setOnClickListener{openAppPage("STREAM")}})
        overview.addView(destinations,LinearLayout.LayoutParams(0,-2,0.6f))
        streamSection.addView(overview)
        val statsRow=LinearLayout(this)
        metricWatching = addMetricTile(statsRow,"WATCHING")
        metricViews = addMetricTile(statsRow,"VIEWS")
        metricMessages = addMetricTile(statsRow,"MESSAGES")
        metricDuration = addMetricTile(statsRow,"DURATION")
        streamSection.addView(statsRow)

        // Video bitrate requests (real requests to the encoder, not indicators).
        setupSection.addView(sectionLabel("VIDEO BITRATE REQUEST"))
        val bitrateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(4000, 6000, 8000, 12000, 16000, 18000).forEach { kbps ->
            val button = clayOverlayButton("${kbps / 1000}M", 10f).apply {
                contentDescription = "Request ${kbps} kilobits per second video"
                setPadding(dp(1), 0, dp(1), 0)
                setOnClickListener {
                    val attempt = displayedAttempt
                    if ((broadcastActive || broadcastStarting) && !attempt.isNullOrBlank()) {
                        RtmpBroadcastService.requestBitrateForAttempt(this@FloatingControlService, kbps * 1000, attempt)
                        status.text = "Requested ${kbps} kbps video; awaiting service"
                    } else status.text = "Session unavailable; open the app"
                }
            }
            bitrateRow.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        setupSection.addView(bitrateRow)

        // Controls: three pill switches, each with its real ON/OFF state.
        audioSection.addView(sectionLabel("AUDIO ROUTING"))
        floatingAudioPanel = FloatingAudioPanel(this, clayPalette.text.toArgb(), clayPalette.muted.toArgb())
        val speakerSw = pillSwitch().apply {
            contentDescription = "Local speaker"
            onCheckedChange = { _ -> toggleSpeakerMute() }
        }
        speakerSwitch = speakerSw
        audioSection.addView(toggleRow("Local speaker", "Mutes this device only. Stream audio is unaffected.", speakerSw))
        val streamSw = pillSwitch().apply {
            contentDescription = "Stream audio"
            onCheckedChange = { on ->
                val attempt = displayedAttempt
                if ((broadcastActive || broadcastStarting) && !attempt.isNullOrBlank())
                    RtmpBroadcastService.requestStreamAudioMutedForAttempt(this@FloatingControlService, !on, attempt)
                // Do not show a requested mute as applied until the service reports it.
                renderStreamAudioState()
            }
        }
        streamAudioSwitch = streamSw
        audioSection.addView(toggleRow("Stream audio", "Game and microphone in the stream.", streamSw))
        // N6 independent mic mute (mic leg only; game keeps flowing).
        val micSw = pillSwitch().apply {
            contentDescription = "Microphone"
            onCheckedChange = { on ->
                val attempt = displayedAttempt
                if ((broadcastActive || broadcastStarting) && !attempt.isNullOrBlank())
                    RtmpBroadcastService.requestMicMutedForAttempt(this@FloatingControlService, !on, attempt)
                renderMicState()
            }
        }
        micSwitch = micSw
        audioSection.addView(toggleRow("Microphone", "Mutes only the mic. Game audio keeps flowing.", micSw))
        audioSection.addView(floatingAudioPanel)

        // Actions: Chat reveals the chat section below; Settings opens the app's
        // Settings page. Both are real navigation, not decoration.
        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(clayOverlayButton("REFRESH STATS", 11f).apply {
            contentDescription = "Refresh YouTube statistics now"
            setOnClickListener {
                text = "REFRESHING…"
                isEnabled = false
                RtmpBroadcastService.requestManualStatsPoll(this@FloatingControlService)
                handler.postDelayed({
                    text = "REFRESH STATS"
                    isEnabled = true
                    renderFooter()
                }, 1_500L)
            }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(4) })
        actionRow.addView(clayOverlayButton("CHAT", 11f).apply {
            contentDescription = "Show live chat"
            setOnClickListener { revealChatSection() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { rightMargin = dp(4) })
        actionRow.addView(clayOverlayButton("SETTINGS", 11f).apply {
            contentDescription = "Open Settings in the app"
            setOnClickListener { openAppPage(PAGE_SETTINGS) }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(4) })
        setupSection.addView(actionRow)

        // Stop: two taps while live or starting (see StopConfirmation).
        val stop = clayOverlayButton("", 12f).apply {
            setTextColor(clayPalette.onPrimary.toArgb())
            setOnClickListener {
                if (broadcastActive || broadcastStarting) {
                    val attempt = displayedAttempt
                    if (attempt.isNullOrBlank()) {
                        Toast.makeText(this@FloatingControlService, "Session identity unavailable. Open the app to stop safely.", Toast.LENGTH_LONG).show()
                        openAppPage(null)
                        return@setOnClickListener
                    }
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (!stopConfirm.onTap(now, attempt)) {
                        // First tap: arm, show the confirm label, and clear it when the window closes.
                        renderBroadcastState()
                        handler.postDelayed({ renderBroadcastState() }, StopConfirmation.WINDOW_MS + 50L)
                        return@setOnClickListener
                    }
                }
                when {
                    broadcastActive -> {
                        isEnabled = false
                        stopRequested = true
                        handler.removeCallbacks(stopCompletionTimeout)
                        handler.postDelayed(stopCompletionTimeout, STOP_COMPLETION_TIMEOUT_MS)
                        text = "STOPPING…"
                        val attempt = displayedAttempt
                        if (attempt != null) RtmpBroadcastService.requestStopForAttempt(this@FloatingControlService, attempt)
                        else RtmpBroadcastService.requestStop(this@FloatingControlService)
                    }
                    broadcastStarting -> {
                        isEnabled = false
                        stopRequested = true
                        handler.removeCallbacks(stopCompletionTimeout)
                        handler.postDelayed(stopCompletionTimeout, STOP_COMPLETION_TIMEOUT_MS)
                        text = "CANCELLING…"
                        val attempt = displayedAttempt
                        if (attempt != null) RtmpBroadcastService.requestStopForAttempt(this@FloatingControlService, attempt)
                        else RtmpBroadcastService.requestStop(this@FloatingControlService)
                    }
                    else -> openAppPage(null)
                }
            }
        }
        stopButton = stop
        streamSection.addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })

        // L4b native chat (account linking + live messages + send), below the controls.
        val controller = OverlayChatController(this, ChatManagerHolder.get(this), clayPalette)
        chatController = controller
        val chatSection = controller.buildSection()
        chatSectionView = chatSection
        // Breathing room between the Stop control and the chat element.
        chatContainer.addView(chatSection, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        val footer = TextView(this).apply {
            setTextColor(clayPalette.disabled.toArgb())
            textSize = 9f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        footerLabel = footer
        lastFooterText = null
        setupSection.addView(footer)
        applyPanelLayout()

        // The chat section makes the panel taller than one screen on
        // small devices — scroll instead of clipping controls away.
        val root = ScrollView(this).apply {
            background = panelSurfaceBackground()
            elevation = 0f
            clipToOutline = true
            addView(content)
        }

        val lp = WindowManager.LayoutParams(minOf(dp(560), screenWidthPx() - dp(16)), minOf(dp(420), screenHeightPx() - dp(32)), type, panelWindowFlags(flags), PixelFormat.TRANSLUCENT).apply {
            // TOP|START, matching the bubble: stored x/y are left/top
            // offsets, so the drag clamp means what it says.
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = minOf(dp(100), (screenHeightPx() - height).coerceAtLeast(0))
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        panelParams = lp
        panel = root
        root.visibility = View.GONE
        if (!attachOverlay(root, lp)) return
        attachWindowDrag(header, root, lp, lp.width, lp.height)
    }

    /** A small section label inside the card (not a card of its own). */
    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(clayPalette.muted.toArgb())
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(2), dp(6), 0, dp(4))
    }

    /** One metric cell: caption above the value. Returns the value view. */
    private fun addMetricTile(row: LinearLayout, caption: String): TextView {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background = themedOverlaySurface()
        }
        cell.addView(TextView(this).apply {
            text = caption
            setTextColor(clayPalette.muted.toArgb())
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        val value = TextView(this).apply {
            text = FloatingMetrics.UNAVAILABLE
            setTextColor(clayPalette.text.toArgb())
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        cell.addView(value)
        row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(dp(2), dp(2), dp(2), dp(2))
        })
        return value
    }

    /**
     * Collapse from the card. While a broadcast is live or starting, the card
     * folds back to the pill it came from. Otherwise it folds to the bubble. The
     * compact pill is only used when it exists, so collapse never shows nothing.
     */
    private fun collapseCard() {
        when (collapseTarget(broadcastActive || broadcastStarting, compact != null)) {
            CollapseTarget.PILL -> showCompact()
            CollapseTarget.BUBBLE -> {
                panel?.visibility = View.GONE
                applyPanelLayout()
                bubble?.visibility = View.VISIBLE
                scheduleDim()
            }
        }
    }

    /** Only the visible chat panel needs window focus for its EditText/IME.
     * A hidden panel must not retain focus while the game or system UI is active. */
    private fun panelWindowFlags(base: Int): Int =
        if (activeTab == "CHAT" && panel?.visibility == View.VISIBLE) {
            (base and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            base or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        }

    private fun applyPanelLayout() {
        panelParams?.let { params ->
            val nextFlags = panelWindowFlags(params.flags)
            if (params.flags != nextFlags) {
                params.flags = nextFlags
                panel?.let { updateOverlay(it, params) }
            }
        }
        if (mergedPanel || activeTab == "AUDIO") floatingAudioPanel?.refresh()
        tabContainers.forEach { (name, view) ->
            view.visibility = if (mergedPanel || name == activeTab) View.VISIBLE else View.GONE
        }
        tabButtons.forEach { (name, button) ->
            button.alpha = 1f
            button.background = themedOverlaySurface(active = name == activeTab)
            button.setTextColor(if(name == activeTab) clayPalette.text.toArgb() else clayPalette.muted.toArgb())
        }
    }

    private fun fitPanelToDisplay() {
        val root = panel ?: return
        val lp = panelParams ?: return
        lp.width = minOf(dp(560), (screenWidthPx() - dp(16)).coerceAtLeast(dp(48)))
        lp.height = minOf(dp(420), (screenHeightPx() - dp(32)).coerceAtLeast(dp(48)))
        val position = OverlayPosition(lp.x, lp.y).clamp(screenWidthPx(), screenHeightPx(), lp.width, lp.height)
        lp.x = position.left
        lp.y = position.top
        try { updateOverlay(root, lp) } catch (_: Exception) { }
    }

    private fun revealChatSection() {
        activeTab = "CHAT"
        applyPanelLayout()
        val scroll = panel as? ScrollView ?: return
        val section = chatSectionView ?: return
        scroll.smoothScrollTo(0, section.top)
    }

    /**
     * Opens the app, optionally on one of its pages. The app reads [EXTRA_OPEN_PAGE]
     * and ignores unknown values.
     */
    private fun openAppPage(page: String?) {
        val launch = Intent(this, com.jubersaleem.mobilegamingstreamer.MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (page != null) launch.putExtra(EXTRA_OPEN_PAGE, page)
        startActivity(launch)
    }


    /**
     * N5 compact dashboard: status + outputs + bitrate triple + stop
     * + expand, in the same WindowManager popup architecture as the
     * full panel (same service, window policy and styling —
     * just a second visibility-toggled view, never a replacement).
     */
    /**
     * Part D: the SINGLE-ROW live dashboard.
     *
     * One horizontal pill with exactly seven elements, in order: app icon,
     * status, WATCHING, VIEWS, MSGS, TIME, expand. The order and the values
     * come from [FloatingPillLayout]. It is a real WindowManager overlay
     * (same surface and permission path as before), so it floats over BGMI
     * while the main activity is not visible.
     *
     * The elements are all direct children of ONE horizontal container, so
     * nothing can stack into a second line and nothing is hidden to fit.
     * Unavailable values read "—".
     */
    private fun createCompact(type: Int, flags: Int) {
        if (compact != null || !windows.allowed()) return
        dashWindowType = type
        dashWindowFlags = flags
        val density = resources.displayMetrics.density
        val screenW = screenWidthPx()
        val screenH = screenHeightPx()
        val isDark = dashboardIsDark()
        val colors = DashboardColors.forOverlay(clayPalette, OverlayTheme.material(bubblePrefs))
        val available = OverlayBarFit.availablePx(screenW, density)
        // The pill is the compact widget at every screen width. Its row is
        // fitted to the screen by LiveDashboardView, not by a larger metric set.
        val metrics = LiveDashboardMetrics.forDensity(density, expanded = false, colors = colors)
        val view = buildDashboard(metrics)
        prime(view)
        val root = view.root.apply { background = themedOverlaySurface() }
        // Content-sized: the window is the measured row, capped at the screen.
        val width = CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)
        val height = metrics.heightPx
        val lp = WindowManager.LayoutParams(
            width,
            height,
            type,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            // TOP|START, not CENTER_HORIZONTAL. Under centre gravity x is an
            // offset from the centre, so drag, clamp and persistence would not
            // share one origin. A left/top frame keeps them consistent.
            gravity = Gravity.TOP or Gravity.START
            x = ((screenW - width) / 2).coerceAtLeast(0)
            y = dp(120)
        }
        // A restored position can be impossible after rotation, so it is
        // clamped onto the current display rather than trusted blindly.
        val restoredCompact = OverlayPosition.restore(
            savedLeft = bubblePrefs.getInt(KEY_DASHBOARD_LEFT, -1).takeIf { it >= 0 },
            savedTop = bubblePrefs.getInt(KEY_DASHBOARD_TOP, -1).takeIf { it >= 0 },
            screenWidth = screenW,
            screenHeight = screenH,
            width = width,
            height = height
        )
        lp.x = restoredCompact.left
        lp.y = restoredCompact.top
        compactParams = lp
        compact = root
        dashSnapshot = DashSnapshot(density, screenW, screenH, isDark)
        root.visibility = View.GONE
        if (!attachOverlay(root, lp)) return
        if (layoutPreview) logLayoutPreview(view, root, lp, metrics.expanded, screenW, screenH, density, isDark, colors, available)
        // Draggable by the whole pill. The clamp reads the live width, because
        // the pill is resized to its content after each render.
        attachWindowDrag(root, root, lp, width, height, widthOf = { compactParams?.width ?: width })
        handler.removeCallbacks(pillTicker)
        handler.post(pillTicker)
    }

    /**
     * Re-measures the pill after its content changed and resizes the window to
     * match. The pill is kept on screen, and its position is saved if it moved.
     * A no-op when the width did not change.
     */
    private fun resizeCompactToContent() {
        val view = liveDashboardView ?: return
        val lp = compactParams ?: return
        val root = compact ?: return
        val density = resources.displayMetrics.density
        val screenW = screenWidthPx()
        val screenH = screenHeightPx()
        val available = OverlayBarFit.availablePx(screenW, density)
        val width = CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)
        if (width == lp.width) return
        lp.width = width
        val clamped = OverlayPosition(lp.x, lp.y).clamp(screenW, screenH, width, lp.height)
        lp.x = clamped.left
        lp.y = clamped.top
        try { updateOverlay(root, lp) } catch (_: Exception) {}
        try {
            bubblePrefs.edit().putInt(KEY_DASHBOARD_LEFT, lp.x).putInt(KEY_DASHBOARD_TOP, lp.y).apply()
        } catch (_: Exception) {
        }
    }

    /** Refreshes the pill once a second, so the duration is current. Stops when the pill is gone. */
    private val pillTicker = object : Runnable {
        override fun run() {
            if (!OverlayRefreshPolicy.shouldRefresh(compact != null, compact?.visibility == View.VISIBLE)) return
            renderDashboard()
            handler.postDelayed(this, OverlayRefreshPolicy.intervalMs(
                com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.state.value.constrained ||
                    com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.optionalWorkOff))
        }
    }

    /** Make [view] the bar the service renders, and render it now. */
    private fun prime(view: LiveDashboardView) {
        liveDashboardView = view
        renderDashboard()
    }

    /** The compact pill view with the metrics it was built with. */
    private fun buildDashboard(metrics: LiveDashboardMetrics): LiveDashboardView =
        LiveDashboardView(
            context = this,
            metrics = metrics,
            // The icon and the expand control open the card. Stop is only in
            // the card, behind the two-tap confirmation.
            onExpand = { showPanel() },
            // Body tap folds back to the bubble, as before.
            onFold = {
                dashUserHidden = true
                showBubble()
            }
        )

    /** Light or Dark, from the app's own theme choice (System follows the OS). */
    private fun dashboardIsDark(): Boolean {
        layoutPreviewDark?.let { return it }
        val mode = ThemePrefs.decode(bubblePrefs.getString(ThemePrefs.KEY_THEME_MODE, null))
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return ThemePrefs.isDark(mode, systemDark)
    }

    /** Runtime gate: true only for debuggable (debug) builds. */
    private fun isDebuggableBuild(): Boolean =
        (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

    /** Public icon/metrics are screenshot-visible, including during a real broadcast.
     * Entire-display MediaProjection may capture the compact dashboard and expanded
     * panel too, including chat and titles. Never put credentials in either window.
     */
    private fun dashboardWindowFlags(): Int =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

    private fun handleLayoutPreview(intent: Intent) {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        layoutPreview = true
        layoutPreviewDark = when (intent.getStringExtra(EXTRA_PREVIEW_THEME)) {
            "dark" -> true
            "light" -> false
            else -> null
        }
        layoutSample = FloatingStatus.values().firstOrNull {
            it.name.equals(intent.getStringExtra(EXTRA_PREVIEW_STATE), ignoreCase = true)
        }
        // Rebuild in place when the bar exists; otherwise create it once.
        if (compact != null) rebuildDashboard() else createCompact(overlayWindowType(), dashboardWindowFlags())
        if (intent.getBooleanExtra(EXTRA_PREVIEW_HIDE, false)) compact?.visibility = View.GONE else showCompact()
    }

    /** Back to the real bar: rebuild with public metrics window flags. */
    private fun leaveLayoutPreview() {
        layoutPreview = false
        layoutPreviewDark = null
        layoutSample = null
        if (compact != null) rebuildDashboard()
    }

    /** Remove and re-create the bar with the current flags and theme. */
    private fun rebuildDashboard() {
        val current = compact
        if (current != null) {
            try { detachOverlay(current) } catch (_: Exception) { }
        }
        compact = null
        compactParams = null
        liveDashboardView = null
        dashSnapshot = null
        val type = if (dashWindowType != 0) dashWindowType else overlayWindowType()
        val wasVisible = current?.visibility == View.VISIBLE
        createCompact(type, dashboardWindowFlags())
        compact?.visibility = if (wasVisible || layoutPreview) View.VISIBLE else View.GONE
    }

    private fun logLayoutPreview(
        view: LiveDashboardView,
        root: View,
        lp: WindowManager.LayoutParams,
        expanded: Boolean,
        screenW: Int,
        screenH: Int,
        density: Float,
        dark: Boolean,
        colors: DashboardColors,
        maxPx: Int
    ) {
        Log.i(
            BAR_LOG_TAG,
            "measure expanded=$expanded dark=$dark density=$density screen=${screenW}x$screenH " +
                "window=${lp.width}x${lp.height} x=${lp.x} y=${lp.y} surface=${Integer.toHexString(colors.surface)}"
        )
        root.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                Log.i(BAR_LOG_TAG, "layout ${view.layoutReport(maxPx)}")
            }
        })
    }

    /**
     * Rebuild the bar when the display or the theme changed since it was
     * measured (rotation, density, window size, Light/Dark). The saved
     * position is restored and clamped; visibility is kept.
     */
    private fun refreshDashboardForDisplay() {
        val current = compact ?: return
        val density = resources.displayMetrics.density
        val snapshot = DashSnapshot(density, screenWidthPx(), screenHeightPx(), dashboardIsDark())
        if (snapshot == dashSnapshot) return
        val wasVisible = current.visibility == View.VISIBLE
        try { detachOverlay(current) } catch (_: Exception) { }
        compact = null
        compactParams = null
        liveDashboardView = null
        createCompact(dashWindowType, dashWindowFlags)
        compact?.visibility = if (wasVisible) View.VISIBLE else View.GONE
    }

    private fun floatingAsi(): FloatingAsiModel.View = FloatingAsiModel.render(
        com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.asiControl.value,
        android.os.SystemClock.elapsedRealtime(), broadcastActive || broadcastStarting,
        com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.autoBitrate.value,
        com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.currentSessionId())

    /** Last rendered ASI state, by value. Updates are skipped while it is
     * identical — the formatter still runs (cheap, pure), only the view
     * assignments and button state churn are avoided. */
    private var lastAsiValue: FloatingAsiModel.View? = null
    private var lastStatusLabelText: String? = null
    private var lastStatusLabelColor: Int? = null
    private var lastFooterText: String? = null

    private fun renderAsi() {
        val value = floatingAsi()
        displayedAsiSession = value.sessionId
        if (value == lastAsiValue) return
        lastAsiValue = value
        asiDetails?.text = value.detail
        asiAutoButton?.apply {
            isEnabled = value.canToggle
            text = when {
                !value.canToggle -> "Automatic bitrate unavailable in this session"
                value.autoEnabled == true -> "DISABLE AUTOMATIC BITRATE"
                else -> "ENABLE AUTOMATIC BITRATE"
            }
        }
    }

    /** Push the current service truth into the dashboard. */
    private fun renderDashboard() {
        val view = liveDashboardView ?: return
        if (layoutPreview) {
            // Layout preview: no broadcast exists, so nothing is claimed. A
            // labelled measurement sample is used only when one was asked for.
            val now = System.currentTimeMillis()
            val sample = layoutSample
            view.render(
                if (sample == null) LiveDashboardState.layoutPreview()
                else LiveDashboardState.measurementSample(sample, now),
                now
            )
            resizeCompactToContent()
            return
        }
        view.render(
            LiveDashboardState(
                streaming = broadcastActive || broadcastStarting,
                floatingStatus = floatingStatusFor(
                    classifyBroadcastStatus(broadcastMessage, broadcastActive, broadcastStarting),
                    broadcastActive, broadcastMessage, stopRequested, capturePhase
                ).gatedByLifecycle(directPhase, directLiveConfirmed)
                    // P0: activity-side Direct phases (prepare/auth/
                    // provision/consent, and failures there) must be
                    // visible on the overlay — never a bare IDLE chip
                    // through a startup, and never IDLE after a failed
                    // GO LIVE.
                    .withDirectPhase(directPhase),
                // Authoritative only: the service sets this from
                // YouTube's own lifeCycleStatus == "live" (or the custom
                // destination's real socket state). Never inferred from
                // "the foreground service exists".
                live = directLiveConfirmed,
                destinations = outputsLine.ifBlank { defaultDestinationLabel() },
                title = currentStreamTitle(),
                channel = currentChannelLabel(),
                startedAtMs = sessionWallStart,
                messages = currentMessageCount(),
                // Viewer and view counts are only real while the broadcast is active.
                // The stats prefs can hold the last session's numbers.
                watching = if (broadcastActive && statsConcurrent >= 0) statsConcurrent else null,
                likes = if (broadcastActive && statsLikes >= 0) statsLikes else null,
                views = if (broadcastActive && statsTotal >= 0) statsTotal else null,
                // Only a live broadcast has a live start. A stale confirmation
                // from a previous session must not keep TIME running.
                liveSinceMs = liveSinceFor(broadcastActive, directLiveConfirmed, liveStartMs),
                game = currentGameLabel(),
                resolution = currentResolutionLabel(),
                fps = if (broadcastActive || broadcastStarting) freshCodecFps() else 0,
                asiSummary = floatingAsi().compact
            ),
            nowMs = System.currentTimeMillis()
        )
        resizeCompactToContent()
    }

    /**
     * The confirmed live start for TIME, or null. Only an active broadcast whose
     * lifecycle is confirmed has one. Pure rule, so the same rule feeds the pill
     * and the card.
     */
    private fun liveSinceFor(active: Boolean, confirmed: Boolean, startMs: Long): Long? =
        if (active && confirmed && startMs > 0L) startMs else null

    /** Game identity from the saved broadcast metadata; blank = unknown. */
    private fun currentGameLabel(): String {
        if (!broadcastActive && !broadcastStarting) return ""
        return try {
            val raw = getSharedPreferences("mgs_preferences", MODE_PRIVATE)
                .getString(com.jubersaleem.mobilegamingstreamer.BroadcastMetadataCodec.PREFS_KEY, null)
            com.jubersaleem.mobilegamingstreamer.BroadcastMetadataCodec.decode(raw).first.gameName
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Resolution rung the encoder was actually prepared with, persisted by
     * the capture service. Blank unless a broadcast is active or starting,
     * so an idle overlay never shows a stale or default value.
     */
    private fun currentResolutionLabel(): String {
        if (!broadcastActive && !broadcastStarting) return ""
        return prefsResolution
    }

    /** Destination line for the pill (name + resolved profile). */
    private fun defaultDestinationLabel(): String = outputsLine

    /** Stream title: the Direct title when known, else the app name. */
    private fun currentStreamTitle(): String = streamTitle.ifBlank { "Mobile Gaming Streamer" }

    /** Channel identity from the chat notes, never fabricated. */
    private fun currentChannelLabel(): String {
        val notes = com.jubersaleem.mobilegamingstreamer.chat.ChatBus.current.notes
        return notes["YOUTUBE:channel_title"]?.takeIf { it.isNotBlank() } ?: ""
    }

    /**
     * Messages genuinely received this session.
     *
     * Reads the PROVIDER COUNTER, not the message list: the list is a
     * ring capped at 100 per provider, so its size would freeze and
     * understate a long stream.
     */
    private fun currentMessageCount(): Long? {
        if (!broadcastActive && !broadcastStarting) return null
        val chat = com.jubersaleem.mobilegamingstreamer.chat.ChatBus.current
        val connected = chat.providers.values.any {
            it.state == com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.LIVE
        }
        val received = if (chat.receivedCounts.isEmpty()) null else chat.totalReceived()
        return FloatingMetrics.sessionMessages(connected, received)
    }

    /** Layer-2 cards ask before showing (the open panel already holds the log). */
    fun isPanelVisible(): Boolean = panel?.visibility == View.VISIBLE

    /** The overlay is hidden by the user (bubble stays; chat and cards stay quiet). */
    fun isUserHidden(): Boolean = dashUserHidden

    /** Layer-2 card tap: raise the full Stream Controls panel. */
    fun openPanelFromCards() {
        try {
            showPanel()
        } catch (_: Exception) {
        }
    }

    /** Show exactly one surface (bubble / compact / full panel). */
    private fun showBubble() {
        handler.removeCallbacks(dimRunnable)
        compact?.visibility = View.GONE
        panel?.visibility = View.GONE
        applyPanelLayout()
        bubble?.visibility = View.VISIBLE
        bubble?.alpha = 1f
        // The user dismissed the overlay entirely: no chat, no ticks, no rebuilds.
        chatController?.stop()
        chatCards?.stop()
        scheduleDim()
    }

    private fun showCompact() {
        handler.removeCallbacks(dimRunnable)
        panel?.visibility = View.GONE
        applyPanelLayout()
        bubble?.visibility = View.GONE
        // Picks up a Light/Dark change made since the bar was built.
        refreshDashboardForDisplay()
        renderDashboard()
        compact?.visibility = View.VISIBLE
        // The chat panel lives in the panel; hidden panel = stopped chat tick.
        chatController?.stop()
        chatCards?.start()
        handler.removeCallbacks(pillTicker)
        if (compact != null) handler.post(pillTicker)
    }

    /** Bounded popup motion; no full-screen scrim or touch-consuming backdrop. */
    private fun showPopup(view: View) {
        view.animate().cancel()
        view.visibility = View.VISIBLE
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            view.alpha = 1f; view.scaleX = 1f; view.scaleY = 1f; view.translationY = 0f
            return
        }
        view.pivotX = 0f
        view.pivotY = 0f
        view.alpha = 0f
        view.translationY = 24f * resources.displayMetrics.density
        view.scaleX = 0.95f
        view.scaleY = 0.95f
        view.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(240L)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    private fun showPanel() {
        fitPanelToDisplay()
        handler.removeCallbacks(dimRunnable)
        compact?.visibility = View.GONE
        bubble?.visibility = View.GONE
        refreshBroadcastState()
        renderCaptureInterruption()
        renderOrientationLine()
        renderSpeakerState()
        renderSession()
        renderFooter()
        panel?.let { showPopup(it) }
        applyPanelLayout()
        chatController?.start()
        chatCards?.start()
        handler.removeCallbacks(sessionTicker)
        handler.post(sessionTicker)
    }

    private fun createDismissTarget(type: Int) {
        if (dismissTarget != null || !windows.allowed()) return
        val target = TextView(this).apply {
            text = "DROP TO CLOSE"
            gravity = Gravity.CENTER
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(clayPalette.onPrimary.toArgb())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(clayPalette.danger.toArgb())
                setStroke(dp(2), clayPalette.highlight.toArgb())
            }
            alpha = 0.82f
        }
        val params = WindowManager.LayoutParams(dp(88), dp(88), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(34) }
        dismissTarget = target
        if (!attachOverlay(target, params)) return
        target.visibility = View.GONE
    }

    private fun showDismissTarget() { dismissTarget?.visibility = View.VISIBLE }
    private fun hideDismissTarget() { dismissTarget?.visibility = View.GONE; dismissingBubble = false }

    private fun dismissBubbleByDrag() {
        getSharedPreferences("mgs_preferences", MODE_PRIVATE).edit().putBoolean(KEY_BUBBLE_DISMISSED, true).apply()
        Toast.makeText(this, "Floating controls hidden. Reopen them from the app.", Toast.LENGTH_SHORT).show()
        if (broadcastActive || broadcastStarting) {
            removeOverlayViews()
        } else {
            stopSelf()
        }
    }

    private fun removeOverlayViews() {
        chatController?.stop()
        chatController = null
        chatCards?.destroy()
        chatCards = null
        handler.removeCallbacks(pillTicker)
        handler.removeCallbacks(sessionTicker)
        handler.removeCallbacks(displayRefresh)
        handler.removeCallbacks(themeRefresh)
        dismissTarget?.let { try { detachOverlay(it) } catch (_: Exception) { } }; dismissTarget = null
        panel?.let { try { detachOverlay(it) } catch (_: Exception) { } }; panel = null
        compact?.let { try { detachOverlay(it) } catch (_: Exception) { } }; compact = null
        bubble?.let { try { detachOverlay(it) } catch (_: Exception) { } }; bubble = null
        floatingAudioPanel = null
        stopButton = null; asiDetails = null; asiAutoButton = null; displayedAsiSession = null
        speakerSwitch = null; streamAudioSwitch = null; micSwitch = null
        statusLabel = null; footerLabel = null
        captureInterruptionCard = null; captureInterruptionText = null; orientationLabel = null
        captureSource = null; outputOrientations = ""
        liveDashboardView = null
        clearMetricViews()
    }

    // Removing the app task must not stop an active broadcast. The RTMP
    // foreground service remains the owner until the user explicitly ends it.
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }

    private fun refreshBroadcastState() {
        val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
        val savedActive = prefs.getBoolean(RtmpBroadcastService.KEY_ACTIVE, false)
        val heartbeat = prefs.getLong(RtmpBroadcastService.KEY_HEARTBEAT, 0L)
        val observation = com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.assess(
            savedActive, heartbeat, System.currentTimeMillis())
        val ownerCurrent = com.jubersaleem.mobilegamingstreamer.capture.StatusObservationFence.current(
            prefs.getString(RtmpBroadcastService.KEY_STATUS_OWNER, null),
            com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId)
        val sessionFresh = ownerCurrent && observation == com.jubersaleem.mobilegamingstreamer.capture.ServiceHeartbeatObservation.State.ACTIVE
        if (ownerCurrent) {
            lastAcceptedStatusOwner = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId
        }
        broadcastActive = sessionFresh
        val broadcastOwnsCapture = com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.holder() ==
            com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.BROADCAST
        if (sessionFresh && (savedActive || displayedAttempt == null) || savedActive && broadcastOwnsCapture)
            // A stale token is harmless: the service rechecks it at delivery.
            // This keeps intentional stop reachable while heartbeat is delayed.
            displayedAttempt = prefs.getString(StartupPipeline.ATTEMPT, null)?.takeIf { it.isNotBlank() }
        broadcastMessage = if (savedActive && !sessionFresh) {
            "Broadcast status unavailable; waiting for service update"
        } else if (ownerCurrent) {
            prefs.getString(RtmpBroadcastService.KEY_MESSAGE, "Broadcast setup ready") ?: "Broadcast setup ready"
        } else {
            "Broadcast setup ready"
        }
        // An observer must not rewrite service-owned state on a delayed heartbeat.
        if (!prefs.getBoolean(RtmpBroadcastService.KEY_ACTIVE, false) &&
            listOf("stopped", "disconnected").any { broadcastMessage.contains(it, ignoreCase = true) }) {
            broadcastMessage = "Broadcast setup ready"
        }
        broadcastStarting = !broadcastActive && isStartingBroadcastMessage(broadcastMessage)
        // N5/N6: last-known dashboard truth while the overlay recreates.
        outputsCodec = if (ownerCurrent) prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_CODEC, null) else null
        outputsLine = if (ownerCurrent) {
            com.jubersaleem.mobilegamingstreamer.capture.OutputStatusCodec.displayLine(
                outputsCodec, prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_LINE, "").orEmpty()
            )
        } else ""
        // Periodic refresh must read the persisted capture truth too; otherwise
        // the interruption card and DEGRADED chip go stale after the status
        // broadcast that announced the stop.
        if (ownerCurrent) {
            capturePhase = prefs.getString(RtmpBroadcastService.KEY_CAPTURE_STATE, capturePhase) ?: capturePhase
            captureSource = prefs.getString(RtmpBroadcastService.KEY_CAPTURE_SOURCE, null)
            outputOrientations = prefs.getString(RtmpBroadcastService.KEY_OUTPUT_ORIENTATIONS, "").orEmpty()
        }
        renderCaptureInterruption()
        renderOrientationLine()
        requestedBitrate = if (ownerCurrent) prefs.getInt(RtmpBroadcastService.KEY_REQUESTED_BITRATE, 0) else 0
        appliedBitrate = if (ownerCurrent) prefs.getInt(RtmpBroadcastService.KEY_APPLIED_BITRATE, 0) else 0
        measuredBitrate = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_MEASURED_BITRATE, 0L) else 0L
        abrProof = if (ownerCurrent) prefs.getString(RtmpBroadcastService.KEY_ABR_PROOF, "").orEmpty() else ""
        if (ownerCurrent) fpsSnapshot.observe(
            com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId,
            prefs.getInt(RtmpBroadcastService.KEY_OUTPUT_FPS, 0),
            prefs.getLong(RtmpBroadcastService.KEY_OUTPUT_FPS_AT, 0L))
        else fpsSnapshot.clear()
        prefsResolution = if (ownerCurrent) prefs.getString(RtmpBroadcastService.KEY_OUTPUT_RESOLUTION, "").orEmpty() else ""
        reconnectsPrimary = if (ownerCurrent) prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_PRIMARY, 0) else 0
        reconnectsSecondary = if (ownerCurrent) prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_SECONDARY, 0) else 0
        droppedVideo = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_DROPPED_VIDEO, 0L) else 0L
        droppedAudio = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_DROPPED_AUDIO, 0L) else 0L
        secondaryDroppedVideo = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_VIDEO, 0L) else 0L
        secondaryDroppedAudio = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_AUDIO, 0L) else 0L
        statsConcurrent = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_STATS_CONCURRENT, -1L) else -1L
        statsTotal = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_STATS_TOTAL, -1L) else -1L
        statsLikes = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_STATS_LIKES, -1L) else -1L
        statsAt = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_STATS_AT, 0L) else 0L
        ytQuotaUnits = prefs.getInt(RtmpBroadcastService.KEY_YT_QUOTA_UNITS, 0)
        sessionWallStart = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_SESSION_WALL_START, 0L) else 0L
        // Recreated overlays must recover the lifecycle truth too, or a live
        // stream would show STARTING and no TIME until the next status update.
        directLiveConfirmed = ownerCurrent && prefs.getBoolean(RtmpBroadcastService.KEY_DIRECT_LIVE_CONFIRMED, false)
        liveStartMs = if (ownerCurrent) prefs.getLong(RtmpBroadcastService.KEY_LIVE_START, 0L) else 0L
        directPhase = if (ownerCurrent) {
            prefs.getString(
                RtmpBroadcastService.KEY_DIRECT_PHASE,
                com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
            ) ?: com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        } else {
            com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        }
        directPhaseDetail = if (ownerCurrent) prefs.getString(RtmpBroadcastService.KEY_DIRECT_DETAIL, "").orEmpty() else ""
        renderBroadcastState()
        renderDashboard()
        renderSession()
    }

    /** Show the honest capture-stop explanation and reconnect action only while interrupted. */
    private fun renderCaptureInterruption() {
        val phase = runCatching {
            com.jubersaleem.mobilegamingstreamer.capture.CapturePhase.valueOf(capturePhase)
        }.getOrDefault(com.jubersaleem.mobilegamingstreamer.capture.CapturePhase.NOT_STARTED)
        val interrupted = broadcastActive &&
            com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy.isInterrupted(phase)
        val card = captureInterruptionCard ?: return
        card.visibility = if (interrupted) View.VISIBLE else View.GONE
        if (interrupted) {
            captureInterruptionText?.text =
                com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy
                    .captureInterruptionExplanation(phase, captureSource)
        }
    }

    /** Per-output requested/codec-verified orientation, so mixed canvas choices are visible. */
    private fun renderOrientationLine() {
        val label = orientationLabel ?: return
        label.text = outputOrientations
        label.visibility = if (outputOrientations.isBlank()) View.GONE else View.VISIBLE
    }

    private fun renderBroadcastState() {
        val kind = classifyBroadcastStatus(broadcastMessage, broadcastActive, broadcastStarting)
        val status = floatingStatusFor(kind, broadcastActive, broadcastMessage, stopRequested, capturePhase)
            .gatedByLifecycle(directPhase, directLiveConfirmed)
            .withDirectPhase(directPhase)
        val armed = (broadcastActive || broadcastStarting) && stopConfirm.isArmed(android.os.SystemClock.elapsedRealtime(), displayedAttempt)
        // The Direct detail says why YouTube is not confirmed (e.g. sign-in
        // needed). It replaces the generic line only while that gap is shown.
        val message = if (directPhase != com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE &&
            directPhaseDetail.isNotBlank() &&
            (status == FloatingStatus.STARTING || status == FloatingStatus.ERROR)
        ) directPhaseDetail else broadcastMessage
        val statusText = when (status) {
            FloatingStatus.LIVE -> "● LIVE  •  $message"
            FloatingStatus.DEGRADED -> "⚠ DEGRADED  •  $message"
            FloatingStatus.PARTIAL -> "◐ PARTLY LIVE  •  $message"
            FloatingStatus.STOPPING -> "■ STOPPING  •  $message"
            FloatingStatus.RECONNECTING -> "↻ RECONNECTING  •  $message"
            FloatingStatus.STARTING -> "◌ CONNECTING  •  $message"
            FloatingStatus.ERROR -> "⚠ ERROR  •  $message"
            FloatingStatus.IDLE -> "○ IDLE  •  $message"
        }
        val statusColor = when (status) {
            FloatingStatus.LIVE -> clayPalette.secondary.toArgb()
            FloatingStatus.PARTIAL, FloatingStatus.DEGRADED -> clayPalette.warning.toArgb()
            FloatingStatus.ERROR -> clayPalette.danger.toArgb()
            FloatingStatus.STARTING, FloatingStatus.RECONNECTING, FloatingStatus.STOPPING -> clayPalette.warning.toArgb()
            FloatingStatus.IDLE -> clayPalette.muted.toArgb()
        }
        if (statusText != lastStatusLabelText || statusColor != lastStatusLabelColor) {
            statusLabel?.text = statusText
            statusLabel?.setTextColor(statusColor)
            lastStatusLabelText = statusText
            lastStatusLabelColor = statusColor
        }
        stopButton?.apply {
            isEnabled = status != FloatingStatus.STOPPING
            text = when {
                status == FloatingStatus.STOPPING -> "STOPPING…"
                armed -> "TAP AGAIN TO CONFIRM STOP"
                status == FloatingStatus.LIVE -> "■  STOP LIVE STREAM"
                status == FloatingStatus.PARTIAL || status == FloatingStatus.DEGRADED -> "■  STOP STREAM"
                status == FloatingStatus.STARTING || status == FloatingStatus.RECONNECTING -> "×  CANCEL STARTUP"
                status == FloatingStatus.ERROR -> "↻  RETRY / OPEN SETUP"
                else -> "↗  OPEN BROADCAST SETUP"
            }
            background = overlayButtonBackground(
                if (status == FloatingStatus.LIVE || status == FloatingStatus.PARTIAL ||
                    status == FloatingStatus.STARTING ||
                    status == FloatingStatus.RECONNECTING || status == FloatingStatus.STOPPING ||
                    status == FloatingStatus.ERROR
                ) clayPalette.danger.toArgb() else clayPalette.accent.toArgb()
            )
            setTextColor(clayPalette.onPrimary.toArgb())
        }
    }

    private fun renderSpeakerState() {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val muted = SpeakerMutePolicy.displayMuted(audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        speakerSwitch?.setChecked(FloatingToggles.speakerSwitchOn(muted))
    }

    /**
     * Local speaker mute only moves the device music stream; the outgoing
     * stream mix is controlled separately by the stream-audio button.
     */
    private fun musicVolumes(): Triple<AudioManager, Int, Int> {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return Triple(audio, audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }

    private fun adoptSpeakerMuteOwnership() {
        val prefs = getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE)
        val (_, current, max) = musicVolumes()
        speakerMuteState = SpeakerMutePolicy.onStart(
            prefs.getBoolean(KEY_SPEAKER_MUTE_OWNED, false),
            prefs.getInt(KEY_SPEAKER_PREVIOUS_VOLUME, 0),
            current,
            max
        )
        persistSpeakerMuteState()
    }

    private fun persistSpeakerMuteState() {
        getSharedPreferences(RtmpBroadcastService.STATE_PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_SPEAKER_MUTE_OWNED, speakerMuteState.owned)
            .putInt(KEY_SPEAKER_PREVIOUS_VOLUME, speakerMuteState.savedVolume)
            .apply()
    }

    private fun renderStreamAudioState() {
        streamAudioSwitch?.setChecked(FloatingToggles.streamAudioSwitchOn(streamAudioMuted))
        renderFooter()
    }

    /**
     * N6 independent mic mute: the mic leg only (game audio keeps
     * flowing). The service answers honestly when the audio mode
     * carries no mic.
     */
    private fun renderMicState() {
        micSwitch?.setChecked(FloatingToggles.microphoneSwitchOn(micMuted))
    }

    /**
     * N5/N6 full-panel session section. Every line states measured
     * truth or names its absence: drops are sender backpressure,
     * stats carry their poll time, vitals tag estimates, and
     * ingest/viewer-side health stays honestly out of reach.
     */
    /** Pushes the real session values into the card's metric cells. */
    private fun renderSession() {
        val now = System.currentTimeMillis()
        val active = broadcastActive
        val liveSince = liveSinceFor(active, directLiveConfirmed, liveStartMs)
        metricTitle?.text = FloatingMetrics.title(streamTitle)
        metricWatching?.text = FloatingMetrics.viewers(active, statsConcurrent)
        metricViews?.text = FloatingMetrics.views(active, statsTotal)
        metricMessages?.text = FloatingMetrics.chatMessages(currentMessageCount())
        metricDuration?.text = FloatingMetrics.duration(liveSince, now)
        metricResolution?.text = FloatingMetrics.resolution(active, currentResolutionLabel())
        metricFps?.text = FloatingMetrics.fps(active, freshCodecFps())
        metricBitrate?.text = FloatingMetrics.bitrate(active, measuredBitrate)
        connectionLabel?.text = "Transport  " +
            FloatingMetrics.connection(outputsLine, reconnectsPrimary, reconnectsSecondary) +
            "\nYouTube API  " + if (directPhase == com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE) {
                "Not a YouTube Direct session"
            } else {
                directPhase + " · " + directPhaseDetail +
                    if (statsAt > 0L) "\nStats read ${(now - statsAt).coerceAtLeast(0L) / 1000L}s ago" else "\nStats: no successful reading yet"
            }
        destinationLabel?.text = outputsLine.ifBlank { FloatingMetrics.UNAVAILABLE }
        outputRows?.render(outputsCodec, outputsLine)
    }

    /** Drops the card's metric references when the card is torn down. */
    private fun clearMetricViews() {
        outputRows=null
        metricTitle = null; metricWatching = null; metricViews = null; metricMessages = null
        metricDuration = null
        metricResolution = null; metricFps = null; metricBitrate = null
        connectionLabel = null; destinationLabel = null; chatSectionView = null
    }

    /**
     * One-line session footer. It only repeats facts this service actually
     * knows: the local stream-audio toggle, the mic mute, and the
     * microphone route the broadcast service published.
     */
    private fun renderFooter() {
        val audio = if (streamAudioMuted) "STREAM AUDIO OFF" else "STREAM AUDIO ON"
        val mic = if (micMuted) "MIC OFF" else "MIC ON"
        val base = "$audio • $mic • MIC ${AudioRouteLabels.micSourceLabel(micSource)}"
        // Quota-optimization task: local reservations × documented cost
        // estimates. Ambiguous attempts stay reserved; this is not a
        // Google project-usage receipt. Stale stats show their age.
        val lines = mutableListOf(base)
        if (ytQuotaUnits > 0) {
            lines.add("YouTube stats estimate: ~$ytQuotaUnits units ($ytQuotaRequests polls)")
        }
        if (ytDailyUnits > 0) {
            // Device-reported ESTIMATE across the coordinated persisted
            // day ledgers (chat + Direct control + Direct stats) —
            // explicitly labelled; never presented as a Cloud Console
            // reading.
            lines.add("Today ≈ $ytDailyUnits units (device estimate)")
        }
        if (broadcastActive && statsAt > 0L) {
            val ageSec = (System.currentTimeMillis() - statsAt) / 1000L
            lines.add("Stats updated ${ageSec}s ago" + if (ageSec > 90L) " (stale)" else "")
        }
        val text = lines.joinToString("\n")
        if (text == lastFooterText) return
        lastFooterText = text
        footerLabel?.text = text
    }

    private fun toggleSpeakerMute() {
        val (audio, current, max) = musicVolumes()
        val result = SpeakerMutePolicy.onToggle(speakerMuteState, current, max)
        result.applyVolume?.let { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) }
        speakerMuteState = result.state
        persistSpeakerMuteState()
        renderSpeakerState()
    }

    private fun togglePanel() {
        // N5: the bubble reopens the surface that fits the session —
        // the compact dashboard while live/starting (with EXPAND to
        // the full controls), the full panel while idle. Tapping the
        // bubble with anything open minimizes back to the bubble.
        val anythingOpen = panel?.visibility == View.VISIBLE || compact?.visibility == View.VISIBLE
        if (anythingOpen) {
            dashUserHidden = true
            showBubble()
            return
        }
        dashUserHidden = false
        if (broadcastActive || broadcastStarting) showCompact() else showPanel()
    }

    private fun brighten() {
        handler.removeCallbacks(dimRunnable)
        bubble?.alpha = 1f
    }

    private fun scheduleDim() {
        handler.removeCallbacks(dimRunnable)
        handler.postDelayed(dimRunnable, 3500L)
    }

    /**
     * ProGlass Clay palette for the overlay, light or dark to match the app
     * (the same choice the dashboard bar makes). Replaces the old graphite and
     * violet literals so the panel and the bar share one set of tokens.
     */
    private val clayPalette: MgsPalette
        get() = OverlayTheme.palette(bubblePrefs, dashboardIsDark())

    /**
     * Dark graphite panel that stays readable over gameplay. The fills mirror
     * the clay tokens from the design-tokens doc; text tints are the
     * lightened variants that hold contrast on the dark surface.
     */
    private fun panelSurfaceBackground(): GradientDrawable = themedOverlaySurface()
    private fun themedOverlaySurface(active: Boolean = false, destructive: Boolean = false): GradientDrawable =
        OverlayStudioDrawable(clayPalette, resources.displayMetrics.density, active, destructive)
    private fun overlayButtonBackground(color: Int): GradientDrawable = themedOverlaySurface(
        destructive = color == clayPalette.danger.toArgb(),
        active = color == clayPalette.accent.toArgb())

    /** Dark clay platform button used by the overlay controls. */
    /** An iOS-style pill switch in the current theme's clay colours. */
    private fun pillSwitch(): PillSwitchView = PillSwitchView(
        this,
        onColor = clayPalette.primary.toArgb(),
        offColor = clayPalette.inset.toArgb(),
        knobOnColor = clayPalette.onPrimary.toArgb(),
        knobOffColor = clayPalette.text.toArgb(),
        rimColor = clayPalette.disabled.toArgb(),
        widthPx = dp(52),
        heightPx = dp(30)
    )

    /** A label with a one-line description on the left and a switch on the right. */
    private fun toggleRow(title: String, detail: String, sw: PillSwitchView): LinearLayout {
        val stateText = TextView(this).apply {
            setTextColor(clayPalette.text.toArgb())
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            minWidth = dp(30)
            gravity = Gravity.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        sw.stateLabel = stateText
        stateText.text = FloatingToggles.onOffLabel(sw.isOn)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(2), dp(4), 0, dp(4))
            // The whole row is the touch target; the switch still reports its own state.
            isClickable = true
            setOnClickListener { sw.performClick() }
        }
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@FloatingControlService).apply {
                text = title
                setTextColor(clayPalette.text.toArgb())
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@FloatingControlService).apply {
                text = detail
                setTextColor(clayPalette.muted.toArgb())
                textSize = 10f
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(stateText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        row.addView(sw, LinearLayout.LayoutParams(dp(52), dp(30)))
        return row
    }

    private fun clayOverlayButton(label: String, textSize: Float = 11f): Button =
        Button(this).apply {
            text = label
            this.textSize = textSize
            stateListAnimator = null
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setTextColor(clayPalette.text.toArgb())
            backgroundTintList = null
            background = themedOverlaySurface()
            minimumHeight = dp(48)
            setPadding(dp(8), 0, dp(8), 0)
        }

    /**
     * Never leave the device silent because the overlay went away: if this
     * service muted the music stream and still owns that mute, restore the
     * recorded volume exactly once. Hardware-button changes win over the
     * recorded value, and failures are logged, never swallowed.
     */
    private fun restoreSpeakerVolumeIfOwned() {
        try {
            val (audio, current, max) = musicVolumes()
            val result = SpeakerMutePolicy.onDestroy(speakerMuteState, current, max)
            result.applyVolume?.let {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0)
                Log.i(TAG, "Restored local music volume to $it on overlay destroy")
            }
            speakerMuteState = result.state
            persistSpeakerMuteState()
        } catch (error: Exception) {
            Log.w(TAG, "Could not restore local music volume on overlay destroy", error)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** Bounded STOPPING… state before re-enabling the button and retrying. */
        const val STOP_COMPLETION_TIMEOUT_MS = 6_000L

        /** Persisted pill position, in left/top screen pixels. */
        const val KEY_BUBBLE_LEFT = "bubble_left"
        const val KEY_BUBBLE_TOP = "bubble_top"

        /** Persisted dashboard position, same frame. */
        const val KEY_DASHBOARD_LEFT = "dashboard_left"
        const val KEY_DASHBOARD_TOP = "dashboard_top"
        const val ACTION_SHOW = "com.jubersaleem.mobilegamingstreamer.action.SHOW_FLOATING_CONTROLS"

        /** Extra on the launch intent: an app page the app should open (e.g. "SETTINGS"). */
        const val EXTRA_OPEN_PAGE = "com.jubersaleem.mobilegamingstreamer.extra.OPEN_PAGE"
        /** Floating HUD action: ask Android for fresh screen-capture consent for the live broadcast. */
        const val EXTRA_AUTO_RECONNECT_CAPTURE = "auto_reconnect_capture"
        const val PAGE_SETTINGS = "SETTINGS"

        /**
         * Debug builds only (see [isDebuggableBuild]). Shows the horizontal bar
         * as a layout preview with NO broadcast. It is never LIVE, shows no
         * stream metrics. Like the real dashboard it is screenshot-visible. The service is not
         * exported; the UI QA driver starts it with `run-as <debug package>`,
         * which runs as the app's own uid.
         */
        const val ACTION_DEBUG_LAYOUT_PREVIEW =
            "com.jubersaleem.mobilegamingstreamer.action.DEBUG_LAYOUT_PREVIEW"
        const val EXTRA_PREVIEW_THEME = "preview_theme"
        const val EXTRA_PREVIEW_HIDE = "preview_hide"
        const val EXTRA_PREVIEW_STATE = "preview_state"
        const val BAR_LOG_TAG = "OverlayBar"
        const val KEY_BUBBLE_DISMISSED = "floating_bubble_dismissed"
        const val KEY_SPEAKER_MUTE_OWNED = "speaker_mute_owned"
        const val KEY_SPEAKER_PREVIOUS_VOLUME = "speaker_previous_music_volume"
        private const val TAG = "MGS-FloatingControls"
    }

    override fun onDestroy() {
        destroying = true
        windows.close()
        getSystemService(android.app.AppOpsManager::class.java).stopWatchingMode(permissionChanged)
        bubblePrefs.unregisterOnSharedPreferenceChangeListener(themeListener)
        handler.removeCallbacks(themeRefresh)
        try { unregisterComponentCallbacks(configCallbacks) } catch (_: Exception) { }
        restoreSpeakerVolumeIfOwned()
        if (statusReceiverRegistered) {
            try { unregisterReceiver(broadcastReceiver) } catch (_: IllegalArgumentException) { }
            statusReceiverRegistered = false
        }
        handler.removeCallbacksAndMessages(null)
        chatController?.stop()
        chatController = null
        chatCards?.destroy()
        chatCards = null
        ChatManagerHolder.stopAllIfPresent()
        dismissTarget?.let { try { detachOverlay(it) } catch (_: Exception) { } }
        dismissTarget = null
        panel?.let { try { detachOverlay(it) } catch (_: Exception) { } }
        compact?.let { try { detachOverlay(it) } catch (_: Exception) { } }
        bubble?.let { try { detachOverlay(it) } catch (_: Exception) { } }
        panel = null
        compact = null
        bubble = null
        stopButton = null
        asiDetails = null; asiAutoButton = null; displayedAsiSession = null
        speakerSwitch = null
        streamAudioSwitch = null
        micSwitch = null
        statusLabel = null
        footerLabel = null
        liveDashboardView = null
        clearMetricViews()
        super.onDestroy()
    }
}

/** The display and theme a dashboard bar was measured for. */
private data class DashSnapshot(
    val density: Float,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val isDark: Boolean
)
