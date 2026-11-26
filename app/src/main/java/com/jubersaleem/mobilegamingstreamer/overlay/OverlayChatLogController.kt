package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatMessage
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import kotlin.math.abs

/**
 * Layer-2b floating live-chat log: the TOTAL message view.
 *
 * The full panel holds the link rows, the send row and a bounded log;
 * the glancing cards show only newest arrivals. This window is the one
 * a gamer can keep on screen while playing and READ the whole live
 * chat: every message the bus still holds (the session total is shown
 * in the header), newest last, auto-scrolled, draggable anywhere and
 * position-persisted. Read-only by design — sending stays in the full
 * panel, so this window never needs the keyboard or focus.
 *
 * Separate overlay window, owned by the service like the other layers.
 * The window rebuilds only when the bus snapshot identity changes, and
 * it hides the glancing cards while open (the log already shows those
 * arrivals) via the service's [FloatingControlService.isPanelVisible].
 */
class OverlayChatLogController(
    private val service: FloatingControlService,
    private val wm: WindowManager,
    private val type: Int,
    private val flags: Int
) {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            try {
                // Perf (device ask: lag-free overlay): a hidden window is
                // re-rendered by no tick — refresh() resumes on show().
                if (root?.visibility == View.VISIBLE) refresh()
            } catch (_: Exception) {
            }
            if (ticking) handler.postDelayed(this, TICK_MS)
        }
    }

    private var ticking = false
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var listBox: LinearLayout? = null
    private var listScroll: ScrollView? = null
    private var countLabel: TextView? = null
    private var statusLabel: TextView? = null

    /** Last bus snapshot rendered (identity comparison, like the panel log). */
    private var lastSnapshot: ChatBus.Snapshot? = null

    fun start() {
        if (ticking) return
        ticking = true
        handler.post(tick)
    }

    fun stop() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    fun destroy() {
        stop()
        try {
            root?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        root = null
        params = null
        listBox = null
        listScroll = null
        countLabel = null
        lastSnapshot = null
    }

    fun isVisible(): Boolean = root?.visibility == View.VISIBLE

    fun show() {
        ensureWindow()
        val view = root ?: return
        if (view.visibility != View.VISIBLE) {
            view.visibility = View.VISIBLE
            lastSnapshot = null // force one render now
            refresh()
        }
    }

    fun hide() {
        root?.visibility = View.GONE
    }

    private fun ensureWindow() {
        if (root != null) return
        val prefs = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                // Translucent dark clay: gameplay stays visible behind.
                setColor(0xE614141C.toInt())
                // The active color plate tints the edge (system-wide feel).
                setStroke(dp(1), service.plateAccentColor())
            }
            setPadding(dp(12), dp(10), dp(12), dp(12))
            visibility = View.GONE
        }

        // Header: title, the session total, and the close control.
        val header = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(service).apply {
            text = "LIVE CHAT"
            setTextColor(0xFF9C97B3.toInt())
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(-2, dp(28)))
        // Per-provider connection dots, refreshed by the tick: the gamer can
        // see chat is CONNECTED without opening the full panel.
        statusLabel = TextView(service).apply {
            text = ""
            setTextColor(0xFF8E89A3.toInt())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(dp(6), 0, 0, 0)
        }
        header.addView(statusLabel, LinearLayout.LayoutParams(0, dp(28), 1f))
        countLabel = TextView(service).apply {
            text = ""
            setTextColor(0xFF8E89A3.toInt())
            textSize = 10f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
        }
        header.addView(countLabel, LinearLayout.LayoutParams(-2, dp(28)))
        header.addView(Button(service).apply {
            text = "×"
            contentDescription = "Close floating chat"
            textSize = 12f
            isAllCaps = false
            setTextColor(0xFFE9E7F5.toInt())
            backgroundTintList = null
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(0xFF353542.toInt())
                setStroke(dp(1), 0xFF4A4A5E.toInt())
            }
            setOnClickListener { hide() }
        }, LinearLayout.LayoutParams(dp(34), dp(28)).apply { leftMargin = dp(6) })
        box.addView(header)

        val scroll = ScrollView(service).apply {
            // Nested claim: the log scrolls under the finger, not the window.
            setOnTouchListener { view, _ ->
                view.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        val list = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        scroll.addView(list, LinearLayout.LayoutParams(-1, -2))
        listBox = list
        listScroll = scroll
        box.addView(scroll, LinearLayout.LayoutParams(-1, dp(LOG_HEIGHT_DP)))

        // Default position, BGMI-aware: TOP-CENTER (redesign follow-up).
        // The old top-left default sat on BGMI's minimap and the drag zone
        // fought the moving aim cursor around the screen centre. Top-center
        // is the strip the game's own HUD leaves free (minimap owns the
        // top-left, kill feed the top-right, thumbs the bottom corners, the
        // cursor the centre) and it is the natural reading eye-line.
        // POSITION_SCHEME re-defaults an existing install ONCE (scheme 1 ->
        // 2); afterwards the user's own drag position persists as before.
        val screenBounds = android.graphics.Rect()
        wm.defaultDisplay.getRectSize(screenBounds)
        val defaultSpot = OverlayPosition.topCenter(
            screenBounds.width(), dp(WIDTH_DP), dp(DEFAULT_TOP_DP)
        )
        val lp = WindowManager.LayoutParams(
            dp(WIDTH_DP), dp(HEADER_AND_LOG_DP),
            type, flags, android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val scheme = prefs.getInt(KEY_POSITION_SCHEME, 1)
            if (scheme >= POSITION_SCHEME_TOP_CENTER) {
                x = prefs.getInt(KEY_X, defaultSpot.left)
                y = prefs.getInt(KEY_Y, defaultSpot.top)
            } else {
                // First run after this upgrade: adopt the top-center default
                // (the old saved spot is the stale top-left one) and record
                // the scheme so later drags are never overridden.
                x = defaultSpot.left
                y = defaultSpot.top
                prefs.edit()
                    .putInt(KEY_X, x)
                    .putInt(KEY_Y, y)
                    .putInt(KEY_POSITION_SCHEME, POSITION_SCHEME_TOP_CENTER)
                    .apply()
            }
        }
        attachDrag(box, lp, prefs)
        params = lp
        root = box
        try {
            wm.addView(box, lp)
        } catch (_: Exception) {
            root = null
            params = null
        }
    }

    /** Whole-window drag with the same clamp/persist rules as the cards. */
    private fun attachDrag(
        box: LinearLayout,
        lp: WindowManager.LayoutParams,
        prefs: android.content.SharedPreferences
    ) {
        box.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var initialX = 0
            private var initialY = 0
            private var dragged = false

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        initialX = lp.x
                        initialY = lp.y
                        dragged = false
                        return false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > dp(6) || abs(dy) > dp(6)) dragged = true
                        if (!dragged) return false
                        val bounds = android.graphics.Rect()
                        wm.defaultDisplay.getRectSize(bounds)
                        lp.x = (initialX + dx.toInt())
                            .coerceIn(0, (bounds.width() - dp(120)).coerceAtLeast(0))
                        lp.y = (initialY + dy.toInt())
                            .coerceIn(0, (bounds.height() - dp(120)).coerceAtLeast(0))
                        try {
                            wm.updateViewLayout(box, lp)
                        } catch (_: Exception) {
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (dragged) {
                            try {
                                prefs.edit().putInt(KEY_X, lp.x).putInt(KEY_Y, lp.y).apply()
                            } catch (_: Exception) {
                            }
                            dragged = false
                            return true
                        }
                        return false
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        dragged = false
                        return false
                    }
                }
                return false
            }
        })
    }

    private fun refresh() {
        if (root?.visibility != View.VISIBLE) return
        try {
            val snap = ChatBus.current
            if (snap !== lastSnapshot) {
                lastSnapshot = snap
                renderList(snap)
            }
            countLabel?.text = countLine(snap)
            statusLabel?.text = statusLine(snap)
        } catch (_: Exception) {
        }
    }

    /**
     * One compact connection read per provider the bus knows about
     * (absent = not enabled, shown as nothing). The dot vocabulary is
     * the same one the full panel uses.
     */
    private fun statusLine(snap: ChatBus.Snapshot): String {
        if (snap.providers.isEmpty()) return ""
        return snap.providers.entries.joinToString("  ") { (id, provider) ->
            val dot = when (provider.state) {
                com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.LIVE -> "●"
                com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.CONNECTING,
                com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.RECONNECTING -> "◌"
                com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.ERROR -> "⚠"
                com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState.DISCONNECTED -> "○"
            }
            val tag = if (id == ChatProviderId.YOUTUBE) "YT" else "TW"
            "$tag$dot"
        }
    }

    /**
     * The header total: every message RECEIVED this session, from the
     * session counters — not the ring size, which stops climbing at the
     * per-provider cap and would freeze the number mid-stream.
     */
    private fun countLine(snap: ChatBus.Snapshot): String {
        val total = snap.totalReceived()
        return if (total <= 0L) "no messages yet" else "$total messages"
    }

    private fun renderList(snap: ChatBus.Snapshot) {
        val box = listBox ?: return
        box.removeAllViews()
        if (snap.messages.isEmpty()) {
            box.addView(hintLine("No messages yet — link a channel in the panel to read live chat."))
            return
        }
        for (message in snap.messages) {
            box.addView(messageLine(message))
        }
        listScroll?.post {
            try {
                listScroll?.fullScroll(View.FOCUS_DOWN)
            } catch (_: Exception) {
            }
        }
    }

    private fun messageLine(message: ChatMessage): View {
        val badge = if (message.provider == ChatProviderId.YOUTUBE) "YT" else "TW"
        val badgeColor = if (message.provider == ChatProviderId.YOUTUBE) {
            0xFFFF8A7A.toInt()
        } else {
            0xFFB9A5F5.toInt()
        }
        val head = "[$badge] ${message.author}: "
        val full = SpannableString(head + message.text)
        full.setSpan(
            ForegroundColorSpan(badgeColor), 0, head.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        full.setSpan(
            StyleSpan(Typeface.BOLD), 0, head.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return TextView(service).apply {
            text = full
            setTextColor(0xFFE9E7F5.toInt())
            textSize = 11f
            setPadding(0, dp(2), 0, dp(2))
        }
    }

    private fun hintLine(text: String): View = TextView(service).apply {
        this.text = text
        setTextColor(0xFF8E89A3.toInt())
        textSize = 11f
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val TICK_MS = 1_000L
        private const val PREFS = "mgs_preferences"
        const val KEY_X = "chat_log_x"
        const val KEY_Y = "chat_log_y"
        const val KEY_POSITION_SCHEME = "chat_log_xy_scheme"

        /** Narrow enough to keep gameplay visible; wide enough for a message line. */
        private const val WIDTH_DP = 280
        private const val LOG_HEIGHT_DP = 300
        private const val HEADER_AND_LOG_DP = 348

        /** Top-center default: this far below the screen's top edge. */
        private const val DEFAULT_TOP_DP = 8

        /**
         * Saved-position scheme. 1 = the old top-left defaults (12/120dp);
         * 2 = the BGMI-aware top-center default. A saved scheme below the
         * current constant re-defaults the install once.
         */
        private const val POSITION_SCHEME_TOP_CENTER = 2
    }
}
