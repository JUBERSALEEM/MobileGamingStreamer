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
        val notes: Map<String, String> = emptyMap()
    )

    @Volatile
    private var snapshot: Snapshot = Snapshot()

    val current: Snapshot
        get() = snapshot

    fun postMessage(message: ChatMessage) {
        try {
            val before = snapshot
            // Dedupe by provider-scoped id, keep arrival order, bound
            // the ring (per-provider cap × providers, same bound the
            // overlay and popup share).
            val merged = (before.messages.filterNot {
                it.provider == message.provider && it.id == message.id
            } + message).takeLast(
                ChatModelLimits.MAX_MESSAGES_PER_PROVIDER * ChatProviderId.values().size
            )
            snapshot = before.copy(messages = merged)
        } catch (_: Exception) {
        }
    }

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

    fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String? = null) {
        try {
            val before = snapshot
            val providers = before.providers.toMutableMap()
            providers[provider] = ProviderState(state, reason)
            snapshot = before.copy(providers = providers)
        } catch (_: Exception) {
        }
    }

    fun postNote(provider: ChatProviderId, key: String, value: String) {
        try {
            val before = snapshot
            val notes = before.notes.toMutableMap()
            notes[provider.name + ":" + key] = value
            snapshot = before.copy(notes = notes)
        } catch (_: Exception) {
        }
    }

    /** Tests + session reset. */
    fun reset() {
        snapshot = Snapshot()
    }
}
