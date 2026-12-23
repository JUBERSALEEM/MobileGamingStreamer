package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.ClayPalette
import com.jubersaleem.mobilegamingstreamer.MgsPalette
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatMessage
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.ChatSendState
import com.jubersaleem.mobilegamingstreamer.chat.ChatSessionManager
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeAuthActivity

/**
 * L4b native chat section inside the floating panel. Replaces the old
 * video-ID WebView: provider link rows (device-code linking), a live
 * message list fed by [ChatBus], and one send row with a YT/TW target
 * toggle. Programmatic Views in the overlay's dark style; the service
 * owns start/stop, and a 1.5s main-thread tick re-reads the bus. An
 * unchanged snapshot skips the whole tick; when only a tail-append changed
 * (ring append/drop), only the new rows are mounted instead of re-measuring
 * the whole window.
 */
class OverlayChatController(
    private val service: FloatingControlService,
    private val manager: ChatSessionManager,
    palette: MgsPalette = ClayPalette
) {
    private var chatColors = OverlayChatColors(palette)
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            // The chat panel lives inside the full panel; while it is hidden
            // the tick must not wake up or read the bus at all. Service-side
            // start/stop is the primary contract; this is the belt-and-braces.
            if (!service.isPanelVisible()) {
                // Do not leave ticking=true with no pending callback: a
                // transient panel hide would permanently kill the ticker.
                if (ticking) handler.postDelayed(this, TICK_MS)
                return
            }
            try {
                refresh()
            } catch (_: Exception) {
            }
            if (ticking) handler.postDelayed(this, TICK_MS)
        }
    }

    private var ticking = false
    private var lastSnapshot: ChatBus.Snapshot? = null
    /** Message keys currently rendered, oldest first. Drives the incremental add-path. */
    private var renderedKeys: List<String> = emptyList()
    /** Whether the "No messages yet" hint row is sitting in the box. */
    private var hintMounted = false
    private var target: ChatProviderId = ChatProviderId.YOUTUBE
    private var lastSendId: String? = null
    private var lastSendProvider: ChatProviderId = ChatProviderId.YOUTUBE

    private var ytStatus: TextView? = null
    private var twStatus: TextView? = null
    private var ytCode: TextView? = null
    private var twCode: TextView? = null
    private var ytLink: Button? = null
    private var twLink: Button? = null
    private var messageBox: LinearLayout? = null
    private var messageScroll: ScrollView? = null
    private var targetToggle: Button? = null
    private var sendInput: EditText? = null
    private var outboxLine: TextView? = null

    fun buildSection(): View {
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(sectionLabel("LIVE CHAT"))
        root.addView(providerRow(ChatProviderId.YOUTUBE))
        root.addView(providerRow(ChatProviderId.TWITCH))

        val scroll = ScrollView(service).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(chatColors.card)
                setStroke(dp(1), chatColors.stroke)
            }
            // Nested in the panel scroll: claim touches that start
            // here so the message list scrolls under the finger.
            setOnTouchListener { view, _ ->
                view.parent?.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
        val box = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        scroll.addView(box, LinearLayout.LayoutParams(-1, -2))
        messageBox = box
        messageScroll = scroll
        root.addView(scroll, LinearLayout.LayoutParams(-1, dp(220)))

        val sendRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val toggle = smallButton("YT").apply {
            setOnClickListener {
                target = if (target == ChatProviderId.YOUTUBE) {
                    ChatProviderId.TWITCH
                } else {
                    ChatProviderId.YOUTUBE
                }
                text = if (target == ChatProviderId.YOUTUBE) "YT" else "TW"
            }
        }
        targetToggle = toggle
        sendRow.addView(toggle, LinearLayout.LayoutParams(dp(56), dp(48)))
        val input = EditText(service).apply {
            hint = "Message chat…"
            setSingleLine(true)
            textSize = 11f
            setTextColor(chatColors.text)
            setHintTextColor(chatColors.muted)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(chatColors.field)
                setStroke(dp(1), chatColors.stroke)
            }
            setPadding(dp(10), 0, dp(10), 0)
        }
        sendInput = input
        sendRow.addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
        val send = smallButton("➤").apply {
            contentDescription = "Send message"
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(chatColors.accent, chatColors.button)).apply { cornerRadius = dp(18).toFloat(); setStroke(dp(1), chatColors.stroke) }
            setOnClickListener { sendTapped() }
        }
        sendRow.addView(send, LinearLayout.LayoutParams(dp(72), dp(48)))
        root.addView(sendRow)

        val outbox = TextView(service).apply {
            setTextColor(chatColors.muted)
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(2), 0, 0)
            setOnClickListener { retryTapped() }
        }
        outboxLine = outbox
        root.addView(outbox)
        refresh()
        return root
    }

    /** Preserve text entry, providers and the existing single chat ticker. */
    fun applyTheme(palette: MgsPalette) {
        chatColors = OverlayChatColors(palette)
        sendInput?.apply {
            setTextColor(chatColors.text)
            setHintTextColor(chatColors.muted)
            (background as? GradientDrawable)?.apply {
                setColor(chatColors.field)
                setStroke(dp(1), chatColors.stroke)
            }
        }
        listOf(ytCode, twCode, outboxLine).forEach { it?.setTextColor(chatColors.muted) }
        listOf(ytLink, twLink, targetToggle).forEach { button ->
            button?.setTextColor(chatColors.text)
            (button?.background as? GradientDrawable)?.apply {
                setColor(chatColors.button)
                setStroke(dp(1), chatColors.stroke)
            }
        }
        // Force a full message-list rebuild: every row was built from the
        // old palette, and the bus may not have published an identity change.
        renderedKeys = emptyList()
        hintMounted = false
        refresh(forceRebuild = true)
    }

    fun start() {
        if (ticking) return
        ticking = true
        // Baseline on the current bus snapshot: messages accumulated while
        // the panel was closed are not replayed as a burst on reopen, and
        // only genuinely new arrivals are appended incrementally.
        lastSnapshot = ChatBus.current
        handler.post(tick)
    }

    /** Stop the tick without discarding mounted rows (panel is hidden). */
    fun stop() {
        ticking = false
        handler.removeCallbacks(tick)
        lastSnapshot = null
    }

    /** Clear a previous session's panel chat before the next broadcast. */
    fun resetForNewSession() {
        messageBox?.removeAllViews()
        renderedKeys = emptyList()
        hintMounted = false
        lastSnapshot = null
    }

    private fun providerRow(id: ChatProviderId): View {
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val name = if (id == ChatProviderId.YOUTUBE) "YouTube" else "Twitch"
        val status = TextView(service).apply {
            text = "$name: off"
            setTextColor(chatColors.muted)
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        if (id == ChatProviderId.YOUTUBE) ytStatus = status else twStatus = status
        row.addView(status, LinearLayout.LayoutParams(0, dp(40), 1f))
        val link = smallButton("LINK").apply {
            setOnClickListener { linkTapped(id) }
        }
        if (id == ChatProviderId.YOUTUBE) ytLink = link else twLink = link
        row.addView(link, LinearLayout.LayoutParams(dp(96), dp(40)))
        val outer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }
        outer.addView(row)
        val code = TextView(service).apply {
            setTextColor(chatColors.warning)
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            visibility = View.GONE
        }
        if (id == ChatProviderId.YOUTUBE) ytCode = code else twCode = code
        outer.addView(code)
        return outer
    }

    private fun linkTapped(id: ChatProviderId) {
        try {
            val state = manager.authState(id)
            if (state is ChatDeviceAuth.State.Authorized) {
                manager.unlink(id)
                return
            }
            if (id == ChatProviderId.YOUTUBE) {
                // Play-services authorization: account picker +
                // consent, no code to type, nothing to paste.
                manager.setEnabled(id, true)
                manager.beginLink(id)
                if (!YouTubeAuthActivity.open(service)) {
                    // No sign-in UI, no pending attempt: disarm so
                    // the row falls back instead of idling on
                    // CONNECTING with nothing to wait for (a retry
                    // re-arms cleanly).
                    manager.unlink(id)
                    codeView(id)?.apply {
                        text = "Couldn't open Google sign-in."
                        visibility = View.VISIBLE
                    }
                }
                refresh()
                return
            }
            if (ChatManagerHolder.prefs(service).clientId(id).isBlank()) {
                codeView(id)?.apply {
                    text = "Set the ${label(id)} client ID in the app: Settings → Accounts & Integrations."
                    visibility = View.VISIBLE
                }
                return
            }
            manager.setEnabled(id, true)
            manager.beginLink(id)
            refresh()
        } catch (_: Exception) {
        }
    }

    private fun sendTapped() {
        try {
            val text = sendInput?.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return
            lastSendProvider = target
            lastSendId = manager.send(target, text)
            sendInput?.setText("")
            refresh()
        } catch (_: Exception) {
        }
    }

    private fun retryTapped() {
        try {
            val localId = lastSendId ?: return
            val entry = ChatBus.current.outbox[localId] ?: return
            if (entry.state == ChatSendState.FAILED) {
                manager.retry(lastSendProvider, localId)
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Cheapest safe tick: the bus publishes immutable snapshots, so an
     * unchanged snapshot means nothing changed — skip every rebuild.
     */
    private fun refresh(forceRebuild: Boolean = false) {
        try {
            val snap = ChatBus.current
            if (!forceRebuild && snap === lastSnapshot) return
            lastSnapshot = snap
            renderProvider(ChatProviderId.YOUTUBE, snap)
            renderProvider(ChatProviderId.TWITCH, snap)
            renderMessages(snap, forceRebuild)
            renderOutbox(snap)
        } catch (_: Exception) {
        }
    }

    private fun renderProvider(id: ChatProviderId, snap: ChatBus.Snapshot) {
        val status = if (id == ChatProviderId.YOUTUBE) ytStatus else twStatus
        val link = if (id == ChatProviderId.YOUTUBE) ytLink else twLink
        val code = codeView(id) ?: return
        val name = label(id)
        if (!manager.isEnabled(id)) {
            status?.text = "$name: off"
            status?.setTextColor(chatColors.muted)
            link?.text = "LINK"
            code.visibility = View.GONE
            return
        }
        val provider = snap.providers[id]
        val state = provider?.state ?: ChatConnectionState.DISCONNECTED
        val dot = when (state) {
            ChatConnectionState.LIVE -> "●"
            ChatConnectionState.CONNECTING, ChatConnectionState.RECONNECTING -> "◌"
            ChatConnectionState.ERROR -> "⚠"
            ChatConnectionState.DISCONNECTED -> "○"
        }
        status?.text = "$name: $dot ${state.name}" +
            (provider?.reason?.let { " • $it" } ?: "")
        status?.setTextColor(
            when (state) {
                ChatConnectionState.LIVE -> chatColors.live
                ChatConnectionState.ERROR -> chatColors.danger
                ChatConnectionState.CONNECTING, ChatConnectionState.RECONNECTING -> chatColors.warning
                ChatConnectionState.DISCONNECTED -> chatColors.muted
            }
        )
        when (val auth = manager.authState(id)) {
            is ChatDeviceAuth.State.Authorized -> {
                link?.text = "UNLINK"
                if (id == ChatProviderId.YOUTUBE &&
                    snap.notes["YOUTUBE:channel_missing"] == "1"
                ) {
                    // Signed in, but no channel behind the Google
                    // account: chat cannot attach, and UNLINK/LINK
                    // again just re-grants the same account. Say the
                    // real fix instead of a bare CONNECTED.
                    code.text = "No YouTube channel on this account — create one at " +
                        "youtube.com/create_channel, then LINK again."
                    code.visibility = View.VISIBLE
                } else {
                    code.visibility = View.GONE
                }
            }
            is ChatDeviceAuth.State.CodeIssued -> {
                link?.text = "LINK"
                code.text = "Enter ${auth.code.userCode} at ${auth.code.verificationUri}"
                code.visibility = View.VISIBLE
            }
            is ChatDeviceAuth.State.Denied,
            is ChatDeviceAuth.State.Expired,
            is ChatDeviceAuth.State.Failed -> {
                link?.text = "LINK"
                val reason = when (auth) {
                    is ChatDeviceAuth.State.Denied -> auth.reason
                    is ChatDeviceAuth.State.Expired -> auth.reason
                    is ChatDeviceAuth.State.Failed -> auth.reason
                    else -> ""
                }
                // YouTube has no device code (Play-services sign-in);
                // only Twitch can offer a fresh one.
                code.text = if (id == ChatProviderId.YOUTUBE) {
                    "$reason Tap LINK to sign in again."
                } else {
                    "$reason Tap LINK for a fresh code."
                }
                code.visibility = View.VISIBLE
            }
            else -> {
                link?.text = "LINK"
                code.visibility = View.GONE
            }
        }
    }

    private fun renderedKey(message: ChatMessage): String = "${message.provider.name}:${message.id}"

    private fun renderMessages(snap: ChatBus.Snapshot, force: Boolean = false) {
        val box = messageBox ?: return
        val recent = snap.messages.takeLast(MAX_ROWS)
        val newKeys = recent.map { renderedKey(it) }
        if (!force && renderedKeys == newKeys) {
            // Unchanged (or initial paint with no messages): keep the hint
            // row honest without re-mounting anything.
            if (recent.isEmpty() && !hintMounted) {
                box.addView(hintLine("No messages yet — link a channel to read live chat."))
                hintMounted = true
            }
            return
        }
        // Incremental: only the head rows that fell out of the window are
        // removed and the tail rows that arrived are mounted — never a
        // removeAllViews + re-measure cycle for the whole window.
        val shift = if (!force && renderedKeys.isNotEmpty()) {
            OverlayChatRows.shift(renderedKeys, newKeys)
        } else {
            null
        }
        if (shift != null) {
            // Ring moved at the head: remove the fallen head rows, then mount
            // only the rows that arrived at the tail. Empty windows never
            // reach this branch (shift() returns null for them), so no hint
            // row can survive it.
            val remaining = renderedKeys.size - shift
            repeat(shift) { box.removeViewAt(0) }
            for (i in remaining until recent.size) box.addView(messageLine(recent[i]))
            hintMounted = false
            renderedKeys = newKeys
            scrollToBottom()
            return
        }
        box.removeAllViews()
        hintMounted = false
        renderedKeys = newKeys
        if (recent.isEmpty()) {
            box.addView(hintLine("No messages yet — link a channel to read live chat."))
            hintMounted = true
            return
        }
        for (message in recent) {
            box.addView(messageLine(message))
        }
        scrollToBottom()
    }

    private fun scrollToBottom() {
        messageScroll?.post {
            try {
                messageScroll?.fullScroll(View.FOCUS_DOWN)
            } catch (_: Exception) {
            }
        }
    }

    private fun renderOutbox(snap: ChatBus.Snapshot) {
        val line = outboxLine ?: return
        val entry = lastSendId?.let { snap.outbox[it] }
        if (entry == null) {
            line.text = ""
            return
        }
        line.text = when (entry.state) {
            ChatSendState.QUEUED -> "Sending…"
            ChatSendState.SENDING -> "Sending…"
            ChatSendState.SENT -> "Sent ✓"
            ChatSendState.FAILED -> "Send failed: ${entry.error ?: "tap to retry"}"
        }
    }

    private fun messageLine(message: ChatMessage): View {
        val badge = if (message.provider == ChatProviderId.YOUTUBE) "YT" else "TW"
        val badgeColor = if (message.provider == ChatProviderId.YOUTUBE) {
            chatColors.danger
        } else {
            chatColors.accent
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
            setTextColor(chatColors.text)
            textSize = 11f
            setPadding(0, dp(2), 0, dp(2))
        }
    }

    private fun hintLine(text: String): View = TextView(service).apply {
        this.text = text
        setTextColor(chatColors.muted)
        textSize = 11f
    }

    private fun sectionLabel(text: String): View = TextView(service).apply {
        this.text = text
        setTextColor(chatColors.muted)
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(7), 0, dp(3))
    }

    private fun smallButton(label: String): Button = Button(service).apply {
        text = label
        textSize = 10f
        isAllCaps = false
        setTextColor(chatColors.text)
        backgroundTintList = null
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(chatColors.button)
            setStroke(dp(1), chatColors.stroke)
        }
        setPadding(dp(6), 0, dp(6), 0)
    }

    private fun codeView(id: ChatProviderId): TextView? =
        if (id == ChatProviderId.YOUTUBE) ytCode else twCode

    private fun label(id: ChatProviderId): String =
        if (id == ChatProviderId.YOUTUBE) "YouTube" else "Twitch"

    private fun dp(value: Int): Int =
        (value * service.resources.displayMetrics.density).toInt()

    companion object {
        private const val TICK_MS = 1_500L
        private const val MAX_ROWS = 30
    }
}
