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
import android.view.ScaleGestureDetector
import android.view.ViewTreeObserver
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.jubersaleem.mobilegamingstreamer.R
import com.jubersaleem.mobilegamingstreamer.ThemePrefs
import com.jubersaleem.mobilegamingstreamer.AudioRouteLabels
import com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.classifyBroadcastStatus
import com.jubersaleem.mobilegamingstreamer.isStartingBroadcastMessage
import com.jubersaleem.mobilegamingstreamer.capture.SpeakerMutePolicy
import com.jubersaleem.mobilegamingstreamer.capture.SpeakerMuteState
import com.jubersaleem.mobilegamingstreamer.capture.VitalFormats
import kotlin.math.abs
import kotlin.math.min
import androidx.compose.ui.graphics.toArgb
import com.jubersaleem.mobilegamingstreamer.ClayPalette
import com.jubersaleem.mobilegamingstreamer.ClayDarkPalette
import com.jubersaleem.mobilegamingstreamer.ColorPlateRegistry
import com.jubersaleem.mobilegamingstreamer.ColorPlateSpec
import com.jubersaleem.mobilegamingstreamer.ColorPlateTheme
import com.jubersaleem.mobilegamingstreamer.MgsPalette

/** Compact recorder-style bubble. The expanded controls are shown only on user tap. */
class FloatingControlService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var bubble: ImageView? = null
    private var panel: View? = null
    private var compact: View? = null
    private var chatController: OverlayChatController? = null
    private var chatCards: OverlayChatCardsController? = null
    private var chatLog: OverlayChatLogController? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var dismissTarget: TextView? = null
    private var dismissingBubble = false
    private var panelParams: WindowManager.LayoutParams? = null
    private var compactParams: WindowManager.LayoutParams? = null
    private var dashWindowType: Int = 0
    private var dashWindowFlags: Int = 0
    private var dashSnapshot: DashSnapshot? = null
    /**
     * User zoom for the compact pill (pinch to change, persisted). 1f is the
     * design size; the window carries the scaled size and the view renders
     * at that scale from its top-left pivot, so chrome AND text zoom
     * together and touch targets grow with them.
     */
    private var dashZoom = 1f
    /** The unscaled design height of the current compact pill's metrics. */
    private var compactBaseHeightPx = 0
    /** Debug-only layout preview. Always false in a release build. */
    private var layoutPreview = false
    private var layoutPreviewDark: Boolean? = null
    /** Debug-only: a sample state to measure, or null for the plain preview. */
    private var layoutSample: FloatingStatus? = null
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            // Post so the new display metrics are settled before measuring.
            handler.post {
                refreshDashboardForDisplay()
                // Batch 4: the open panel must follow the rotation too —
                // a fixed 520dp panel was taller than a landscape screen,
                // leaving the bottom controls unreachable.
                fitPanelToScreen()
            }
        }
        override fun onLowMemory() {}
    }
    private val dimRunnable = Runnable { bubble?.alpha = 0.38f }

    /** Refreshes the card's duration once a second while the card is visible. Stops itself when hidden. */
    private val sessionTicker = object : Runnable {
        override fun run() {
            if (panel?.visibility != View.VISIBLE) return
            renderSession()
            handler.postDelayed(this, 1000L)
        }
    }
    private var statusReceiverRegistered = false
    private var stopButton: Button? = null
    private var speakerSwitch: PillSwitchView? = null
    private var statusLabel: TextView? = null
    private var footerLabel: TextView? = null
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
    // N5/N6 dashboard truth (every status publish carries these).
    private var outputsLine = ""
    private var requestedBitrate = 0
    private var appliedBitrate = 0
    private var measuredBitrate = 0L
    private var abrProof = ""
    private var micMuted = false
    private var lastFps = 0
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
    private var sessionWallStart = 0L
    /**
     * Genuine RTMP delivery proof (device ask): wall ms of the session's
     * first confirmed output, straight from the broadcast service. The
     * pill previously ran on the YouTube Direct confirmation only, so a
     * custom-RTMP session never showed LIVE and TIME never ran.
     */
    private var rtmpConfirmedAt = 0L
    /** Session YouTube quota ledger (units/requests) — honest debug counter. */
    private var ytQuotaUnits = 0
    private var ytQuotaRequests = 0
    private var ytDailyUnits = 0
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
    private var metricLikes: TextView? = null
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
    /** Device ask: the big card is three tabs — STREAM / CHAT / SETUP. */
    private var tabButtons: MutableMap<String, android.widget.Button> = mutableMapOf()
    private var tabContainers: MutableMap<String, LinearLayout> = mutableMapOf()
    private var activeTab: String = "STREAM"
    private var lastVitalsMs = 0L

    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != RtmpBroadcastService.ACTION_STATUS) return
            broadcastActive = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_ACTIVE, false)
            broadcastMessage = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_MESSAGE) ?: "Broadcast status updated"
            micSource = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_SOURCE, AudioRouteLabels.SOURCE_NONE)
            broadcastStarting = !broadcastActive && isStartingBroadcastMessage(broadcastMessage)
            if (!broadcastActive && !broadcastStarting) stopRequested = false
            outputsLine = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_OUTPUTS_LINE) ?: outputsLine
            requestedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_REQUESTED_BITRATE, 0)
            appliedBitrate = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_APPLIED_BITRATE, 0)
            measuredBitrate = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_MEASURED_BITRATE, 0L)
            abrProof = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_ABR_PROOF) ?: abrProof
            micMuted = intent.getBooleanExtra(RtmpBroadcastService.EXTRA_STATUS_MIC_MUTED, false)
            lastFps = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_FPS, 0)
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
            sessionWallStart = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_SESSION_WALL_START, 0L)
            rtmpConfirmedAt = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_RTMP_CONFIRMED_AT, 0L)
            ytQuotaUnits = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_QUOTA_UNITS, ytQuotaUnits)
            ytQuotaRequests = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_QUOTA_REQUESTS, ytQuotaRequests)
            ytDailyUnits = intent.getIntExtra(RtmpBroadcastService.EXTRA_STATUS_YT_DAILY_UNITS, ytDailyUnits)
            renderFooter()
            directLiveConfirmed = intent.getBooleanExtra(
                RtmpBroadcastService.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, false
            )
            liveStartMs = intent.getLongExtra(RtmpBroadcastService.EXTRA_STATUS_LIVE_START, 0L)
            directPhase = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_PHASE)
                ?: com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
            directPhaseDetail = intent.getStringExtra(RtmpBroadcastService.EXTRA_STATUS_DIRECT_DETAIL).orEmpty()
            renderBroadcastState()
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

    @Suppress("UnspecifiedRegisterReceiverFlag")
    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter(RtmpBroadcastService.ACTION_STATUS)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(broadcastReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(broadcastReceiver, filter)
        statusReceiverRegistered = true
        registerComponentCallbacks(configCallbacks)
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
        if (intent?.action == ACTION_SHOW || intent?.action == ACTION_ARM) {
            prefs.edit().putBoolean(KEY_BUBBLE_DISMISSED, false).apply()
        }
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
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        // No FLAG_SECURE: a secure window makes Samsung (and some other
        // ROMs) refuse screenshots entirely while any overlay is visible,
        // and the user explicitly wants screenshots and screen interaction
        // to keep working. NOT_FOCUSABLE keeps the game in control of
        // input; the overlay surfaces are touch-only.
        val overlayFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_mgs_clay_mark)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(3), dp(3), dp(3), dp(3))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColors(intArrayOf(clayPalette.surface.toArgb(), clayPalette.surfaceDeep.toArgb()))
                setStroke(dp(2), clayPalette.highlight.toArgb())
            }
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
        wm.addView(icon, lp)
        createDismissTarget(type)
        // N5: created once alongside the bubble/panel (visibility
        // toggles only — never duplicated, never stale).
        if (compact == null) createCompact(type, overlayFlags)
        // Layer-2 chat cards: their own window (created once with
        // the rest, shown only while cards are alive).
        if (chatCards == null) {
            chatCards = OverlayChatCardsController(this, wm, type, overlayFlags)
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
                        wm.updateViewLayout(icon, lp)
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
            /** A pinch happened in this gesture: its UP must not fold the pill. */
            private var pinched = false
            // Two-finger pinch on the dashboard pill zooms it in place; the
            // zoom is persisted and survives rebuilds. Single-finger drag
            // and tap behaviour are unchanged. Other surfaces (panel, chat
            // cards) are not zoomable.
            private val scaleDetector = ScaleGestureDetector(
                handle.context,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        if (windowView !== compact) return true
                        pinched = true
                        val before = dashZoom
                        dashZoom = (dashZoom * detector.scaleFactor).coerceIn(ZOOM_MIN, ZOOM_MAX)
                        if (dashZoom != before) {
                            applyCompactZoom()
                            try {
                                bubblePrefs.edit().putFloat(KEY_DASHBOARD_ZOOM, dashZoom).apply()
                            } catch (_: Exception) {
                            }
                        }
                        return true
                    }
                }
            )
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                scaleDetector.onTouchEvent(event)
                // An active pinch owns the gesture: no drag, no tap.
                if (scaleDetector.isInProgress) {
                    pinched = true
                    return true
                }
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
                        try { wm.updateViewLayout(windowView, lp) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (pinched) {
                            // The gesture was a pinch: never fold on lift.
                            pinched = false
                            v.isPressed = false
                            return true
                        }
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
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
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
            setPadding(0, dp(4), 0, dp(6))
        }
        statusLabel = status
        content.addView(status)

        // Device ask: the big card had "too many options" and chat was
        // buried below the fold (invisible in landscape). Three plain
        // tabs — STREAM / CHAT / SETUP — keep every control one tap
        // away; the status line above stays global session truth.
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("STREAM", "CHAT", "SETUP").forEach { name ->
            val button = clayOverlayButton(name, 10f).apply {
                contentDescription = "$name tab"
                setOnClickListener { switchToTab(name) }
            }
            tabButtons[name] = button
            tabRow.addView(
                button,
                LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(1), 0, dp(1), 0) }
            )
        }
        content.addView(tabRow)

        val tabStream = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabChat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabSetup = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tabContainers["STREAM"] = tabStream
        tabContainers["CHAT"] = tabChat
        tabContainers["SETUP"] = tabSetup
        content.addView(tabStream)
        content.addView(tabChat)
        content.addView(tabSetup)

        // Stream title: the Direct title when one is set, otherwise "—".
        tabStream.addView(sectionLabel("TITLE"))
        metricTitle = TextView(this).apply {
            text = FloatingMetrics.UNAVAILABLE
            setTextColor(clayPalette.text.toArgb())
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(2), 0, dp(2), 0)
        }
        tabStream.addView(metricTitle)

        // Live statistics. Each is "—" until real. WATCHING is concurrent viewers;
        // LIKES is the video's accumulated like count; VIEWS is the total.
        // MESSAGES counts this session's chat only.
        tabStream.addView(sectionLabel("LIVE"))
        val liveRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metricWatching = addMetricTile(liveRow, "WATCHING")
        metricLikes = addMetricTile(liveRow, "LIKES")
        metricViews = addMetricTile(liveRow, "VIEWS")
        tabStream.addView(liveRow)
        val liveRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metricMessages = addMetricTile(liveRow2, "MESSAGES")
        metricDuration = addMetricTile(liveRow2, "DURATION")
        tabStream.addView(liveRow2)

        // Stream info: resolution, frame rate, bitrate, and the connection line.
        tabStream.addView(sectionLabel("STREAM"))
        val infoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metricResolution = addMetricTile(infoRow, "RESOLUTION")
        metricFps = addMetricTile(infoRow, "FPS")
        metricBitrate = addMetricTile(infoRow, "BITRATE")
        tabStream.addView(infoRow)
        connectionLabel = TextView(this).apply {
            text = FloatingMetrics.UNAVAILABLE
            setTextColor(clayPalette.muted.toArgb())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setPadding(dp(2), dp(4), 0, dp(4))
        }
        tabStream.addView(connectionLabel)

        // One tap STOP in the STREAM tab (two-tap confirm while live).
        val stop = clayOverlayButton("", 12f).apply {
            setTextColor(clayPalette.onPrimary.toArgb())
            setOnClickListener {
                if (broadcastActive || broadcastStarting) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (!stopConfirm.onTap(now)) {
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
                        text = "STOPPING…"
                        RtmpBroadcastService.requestStop(this@FloatingControlService)
                    }
                    broadcastStarting -> {
                        isEnabled = false
                        stopRequested = true
                        text = "CANCELLING…"
                        RtmpBroadcastService.requestStop(this@FloatingControlService)
                    }
                    else -> openAppPage(null)
                }
            }
        }
        stopButton = stop
        tabStream.addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })

        // SETUP tab: bitrate requests (real requests to the encoder, not indicators).
        tabSetup.addView(sectionLabel("VIDEO BITRATE REQUEST"))
        val bitrateRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(4000, 6000, 8000, 12000, 16000, 18000).forEach { kbps ->
            val button = clayOverlayButton("${kbps / 1000}M", 10f).apply {
                contentDescription = "Request ${kbps} kilobits per second video"
                setPadding(dp(1), 0, dp(1), 0)
                setOnClickListener {
                    RtmpBroadcastService.requestBitrate(this@FloatingControlService, kbps * 1000)
                    status.text = "Requested ${kbps} kbps video"
                }
            }
            bitrateRow.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        tabSetup.addView(bitrateRow)

        // Controls: three pill switches, each with its real ON/OFF state.
        tabSetup.addView(sectionLabel("CONTROLS"))
        val speakerSw = pillSwitch().apply {
            contentDescription = "Local speaker"
            onCheckedChange = { _ -> toggleSpeakerMute() }
        }
        speakerSwitch = speakerSw
        tabSetup.addView(toggleRow("Local speaker", "Mutes this device only. Stream audio is unaffected.", speakerSw))
        val streamSw = pillSwitch().apply {
            contentDescription = "Stream audio"
            onCheckedChange = { on ->
                streamAudioMuted = !on
                RtmpBroadcastService.requestStreamAudioMuted(this@FloatingControlService, streamAudioMuted)
                renderStreamAudioState()
            }
        }
        streamAudioSwitch = streamSw
        tabSetup.addView(toggleRow("Stream audio", "Game and microphone in the stream.", streamSw))
        // N6 independent mic mute (mic leg only; game keeps flowing).
        val micSw = pillSwitch().apply {
            contentDescription = "Microphone"
            onCheckedChange = { on ->
                micMuted = !on
                RtmpBroadcastService.requestMicMuted(this@FloatingControlService, micMuted)
                renderMicState()
            }
        }
        micSwitch = micSw
        tabSetup.addView(toggleRow("Microphone", "Mutes only the mic. Game audio keeps flowing.", micSw))

        // SETUP tab footer: SETTINGS opens the app; the footer shows the
        // session hint line. (The old CHAT/SETTINGS action row is replaced
        // by the tabs themselves.)
        tabSetup.addView(clayOverlayButton("REFRESH STATS", 11f).apply {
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
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(6) })
        tabSetup.addView(clayOverlayButton("OPEN APP SETTINGS", 11f).apply {
            contentDescription = "Open Settings in the app"
            setOnClickListener { openAppPage(PAGE_SETTINGS) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply { topMargin = dp(6) })

        // L4b native chat (account linking + live messages + send), below the controls.
        // The FLOAT control opens the layer-2b total-message chat window so the
        // chat stays watchable while the card is collapsed.
        val controller = OverlayChatController(this, ChatManagerHolder.get(this), onFloat = { toggleChatLog() })
        chatController = controller
        val chatSection = controller.buildSection()
        chatSectionView = chatSection
        tabChat.addView(chatSection)
        val footer = TextView(this).apply {
            setTextColor(clayPalette.disabled.toArgb())
            textSize = 9f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        footerLabel = footer
        tabSetup.addView(footer)
        applyTabStyles()

        // The chat section makes the panel taller than one screen on
        // small devices — scroll instead of clipping controls away.
        val root = ScrollView(this).apply {
            background = panelSurfaceBackground()
            elevation = dp(18).toFloat()
            clipToOutline = true
            addView(content)
        }

        // Batch 4: the panel fits the ACTUAL screen (a phone's landscape
        // height is well under 520dp; the content scrolls, so shrinking
        // never clips controls away). The initial position is clamped so
        // the whole panel opens on-screen in any orientation.
        val panelW = min(dp(320), screenWidthPx() - dp(24))
        val panelH = min(dp(520), screenHeightPx() - dp(24))
        val lp = // NOT_FOCUSABLE stays: the panel has no text field, so it never
            // needs input focus — the game keeps receiving keys and touches
            // outside the panel while it is open.
        WindowManager.LayoutParams(panelW, panelH, type, flags, PixelFormat.TRANSLUCENT).apply {
            // TOP|START, matching the bubble: stored x/y are left/top
            // offsets, so the drag clamp means what it says.
            gravity = Gravity.TOP or Gravity.START
            val placed = OverlayPosition(dp(12), dp(250))
                .clamp(screenWidthPx(), screenHeightPx(), panelW, panelH)
            x = placed.left
            y = placed.top
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        panelParams = lp
        panel = root
        root.visibility = View.GONE
        wm.addView(root, lp)
        attachWindowDrag(header, root, lp, panelW, panelH)
    }

    /** A small section label inside the card (not a card of its own). */
    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(clayPalette.muted.toArgb())
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(2), dp(8), 0, dp(4))
    }

    /** One metric cell: caption above the value. Returns the value view. */
    private fun addMetricTile(row: LinearLayout, caption: String): TextView {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = overlayButtonBackground(clayPalette.inset.toArgb())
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
                bubble?.visibility = View.VISIBLE
                scheduleDim()
            }
        }
    }

    /** Show exactly one tab; the active button wears the accent colour. */
    private fun switchToTab(name: String) {
        activeTab = name
        applyTabStyles()
    }

    private fun applyTabStyles() {
        for ((name, button) in tabButtons) {
            val active = name == activeTab
            button.setTextColor(
                (if (active) clayPalette.onPrimary else clayPalette.muted).toArgb()
            )
            button.background = overlayButtonBackground(
                (if (active) clayPalette.primary else clayPalette.inset).toArgb()
            )
        }
        for ((name, container) in tabContainers) {
            container.visibility = if (name == activeTab) View.VISIBLE else View.GONE
        }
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
     * full panel (same service, same secure flags, same styling —
     * just a second visibility-toggled view, never a replacement).
     */
    /**
     * Part D: the SINGLE-ROW live dashboard.
     *
     * One horizontal pill with exactly eight elements, in order: app icon,
     * status, WATCHING, LIKES, VIEWS, MSGS, TIME, expand. The order and values
     * come from [FloatingPillLayout]. It is a real WindowManager overlay
     * (same surface and permission path as before), so it floats over BGMI
     * while the main activity is not visible.
     *
     * The elements are all direct children of ONE horizontal container, so
     * nothing can stack into a second line and nothing is hidden to fit.
     * Unavailable values read "—".
     */
    private fun createCompact(type: Int, flags: Int) {
        dashWindowType = type
        dashWindowFlags = flags
        val density = resources.displayMetrics.density
        val screenW = screenWidthPx()
        val screenH = screenHeightPx()
        // Nothing sane can be measured against an unsettled display; the
        // next trigger rebuilds (device-reported crash guard).
        if (screenW <= 0 || screenH <= 0) return
        val isDark = dashboardIsDark()
        val colors = DashboardColors.forTheme(isDark, currentPlateSpec())
        val available = OverlayBarFit.availablePx(screenW, density)
        // The pill is the compact widget at every screen width. Its row is
        // fitted to the screen by LiveDashboardView, not by a larger metric set.
        // Fit stage: when the normal compact row would clip on this screen,
        // the dense metric set takes over — the chrome shrinks so every one
        // of the eight elements stays visible; nothing is ever hidden.
        val dense = dashSnapshot?.dense == true
        var metrics = if (dense) {
            LiveDashboardMetrics.forDensityDense(density, colors)
        } else {
            LiveDashboardMetrics.forDensity(density, expanded = false, colors = colors)
        }
        var view = buildDashboard(metrics)
        var usedDense = dense
        if (!dense && view.contentWidthPx() > available) {
            metrics = LiveDashboardMetrics.forDensityDense(density, colors)
            view = buildDashboard(metrics)
            usedDense = true
        }
        prime(view)
        val root = view.root
        // User zoom (pinch, persisted): the window is the measured row scaled
        // by dashZoom, and the view renders at that scale from its top-left
        // pivot — chrome and text zoom together. Capped at the screen.
        dashZoom = try {
            bubblePrefs.getFloat(KEY_DASHBOARD_ZOOM, 1f).coerceIn(ZOOM_MIN, ZOOM_MAX)
        } catch (_: Exception) {
            1f
        }
        compactBaseHeightPx = metrics.heightPx
        val baseWidth = CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)
        // The ZOOM the screen can actually show: a scaled row wider than the
        // screen would be clipped (device-reported at high pinch). The
        // requested zoom persists; it saturates here instead of clipping.
        val effective = effectiveZoom(baseWidth, screenW)
        val width = (baseWidth * effective).toInt().coerceIn(1, screenW)
        val height = Math.round(metrics.heightPx * effective).coerceAtLeast(1)
        root.pivotX = 0f
        root.pivotY = 0f
        root.scaleX = effective
        root.scaleY = effective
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
        dashSnapshot = DashSnapshot(density, screenW, screenH, isDark, currentPlateId(), usedDense)
        root.visibility = View.GONE
        try {
            wm.addView(root, lp)
        } catch (error: Exception) {
            // Device-reported: a rejected window token mid-configuration-
            // change must not kill the process. Roll the bar back to a
            // clean no-bar state; the snapshot is cleared so the next
            // trigger rebuilds instead of believing the old one is shown.
            Log.w(BAR_LOG_TAG, "dashboard window rejected: ${error.javaClass.simpleName}", error)
            compact = null
            compactParams = null
            liveDashboardView = null
            dashSnapshot = null
            return
        }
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
        // The fit stage can flip as values grow ("—" into "99.9K"): when the
        // row no longer fits, switch to the dense metric set (or back) once,
        // via the same rebuild a rotation uses, before resizing the window.
        // The ZOOMED row is what must fit the screen.
        val shouldDense = view.contentWidthPx() * dashZoom > available
        if (shouldDense != (dashSnapshot?.dense == true)) {
            dashSnapshot = dashSnapshot?.copy(dense = shouldDense)
            refreshDashboardForDisplay()
            return
        }
        val base = CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)
        val effective = effectiveZoom(base, screenW)
        val width = (base * effective).toInt().coerceIn(1, screenW)
        val height = Math.round(compactBaseHeightPx * effective).coerceAtLeast(1)
        if (width == lp.width && height == lp.height) return
        lp.width = width
        lp.height = height
        val clamped = OverlayPosition(lp.x, lp.y).clamp(screenW, screenH, width, lp.height)
        lp.x = clamped.left
        lp.y = clamped.top
        try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
        try {
            bubblePrefs.edit().putInt(KEY_DASHBOARD_LEFT, lp.x).putInt(KEY_DASHBOARD_TOP, lp.y).apply()
        } catch (_: Exception) {
        }
    }

    /**
     * Re-fit the open panel to the current screen (rotation, fold,
     * display-size change). The panel is a ScrollView, so a smaller
     * landscape window scrolls instead of clipping the controls.
     */
    private fun fitPanelToScreen() {
        val lp = panelParams ?: return
        val root = panel ?: return
        val w = min(dp(320), screenWidthPx() - dp(24))
        val h = min(dp(520), screenHeightPx() - dp(24))
        if (w == lp.width && h == lp.height) return
        lp.width = w
        lp.height = h
        val clamped = OverlayPosition(lp.x, lp.y).clamp(screenWidthPx(), screenHeightPx(), w, h)
        lp.x = clamped.left
        lp.y = clamped.top
        try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
    }

    /**
     * The zoom the screen can actually render: min(user zoom, screen fit).
     * The requested [dashZoom] is persisted unchanged — beyond the cap it
     * simply saturates instead of clipping the scaled row off the window.
     * (The dense fit stage keeps working on the REQUESTED zoom, so pushing
     * past the cap first engages the dense set, which shrinks the base and
     * lets the requested zoom fit again.)
     */
    private fun effectiveZoom(baseWidthPx: Int, screenW: Int): Float {
        if (baseWidthPx <= 0) return dashZoom
        return min(dashZoom, screenW.toFloat() / baseWidthPx).coerceIn(ZOOM_MIN, ZOOM_MAX)
    }

    /**
     * Apply the user's pinch zoom to the compact pill in place: the window
     * carries the scaled size and the view renders at that scale from its
     * top-left pivot, so chrome and text zoom together and touch targets
     * grow with them. Position is clamped onto the screen; zoom persists.
     */
    private fun applyCompactZoom() {
        val view = liveDashboardView ?: return
        val lp = compactParams ?: return
        val root = compact ?: return
        val density = resources.displayMetrics.density
        val screenW = screenWidthPx()
        val screenH = screenHeightPx()
        val available = OverlayBarFit.availablePx(screenW, density)
        val base = CompactPillFit.widthPx(view.pillWidthPx(available), screenW, density)
        val effective = effectiveZoom(base, screenW)
        root.pivotX = 0f
        root.pivotY = 0f
        root.scaleX = effective
        root.scaleY = effective
        lp.width = (base * effective).toInt().coerceIn(1, screenW)
        lp.height = Math.round(compactBaseHeightPx * effective).coerceAtLeast(1)
        val clamped = OverlayPosition(lp.x, lp.y).clamp(screenW, screenH, lp.width, lp.height)
        lp.x = clamped.left
        lp.y = clamped.top
        try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
    }

    /** Refreshes the pill once a second, so the duration is current. Stops when the pill is gone. */
    private val pillTicker = object : Runnable {
        override fun run() {
            if (compact != null) {
                renderDashboard()
                handler.postDelayed(this, 1000L)
            }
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

    /**
     * The active color plate (pure spec, see [ColorPlateRegistry]). Read
     * from the SAME prefs file the Appearance page writes, so a plate
     * change reaches the overlay without a restart: the dashboard
     * rebuilds when the snapshot (which carries the plate id) changes.
     */
    internal fun currentPlateId(): String = ColorPlateRegistry.decode(
        bubblePrefs.getString(ColorPlateRegistry.KEY_COLOR_PLATE, null)
    )

    internal fun currentPlateSpec(): ColorPlateSpec =
        ColorPlateRegistry.resolve(currentPlateId())

    /** The plate's HUD badge accent — the stroke the chat glass wears. */
    internal fun plateAccentColor(): Int = currentPlateSpec().hudMid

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

    /**
     * NOT_FOCUSABLE + LAYOUT_IN_SCREEN, never FLAG_SECURE: a secure window
     * makes several ROMs refuse screenshots while it is visible, and the
     * user wants screenshots and full screen access with the overlays up.
     * (The debug layout preview needs no special-casing any more.)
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

    /** Back to the real bar: rebuild it with the (unsecured) overlay window. */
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
            try { wm.removeView(current) } catch (_: Exception) { }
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
        try {
            val density = resources.displayMetrics.density
            val screenW = screenWidthPx()
            val screenH = screenHeightPx()
            // An unsettled display (mid-rotation, teardown) reports nothing
            // usable: skip this tick — the next trigger rebuilds.
            if (screenW <= 0 || screenH <= 0) return
            val snapshot = DashSnapshot(
                density, screenW, screenH, dashboardIsDark(), currentPlateId()
            )
            if (snapshot == dashSnapshot) return
            val wasVisible = current.visibility == View.VISIBLE
            try { wm.removeView(current) } catch (_: Exception) { }
            compact = null
            compactParams = null
            liveDashboardView = null
            createCompact(dashWindowType, dashWindowFlags)
            compact?.visibility = if (wasVisible) View.VISIBLE else View.GONE
        } catch (error: Exception) {
            // Device-reported: this runs on the main thread via the config
            // callback, so an exception here killed the whole process — the
            // overlay AND the live stream. A cosmetic rebuild must never
            // cost a session; leave a clean state and let the next trigger
            // (render, resize, config change) try again.
            Log.w(BAR_LOG_TAG, "dashboard rebuild skipped: ${error.javaClass.simpleName}", error)
            compact = null
            compactParams = null
            liveDashboardView = null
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
                    broadcastActive, broadcastMessage, stopRequested
                ).gatedByLifecycle(directPhase, directLiveConfirmed)
                    // P0: activity-side Direct phases (prepare/auth/
                    // provision/consent, and failures there) must be
                    // visible on the overlay — never a bare IDLE chip
                    // through a startup, and never IDLE after a failed
                    // GO LIVE.
                    .withDirectPhase(directPhase),
                // Authoritative only: YouTube's own lifeCycleStatus ==
                // "live" for Direct, or the custom destination's real
                // socket delivery proof. Never inferred from "the
                // foreground service exists" (device ask: the pill must
                // work on RTMP too).
                live = directLiveConfirmed || rtmpConfirmedAt > 0L,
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
                // Only a live broadcast has a live start: the YouTube
                // lifecycle start when Direct confirmed, else the custom
                // output's genuine connect time. A stale confirmation from
                // a previous session must not keep TIME running.
                liveSinceMs = if (directLiveConfirmed) {
                    liveSinceFor(broadcastActive, true, liveStartMs)
                } else {
                    if (broadcastActive && rtmpConfirmedAt > 0L) rtmpConfirmedAt else null
                },
                game = currentGameLabel(),
                resolution = currentResolutionLabel(),
                fps = if (broadcastActive || broadcastStarting) lastFps else 0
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
    /** Cached metadata blob + decoded game label (decoded only on change). */
    private var cachedGameBlob: String? = null
    private var cachedGameLabel: String = ""

    /**
     * Game identity from the saved broadcast metadata. Batch 5 perf: the
     * pill ticks every second, so the JSON blob is decoded ONLY when the
     * stored value actually changed — the previous per-tick decode was a
     * needless main-thread cost while streaming.
     */
    private fun currentGameLabel(): String {
        if (!broadcastActive && !broadcastStarting) return ""
        val raw = try {
            getSharedPreferences("mgs_preferences", MODE_PRIVATE)
                .getString(com.jubersaleem.mobilegamingstreamer.BroadcastMetadataCodec.PREFS_KEY, null)
        } catch (_: Exception) {
            null
        }
        if (raw == cachedGameBlob) return cachedGameLabel
        cachedGameBlob = raw
        cachedGameLabel = try {
            com.jubersaleem.mobilegamingstreamer.BroadcastMetadataCodec.decode(raw).first.gameName
        } catch (_: Exception) {
            ""
        }
        return cachedGameLabel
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
        // Null (not 0) until chat has actually delivered something, so
        // the pill shows "—" rather than claiming zero messages.
        if (chat.receivedCounts.isEmpty()) return null
        return chat.totalReceived()
    }

    /** Layer-2 cards ask before showing (the open panel or chat log holds the log). */
    fun isPanelVisible(): Boolean =
        panel?.visibility == View.VISIBLE || chatLog?.isVisible() == true

    /**
     * Show or hide the floating total-message chat window. Created lazily on
     * the first show, on the same window type as the other overlays, with the
     * same touch-only treatment. No FLAG_SECURE: screenshots must keep
     * working with every overlay visible.
     */
    private fun toggleChatLog() {
        val existing = chatLog
        if (existing != null && existing.isVisible()) {
            existing.hide()
            return
        }
        val controller = existing ?: OverlayChatLogController(
            this, wm, overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        ).also { created ->
            chatLog = created
            created.start()
        }
        controller.show()
    }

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
        bubble?.visibility = View.VISIBLE
        bubble?.alpha = 1f
        scheduleDim()
    }

    private fun showCompact() {
        handler.removeCallbacks(dimRunnable)
        panel?.visibility = View.GONE
        bubble?.visibility = View.GONE
        // Picks up a Light/Dark change made since the bar was built.
        refreshDashboardForDisplay()
        renderDashboard()
        compact?.visibility = View.VISIBLE
    }

    private fun showPanel() {
        handler.removeCallbacks(dimRunnable)
        compact?.visibility = View.GONE
        bubble?.visibility = View.GONE
        renderSpeakerState()
        renderSession()
        panel?.visibility = View.VISIBLE
        handler.removeCallbacks(sessionTicker)
        handler.post(sessionTicker)
    }

    private fun createDismissTarget(type: Int) {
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
        wm.addView(target, params)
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
        chatLog?.destroy()
        chatLog = null
        dismissTarget?.let { try { wm.removeView(it) } catch (_: Exception) { } }; dismissTarget = null
        panel?.let { try { wm.removeView(it) } catch (_: Exception) { } }; panel = null
        compact?.let { try { wm.removeView(it) } catch (_: Exception) { } }; compact = null
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) { } }; bubble = null
        stopButton = null; speakerSwitch = null; streamAudioSwitch = null; micSwitch = null
        statusLabel = null; footerLabel = null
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
        val sessionFresh = heartbeat > 0L && System.currentTimeMillis() - heartbeat <= 8_000L
        broadcastActive = savedActive && sessionFresh
        broadcastMessage = if (savedActive && !sessionFresh) {
            "Previous broadcast session ended unexpectedly"
        } else {
            prefs.getString(RtmpBroadcastService.KEY_MESSAGE, "Broadcast setup ready") ?: "Broadcast setup ready"
        }
        if (savedActive && !sessionFresh) {
            prefs.edit().putBoolean(RtmpBroadcastService.KEY_ACTIVE, false).putLong(RtmpBroadcastService.KEY_BITRATE, 0L).apply()
        }
        if (!prefs.getBoolean(RtmpBroadcastService.KEY_ACTIVE, false) &&
            listOf("stopped", "disconnected").any { broadcastMessage.contains(it, ignoreCase = true) }) {
            broadcastMessage = "Broadcast setup ready"
        }
        broadcastStarting = !broadcastActive && isStartingBroadcastMessage(broadcastMessage)
        // N5/N6: last-known dashboard truth while the overlay recreates.
        outputsLine = prefs.getString(RtmpBroadcastService.KEY_OUTPUTS_LINE, "").orEmpty()
        requestedBitrate = prefs.getInt(RtmpBroadcastService.KEY_REQUESTED_BITRATE, 0)
        appliedBitrate = prefs.getInt(RtmpBroadcastService.KEY_APPLIED_BITRATE, 0)
        measuredBitrate = prefs.getLong(RtmpBroadcastService.KEY_MEASURED_BITRATE, 0L)
        abrProof = prefs.getString(RtmpBroadcastService.KEY_ABR_PROOF, "").orEmpty()
        lastFps = prefs.getInt(RtmpBroadcastService.KEY_OUTPUT_FPS, 0)
        prefsResolution = prefs.getString(RtmpBroadcastService.KEY_OUTPUT_RESOLUTION, "").orEmpty()
        reconnectsPrimary = prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_PRIMARY, 0)
        reconnectsSecondary = prefs.getInt(RtmpBroadcastService.KEY_RECONNECTS_SECONDARY, 0)
        droppedVideo = prefs.getLong(RtmpBroadcastService.KEY_DROPPED_VIDEO, 0L)
        droppedAudio = prefs.getLong(RtmpBroadcastService.KEY_DROPPED_AUDIO, 0L)
        secondaryDroppedVideo = prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_VIDEO, 0L)
        secondaryDroppedAudio = prefs.getLong(RtmpBroadcastService.KEY_SECONDARY_DROPPED_AUDIO, 0L)
        statsConcurrent = prefs.getLong(RtmpBroadcastService.KEY_STATS_CONCURRENT, -1L)
        statsTotal = prefs.getLong(RtmpBroadcastService.KEY_STATS_TOTAL, -1L)
        statsLikes = prefs.getLong(RtmpBroadcastService.KEY_STATS_LIKES, -1L)
        statsAt = prefs.getLong(RtmpBroadcastService.KEY_STATS_AT, 0L)
        sessionWallStart = prefs.getLong(RtmpBroadcastService.KEY_SESSION_WALL_START, 0L)
        rtmpConfirmedAt = prefs.getLong(RtmpBroadcastService.KEY_RTMP_CONFIRMED_AT, 0L)
            .takeIf { broadcastActive } ?: 0L
        // Recreated overlays must recover the lifecycle truth too, or a live
        // stream would show STARTING and no TIME until the next status update.
        directLiveConfirmed = prefs.getBoolean(RtmpBroadcastService.KEY_DIRECT_LIVE_CONFIRMED, false)
        liveStartMs = prefs.getLong(RtmpBroadcastService.KEY_LIVE_START, 0L)
        directPhase = prefs.getString(
            RtmpBroadcastService.KEY_DIRECT_PHASE,
            com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        ) ?: com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE
        directPhaseDetail = prefs.getString(RtmpBroadcastService.KEY_DIRECT_DETAIL, "").orEmpty()
        renderBroadcastState()
        renderDashboard()
        renderSession()
    }

    private fun renderBroadcastState() {
        val kind = classifyBroadcastStatus(broadcastMessage, broadcastActive, broadcastStarting)
        val status = floatingStatusFor(kind, broadcastActive, broadcastMessage, stopRequested)
            .gatedByLifecycle(directPhase, directLiveConfirmed)
            .withDirectPhase(directPhase)
        val armed = (broadcastActive || broadcastStarting) && stopConfirm.isArmed(android.os.SystemClock.elapsedRealtime())
        // The Direct detail says why YouTube is not confirmed (e.g. sign-in
        // needed). It replaces the generic line only while that gap is shown.
        val message = if (directPhase != com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase.IDLE &&
            directPhaseDetail.isNotBlank() &&
            (status == FloatingStatus.STARTING || status == FloatingStatus.ERROR)
        ) directPhaseDetail else broadcastMessage
        statusLabel?.text = when (status) {
            FloatingStatus.LIVE -> "● LIVE  •  $message"
            FloatingStatus.PARTIAL -> "◐ PARTLY LIVE  •  $message"
            FloatingStatus.STOPPING -> "■ STOPPING  •  $message"
            FloatingStatus.RECONNECTING -> "↻ RECONNECTING  •  $message"
            FloatingStatus.STARTING -> "◌ CONNECTING  •  $message"
            FloatingStatus.ERROR -> "⚠ ERROR  •  $message"
            FloatingStatus.IDLE -> "○ IDLE  •  $message"
        }
        statusLabel?.setTextColor(
            when (status) {
                FloatingStatus.LIVE -> clayPalette.secondary.toArgb()
                FloatingStatus.PARTIAL -> clayPalette.warning.toArgb()
                FloatingStatus.ERROR -> clayPalette.danger.toArgb()
                FloatingStatus.STARTING, FloatingStatus.RECONNECTING, FloatingStatus.STOPPING -> clayPalette.warning.toArgb()
                FloatingStatus.IDLE -> clayPalette.muted.toArgb()
            }
        )
        stopButton?.apply {
            isEnabled = status != FloatingStatus.STOPPING
            text = when {
                status == FloatingStatus.STOPPING -> "STOPPING…"
                armed -> "TAP AGAIN TO CONFIRM STOP"
                status == FloatingStatus.LIVE -> "■  STOP LIVE STREAM"
                status == FloatingStatus.PARTIAL -> "■  STOP STREAM"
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
        metricLikes?.text = FloatingMetrics.views(active, statsLikes)
        metricViews?.text = FloatingMetrics.views(active, statsTotal)
        metricMessages?.text = FloatingMetrics.chatMessages(currentMessageCount())
        metricDuration?.text = FloatingMetrics.duration(liveSince, now)
        metricResolution?.text = FloatingMetrics.resolution(active, currentResolutionLabel())
        metricFps?.text = FloatingMetrics.fps(active, lastFps)
        metricBitrate?.text = FloatingMetrics.bitrate(active, measuredBitrate)
        connectionLabel?.text = "Connection  " +
            FloatingMetrics.connection(outputsLine, reconnectsPrimary, reconnectsSecondary)
        destinationLabel?.text = outputsLine.ifBlank { FloatingMetrics.UNAVAILABLE }
    }

    /** Drops the card's metric references when the card is torn down. */
    private fun clearMetricViews() {
        metricTitle = null; metricWatching = null; metricLikes = null; metricViews = null; metricMessages = null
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
        // Quota-optimization task: the honest session counter + stats age
        // (actual requests × documented costs; never an invented bill).
        // Stale stats show their age; unavailable stays "—", never zero.
        val lines = mutableListOf(base)
        if (ytQuotaUnits > 0) {
            lines.add("YouTube API: $ytQuotaUnits units this session ($ytQuotaRequests requests)")
        }
        if (ytDailyUnits > 0) {
            // Device-reported ESTIMATE across both persisted day
            // guardrails (chat + direct) and discovery — explicitly
            // labelled; never presented as a Cloud Console reading.
            lines.add("Today ≈ $ytDailyUnits units (device estimate)")
        }
        if (broadcastActive && statsAt > 0L) {
            val ageSec = (System.currentTimeMillis() - statsAt) / 1000L
            lines.add("Stats updated ${ageSec}s ago" + if (ageSec > 90L) " (stale)" else "")
        }
        footerLabel?.text = lines.joinToString("\n")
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
        get() = ColorPlateTheme.paletteFor(currentPlateId(), dashboardIsDark())

    /**
     * Dark graphite panel that stays readable over gameplay. The fills mirror
     * the clay tokens from the design-tokens doc; text tints are the
     * lightened variants that hold contrast on the dark surface.
     */
    private fun panelSurfaceBackground(): GradientDrawable {
        val colors = intArrayOf(clayPalette.surface.copy(alpha = 0.8f).toArgb(), clayPalette.surfaceDeep.copy(alpha = 0.8f).toArgb())
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadius = dp(26).toFloat()
            setStroke(dp(1), clayPalette.edge.copy(alpha = 0.53f).toArgb())
        }
    }

    private fun overlayButtonBackground(color: Int): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(color)
            setStroke(dp(1), clayPalette.edge.toArgb())
        }

    /** Dark clay platform button used by the overlay controls. */
    /** An iOS-style pill switch in the current theme's clay colours. */
    private fun pillSwitch(): PillSwitchView = PillSwitchView(
        this,
        onColor = clayPalette.secondary.toArgb(),
        offColor = clayPalette.inset.toArgb(),
        knobOnColor = clayPalette.surface.toArgb(),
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
            isAllCaps = false
            setTextColor(clayPalette.text.toArgb())
            backgroundTintList = null
            background = overlayButtonBackground(clayPalette.inset.toArgb())
            minimumHeight = dp(48)
            setPadding(dp(10), 0, dp(10), 0)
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
        /** Persisted pill position, in left/top screen pixels. */
        const val KEY_BUBBLE_LEFT = "bubble_left"
        const val KEY_BUBBLE_TOP = "bubble_top"

        /** Persisted dashboard position, same frame. */
        const val KEY_DASHBOARD_LEFT = "dashboard_left"
        const val KEY_DASHBOARD_TOP = "dashboard_top"

        /** Persisted user zoom for the dashboard pill (pinch to change). */
        const val KEY_DASHBOARD_ZOOM = "dashboard_zoom"

        /** Pinch-zoom clamp: a bit smaller than design, up to 2.5x bigger. */
        const val ZOOM_MIN = 0.8f
        const val ZOOM_MAX = 2.5f
        const val ACTION_SHOW = "com.jubersaleem.mobilegamingstreamer.action.SHOW_FLOATING_CONTROLS"
        /**
         * GO LIVE pre-arm (device ask): start the service without forcing
         * the bubble over the game — the N5 auto-show raises the compact
         * dashboard on the session's first confirmed delivery, and a
         * still-off stream shows the bubble only after the user returns.
         */
        const val ACTION_ARM = "com.jubersaleem.mobilegamingstreamer.action.ARM_FLOATING_CONTROLS"

        /** Extra on the launch intent: an app page the app should open (e.g. "SETTINGS"). */
        const val EXTRA_OPEN_PAGE = "com.jubersaleem.mobilegamingstreamer.extra.OPEN_PAGE"
        const val PAGE_SETTINGS = "SETTINGS"

        /**
         * Debug builds only (see [isDebuggableBuild]). Shows the horizontal bar
         * as a layout preview with NO broadcast. It is never LIVE and shows no
         * stream metrics. (The preview no longer needs a flag difference: no
         * overlay window is FLAG_SECURE.) The service is not exported; the UI
         * QA driver starts it with `run-as <debug package>`, which runs as the
         * app's own uid.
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
        chatLog?.destroy()
        chatLog = null
        ChatManagerHolder.stopAllIfPresent()
        dismissTarget?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        dismissTarget = null
        panel?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        compact?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) { } }
        panel = null
        compact = null
        bubble = null
        stopButton = null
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

/** The display, theme, color plate and fit stage a dashboard bar was measured for. */
private data class DashSnapshot(
    val density: Float,
    val screenWidthPx: Int,
    val screenHeightPx: Int,
    val isDark: Boolean,
    /** The color plate this bar was built with (change = rebuild). */
    val plateId: String = ColorPlateRegistry.DEFAULT_ID,
    /** True when the dense metric set built this bar (narrow-screen fit). */
    val dense: Boolean = false
)
