package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.ClayPalette
import com.jubersaleem.mobilegamingstreamer.MgsPalette
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatCardPolicy
import kotlin.math.abs

/**
 * Layer-2 incoming-chat cards: automatic translucent glances for new
 * chat arrivals while the gamer plays. A separate overlay window
 * from the MGS Stream Controls (bubble / compact / full panel):
 * the newest arrivals surface as bounded auto-dismissing cards,
 * draggable anywhere and position-persisted; tapping a card opens
 * the full panel (the log, link rows, and send row stay there —
 * nothing moves, nothing duplicates).
 *
 * Show rules: cards appear only for arrivals AFTER this controller
 * starts (no burst of old messages on open) and only while the full
 * panel is hidden (the panel already shows the log). An empty queue
 * hides the window entirely. The queue math ([ChatCardPolicy]) is
 * pure and JVM-pinned; this class owns Views, the 1s tick, drag,
 * and prefs — the service owns start/stop/destroy.
 */
class OverlayChatCardsController(
    private val service: FloatingControlService,
    private val wm: WindowManager,
    private val type: Int,
    private val flags: Int,
    palette: MgsPalette = ClayPalette
) {
    private var chatColors = OverlayChatColors(palette)
    fun applyTheme(palette: MgsPalette) {
        chatColors = OverlayChatColors(palette)
        // The next existing tick paints new arrivals with these roles; no extra poller.
    }
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            try {
                refresh()
            } catch (_: Exception) {
            }
            // Stop the whole loop while the overlay is hidden by the user — a
            // waking tick is only useful while something is actually visible.
            if (ticking && !service.isUserHidden()) handler.postDelayed(this, TICK_MS)
        }
    }

    private var ticking = false
    private var container: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null

    /** Cards queue (policy-owned math, newest last). */
    private var cards: List<ChatCardPolicy.Card> = emptyList()

    /** Last bus message key consumed (null until the first tick marks history seen). */
    private var lastSeenKey: String? = null

    /** Snapshot the last tick consumed. An unchanged reference means zero new work. */
    private var lastSeenSnapshot: ChatBus.Snapshot? = null

    /** Rendered window keys (rebuild only on change). */
    private var renderedKeys: List<String> = emptyList()

    fun start() {
        if (ticking) return
        ticking = true
        ensureWindow()
        handler.post(tick)
    }

    fun stop() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    fun destroy() {
        stop()
        try {
            container?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        container = null
        params = null
        cards = emptyList()
        lastSeenKey = null
        lastSeenSnapshot = null
        renderedKeys = emptyList()
    }

    private fun ensureWindow() {
        if (container != null || !android.provider.Settings.canDrawOverlays(service)) return
        val prefs = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            setPadding(dp(4), dp(4), dp(4), dp(4))
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            dp(CARDS_WIDTH_DP), WindowManager.LayoutParams.WRAP_CONTENT,
            type, flags, android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, dp(DEFAULT_X_DP))
            y = prefs.getInt(KEY_Y, dp(DEFAULT_Y_DP))
        }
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
        params = lp
        container = box
        try {
            wm.addView(box, lp)
        } catch (_: Exception) {
            container = null
            params = null
        }
    }

    private fun refresh() {
        val box = container ?: return
        // Hidden overlay: nothing is shown, nothing refreshes.
        if (OverlayRefreshPolicy.chatHidden(true, service.isUserHidden())) {
            box.visibility = View.GONE
            return
        }
        val now = System.currentTimeMillis()
        val snap = ChatBus.current
        if (snap !== lastSeenSnapshot) {
            lastSeenSnapshot = snap
            try {
                val messages = snap.messages
                val seen = lastSeenKey
                if (seen == null) {
                    // First tick: history stays in the log; only NEW
                    // arrivals become cards from here on.
                    lastSeenKey = messages.lastOrNull()?.let { keyOf(it.provider.name, it.id) }
                } else {
                    val index = messages.indexOfLast { keyOf(it.provider.name, it.id) == seen }
                    val fresh = if (index < 0) {
                        // Ring evicted the marker: resync silently (no
                        // card burst for messages already log-visible).
                        messages
                    } else {
                        messages.drop(index + 1)
                    }
                    if (index >= 0) {
                        for (message in fresh) {
                            ChatCardPolicy.cardFor(
                                message.provider, message.id,
                                message.author, message.text, now
                            )?.let { cards = ChatCardPolicy.push(cards, it) }
                        }
                    }
                    messages.lastOrNull()?.let { lastSeenKey = keyOf(it.provider.name, it.id) }
                }
            } catch (_: Exception) {
            }
        }
        // Prune runs on every tick (cheap, no snapshot dependency): cards
        // must expire on their lifetime even when the chat stream goes quiet.
        try {
            cards = ChatCardPolicy.prune(cards, now)
        } catch (_: Exception) {
        }
        val show = try {
            !service.isPanelVisible()
        } catch (_: Exception) {
            true
        }
        val window = if (show) ChatCardPolicy.visible(cards) else emptyList()
        val keys = window.map { it.key }
        if (keys == renderedKeys) {
            box.visibility = if (window.isEmpty()) View.GONE else View.VISIBLE
            return
        }
        renderedKeys = keys
        try {
            box.removeAllViews()
            for (card in window) box.addView(cardView(card))
            box.visibility = if (window.isEmpty()) View.GONE else View.VISIBLE
        } catch (_: Exception) {
        }
    }

    private fun keyOf(providerName: String, id: String): String = "$providerName:$id"

    private fun cardView(card: ChatCardPolicy.Card): View {
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                // Translucent dark clay (gameplay stays visible behind).
                setColor(chatColors.cardFill)
                setStroke(dp(1), chatColors.stroke)
            }
            isClickable = true
            isFocusable = false
            setOnClickListener { service.openPanelFromCards() }
        }
        val head = TextView(service).apply {
            text = "[${card.tag}] ${card.author}"
            setTextColor(
                if (card.tag == "YT") chatColors.live else chatColors.accent
            )
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        root.addView(head)
        val body = TextView(service).apply {
            text = card.text
            setTextColor(chatColors.text)
            textSize = 12f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        root.addView(body)
        val outer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(5))
        }
        outer.addView(root)
        return outer
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val TICK_MS = 1_000L
        private const val PREFS = "mgs_preferences"
        const val KEY_X = "chat_cards_x"
        const val KEY_Y = "chat_cards_y"
        private const val CARDS_WIDTH_DP = 280
        private const val DEFAULT_X_DP = 12
        private const val DEFAULT_Y_DP = 330
    }
}
