package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.ClayPalette
import com.jubersaleem.mobilegamingstreamer.MgsPalette
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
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
        // Force the next tick to repaint existing card views with the new roles.
        renderedKeys = emptyList()
    }
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            try {
                refresh()
            } catch (e: Exception) {
                // Surface structural/host failures in Logcat instead of
                // silently hiding a broken card hierarchy.
                Log.e("MGS-ChatCards", "card refresh failed", e)
            }
            // Stop the whole loop while the overlay is hidden by the user — a
            // waking tick is only useful while something is actually visible.
            // Clear ticking too, so a later start() can re-arm the ticker.
            if (ticking) {
                if (!service.isUserHidden()) handler.postDelayed(this, TICK_MS)
                else stop()
            }
        }
    }

    private var ticking = false
    private var container: LinearLayout? = null
    /** Card view host bound to [container] once the window is attached. */
    private var viewHost: CardViewHost<View>? = null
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
        // Only arrivals after this start become cards; messages accumulated
        // while hidden stay in the panel log, never burst onto the screen.
        val snap = ChatBus.current
        lastSeenSnapshot = snap
        lastSeenKey = snap.messages.lastOrNull()?.let { keyOf(it.provider.name, it.id) }
        handler.post(tick)
    }

    /** Hiding the overlay must hide its cards too: no tick runs to clear them. */
    fun stop() {
        ticking = false
        handler.removeCallbacks(tick)
        container?.visibility = View.GONE
        renderedKeys = emptyList()
    }

    /** Clear a previous broadcast session's cards and arrival cursor. */
    fun resetForNewSession() {
        cards = emptyList()
        lastSeenKey = null
        lastSeenSnapshot = null
        renderedKeys = emptyList()
        container?.removeAllViews()
        container?.visibility = View.GONE
    }

    /** Re-clamp the card window after rotation or a display-size change. */
    fun fitToDisplay() {
        val box = container ?: return
        val lp = params ?: return
        val bounds = android.graphics.Rect()
        try { wm.defaultDisplay.getRectSize(bounds) } catch (_: Exception) { }
        if (bounds.width() <= 0 || bounds.height() <= 0) return
        val width = if (box.width > 0) box.width else dp(CARDS_WIDTH_DP)
        val height = if (box.height > 0) box.height else dp(MAX_CARD_HEIGHT_DP)
        val clamped = OverlayPosition(lp.x, lp.y).clamp(bounds.width(), bounds.height(), width, height)
        if (clamped.left == lp.x && clamped.top == lp.y) return
        lp.x = clamped.left
        lp.y = clamped.top
        try { wm.updateViewLayout(box, lp) } catch (_: Exception) { }
        try {
            service.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_X, lp.x).putInt(KEY_Y, lp.y).apply()
        } catch (_: Exception) {
        }
    }

    fun destroy() {
        stop()
        try {
            container?.let { wm.removeView(it) }
        } catch (_: Exception) {
        }
        container = null
        viewHost = null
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
        val bounds = android.graphics.Rect()
        try { wm.defaultDisplay.getRectSize(bounds) } catch (_: Exception) { }
        val restored = OverlayPosition.restore(
            savedLeft = prefs.getInt(KEY_X, -1).takeIf { it >= 0 },
            savedTop = prefs.getInt(KEY_Y, -1).takeIf { it >= 0 },
            screenWidth = bounds.width(),
            screenHeight = bounds.height(),
            width = dp(CARDS_WIDTH_DP),
            height = dp(MAX_CARD_HEIGHT_DP)
        )
        val lp = WindowManager.LayoutParams(
            dp(CARDS_WIDTH_DP), WindowManager.LayoutParams.WRAP_CONTENT,
            type, flags, android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = restored.left
            y = restored.top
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
                        // Anchor from the real on-screen location so rotation
                        // or system repositioning cannot make the drag jump.
                        val live = IntArray(2)
                        box.getLocationOnScreen(live)
                        initialX = live[0]
                        initialY = live[1]
                        lp.x = initialX
                        lp.y = initialY
                        dragged = false
                        return false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        if (abs(dx) > dp(6) || abs(dy) > dp(6)) dragged = true
                        if (!dragged) return false
                        val display = android.graphics.Rect()
                        wm.defaultDisplay.getRectSize(display)
                        val moved = OverlayPosition(initialX, initialY).clampDraggedTo(
                            dx = dx.toInt(),
                            dy = dy.toInt(),
                            screenWidth = display.width(),
                            screenHeight = display.height(),
                            width = if (box.width > 0) box.width else dp(CARDS_WIDTH_DP),
                            height = if (box.height > 0) box.height else dp(MAX_CARD_HEIGHT_DP)
                        )
                        lp.x = moved.left
                        lp.y = moved.top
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
        viewHost = object : CardViewHost<View> {
            override val childCount: Int get() = box.childCount
            override fun childAt(index: Int): View = box.getChildAt(index)
            override fun tagOf(view: View): String? = view.tag as? String
            override fun indexOf(view: View): Int = box.indexOfChild(view)
            override fun removeViewAt(index: Int) { box.removeViewAt(index) }
            override fun addView(view: View, index: Int) {
                // Android ViewGroup.addView(child, index) throws when child
                // already has a parent; the reconciler detaches first.
                if (view.parent != null) {
                    throw IllegalStateException("card view already has a parent; detach before addView")
                }
                box.addView(view, index)
            }
            override fun createView(card: ChatCardPolicy.Card): View = cardView(card)
            override fun bind(view: View, card: ChatCardPolicy.Card) = paintCard(view, card)
        }
        try {
            wm.addView(box, lp)
        } catch (_: Exception) {
            container = null
            viewHost = null
            params = null
        }
    }

    private fun refresh() {
        val box = container ?: return
        // Hidden/detached/stopped overlay: nothing is shown, nothing refreshes.
        if (!OverlayRefreshPolicy.cardsVisible(ticking, true, service.isUserHidden())) {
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
        val host = viewHost ?: return
        // Structural errors propagate to the tick's logged catch; never mark
        // keys as rendered unless the hierarchy actually matches the window.
        OverlayChatCardsReconciler.reconcile(host, window)
        renderedKeys = keys
        box.visibility = if (window.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun keyOf(providerName: String, id: String): String = "$providerName:$id"

    private fun cardView(card: ChatCardPolicy.Card): View {
        val head = TextView(service).apply {
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val body = TextView(service).apply {
            textSize = 12f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
        }
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            isClickable = true
            isFocusable = false
            setOnClickListener { service.openPanelFromCards() }
            addView(head)
            addView(body)
        }
        val outer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(5))
            tag = card.key
            addView(root)
        }
        paintCard(outer, card)
        return outer
    }

    /** Update a reused card view's text and theme roles in place. */
    private fun paintCard(outer: View, card: ChatCardPolicy.Card) {
        outer.tag = card.key
        val root = outer as? LinearLayout ?: return
        val cardRoot = root.getChildAt(0) as? LinearLayout ?: return
        val background = (cardRoot.background as? GradientDrawable) ?: GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
        }.also { cardRoot.background = it }
        // Translucent dark clay (gameplay stays visible behind).
        background.setColor(chatColors.cardFill)
        background.setStroke(dp(1), chatColors.stroke)
        (cardRoot.getChildAt(0) as? TextView)?.apply {
            text = "[${card.tag}] ${card.author}"
            setTextColor(if (card.tag == "YT") chatColors.live else chatColors.accent)
        }
        (cardRoot.getChildAt(1) as? TextView)?.apply {
            text = card.text
            setTextColor(chatColors.text)
        }
    }

    private fun dp(value: Int): Int = (value * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val TICK_MS = 1_000L
        private const val PREFS = "mgs_preferences"
        const val KEY_X = "chat_cards_x"
        const val KEY_Y = "chat_cards_y"
        private const val CARDS_WIDTH_DP = 280
        /** Bounding height used when a card window has not been measured yet. */
        private const val MAX_CARD_HEIGHT_DP = 180
    }
}
