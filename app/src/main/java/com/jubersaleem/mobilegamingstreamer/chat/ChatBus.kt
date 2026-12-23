package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 in-memory chat bus: the process-wide holder for chat state,
 * mirroring [WidgetMetricsBus] discipline — immutable snapshots
 * published through volatile references, so a UI read racing a
 * provider write always sees a whole snapshot.
 *
 * - Messages: per-provider ring (dedupe by provider-scoped id,
 *   oldest drops past [ChatModelLimits.MAX_MESSAGES_PER_PROVIDER]).
 * - Outbox: by local id (send states for the popup).
 * - Connection: one state + reason per provider.
 * - Notes: provider key/value side-channel (quota spend, poll health).
 *
 * Same-process only (the service and UI share a process — no
 * android:process in the manifest); the service tickles the UI with
 * a lightweight broadcast, and the UI re-reads the bus. Never throws.
 */
object ChatBus {
    data class ProviderState(
        val state: ChatConnectionState = ChatConnectionState.DISCONNECTED,
        val reason: String? = null
    )

    data class Snapshot(
        val messages: List<ChatMessage> = emptyList(),
        val outbox: Map<String, ChatSend> = emptyMap(),
        val providers: Map<ChatProviderId, ProviderState> = emptyMap(),
        val notes: Map<String, String> = emptyMap(),
        /**
         * Messages genuinely received this session, per provider.
         *
         * Separate from [messages] on purpose: that list is a RING
         * capped at [ChatModelLimits.MAX_MESSAGES_PER_PROVIDER], so its
         * size stops growing after the cap and is not a count of
         * anything. The floating dashboard's MESSAGES figure reads
         * this instead, so it keeps climbing for the whole session and
         * never silently freezes at 100.
         *
         * Only provider-delivered messages increment it: locally
         * synthesised/optimistic entries never pass through
         * [postMessage]'s provider path as a new id.
         */
        val receivedCounts: Map<ChatProviderId, Long> = emptyMap()
    ) {
        /** Total received across providers (0 when chat never delivered). */
        fun totalReceived(): Long = receivedCounts.values.sum()
    }

    @Volatile
    private var snapshot: Snapshot = Snapshot()

    val current: Snapshot
        get() = snapshot

    /**
     * Publish one provider message. Returns true only when it is new.
     *
     * Dedupe by provider-scoped id, keep arrival order, bound the ring
     * (per-provider cap × providers, same bound the overlay and popup
     * share). The common path is one append plus at most one head drop,
     * not two full-list copies per arrival. A duplicate re-post leaves
     * the snapshot reference untouched, so every UI fast path based on
     * `ChatBus.current` identity stays valid.
     */
    @Synchronized
    fun postMessage(message: ChatMessage): Boolean {
        return try {
            val before = snapshot
            val duplicateIndex = before.messages.indexOfFirst {
                it.provider == message.provider && it.id == message.id
            }
            if (duplicateIndex >= 0) {
                if (before.messages[duplicateIndex] == message) return false
                // Content changed for the same provider-scoped id: keep the
                // original "remove old, append updated" order contract.
                val replaced = before.messages.toMutableList()
                replaced.removeAt(duplicateIndex)
                replaced.add(message)
                snapshot = before.copy(messages = replaced)
                return false
            }
            val cap = ChatModelLimits.MAX_MESSAGES_PER_PROVIDER * ChatProviderId.values().size
            val merged = if (before.messages.size >= cap) {
                before.messages.drop(before.messages.size - cap + 1) + message
            } else {
                before.messages + message
            }
            // Count ONCE per distinct provider id: a re-post of the same
            // message (poll overlap) must not inflate the counter, and
            // the ring dropping an old entry must not deflate it.
            val counts = before.receivedCounts + (
                message.provider to ((before.receivedCounts[message.provider] ?: 0L) + 1L)
                )
            snapshot = before.copy(messages = merged, receivedCounts = counts)
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun postSend(send: ChatSend) {
        try {
            val before = snapshot
            val outbox = before.outbox.toMutableMap()
            // Terminal states linger for the popup; cap the map.
            outbox[send.localId] = send
            val trimmed = if (outbox.size > 50) {
                outbox.entries.sortedBy { it.key }.takeLast(50).associate { it.key to it.value }
            } else {
                outbox
            }
            snapshot = before.copy(outbox = trimmed)
        } catch (_: Exception) {
        }
    }

    /**
     * Publish connection state. Repeated identical states (the YouTube
     * worker emits LIVE on every receive page) must not allocate a new
     * snapshot: that would defeat the identity fast path in every UI
     * consumer and force needless message-list work.
     */
    @Synchronized
    fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String? = null) {
        try {
            val before = snapshot
            val next = ProviderState(state, reason)
            if (before.providers[provider] == next) return
            val providers = before.providers.toMutableMap()
            providers[provider] = next
            snapshot = before.copy(providers = providers)
        } catch (_: Exception) {
        }
    }

    /** Publish a side-channel note only when its value actually changed. */
    @Synchronized
    fun postNote(provider: ChatProviderId, key: String, value: String) {
        try {
            val before = snapshot
            val noteKey = provider.name + ":" + key
            if (before.notes[noteKey] == value) return
            val notes = before.notes.toMutableMap()
            notes[noteKey] = value
            snapshot = before.copy(notes = notes)
        } catch (_: Exception) {
        }
    }

    /** Remove only a disconnected provider's cached personal data. */
    @Synchronized
    fun clearProvider(provider: ChatProviderId) {
        val before = snapshot
        snapshot = before.copy(
            messages = before.messages.filterNot { it.provider == provider },
            outbox = before.outbox.filterValues { it.provider != provider },
            providers = before.providers - provider,
            notes = before.notes.filterKeys { !it.startsWith(provider.name + ":") },
            receivedCounts = before.receivedCounts - provider
        )
    }

    /** Tests + session reset. */
    @Synchronized
    fun reset() {
        snapshot = Snapshot()
    }

    /**
     * Zero the per-provider received counts at a new broadcast session.
     * The message ring is kept, so the chat list still shows history.
     * Without this the dashboard's MESSAGES figure carried the previous
     * stream's total into the next one in the same process.
     */
    @Synchronized
    fun resetSessionCounts() {
        try {
            snapshot = snapshot.copy(receivedCounts = emptyMap())
        } catch (_: Exception) {
        }
    }

    /**
     * End of a broadcast session: drop the message ring and received counts
     * so no previous stream's chat survives into a new session, while keeping
     * provider connection states, notes, and the outbox intact.
     */
    @Synchronized
    fun clearMessages() {
        try {
            snapshot = snapshot.copy(messages = emptyList(), receivedCounts = emptyMap())
        } catch (_: Exception) {
        }
    }
}
