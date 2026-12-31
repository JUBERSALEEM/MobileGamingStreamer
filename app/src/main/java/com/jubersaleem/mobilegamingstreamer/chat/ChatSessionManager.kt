package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * L4a chat session manager: owns every provider, routes all host
 * callbacks into [ChatBus], and serializes start/stop/link/send on
 * one executor. Pure JVM (no Android) — the floating service and the
 * Compose status panel both talk to this, never to providers.
 *
 * Threading: public calls enqueue on [executor] (a daemon single
 * thread in production, direct in tests) and never throw. Host
 * callbacks arrive on provider threads and post straight to the bus
 * (volatile snapshots — always whole, never torn).
 */
class ChatSessionManager(
    providers: Map<ChatProviderId, ChatProvider>,
    private val prefs: ChatManagerPrefs,
    executor: Executor? = null
) {
    private val providers: Map<ChatProviderId, ChatProvider> = providers.toMap()
    private val run: Executor = executor ?: Executors.newSingleThreadExecutor { task ->
        Thread(task, "mgs-chat-mgr").apply { isDaemon = true }
    }

    /**
     * N6 session chat counts: every provider message delivered
     * through the host increments its provider's counter (atomic —
     * callbacks arrive on provider threads). The broadcast service
     * resets them at session start, so the dashboard's "chat this
     * session" line is exact, unlike the bounded bus ring.
     */
    private val sessionCounts = java.util.concurrent.ConcurrentHashMap<ChatProviderId, java.util.concurrent.atomic.AtomicLong>()

    /** Exact per-provider message counts since the last reset. */
    fun sessionMessageCounts(): Map<ChatProviderId, Long> {
        return sessionCounts.entries.associate { it.key to it.value.get() }
    }

    /** Zero every session counter (broadcast-service session start). */
    fun resetSessionMessageCounts() {
        sessionCounts.values.forEach { it.set(0L) }
    }

    /**
     * Batch 2d: bind the RTMP session window (null = no session).
     * Forwards to [SessionAwareChatProvider]s only — Twitch never
     * sees the mode (it resolves its own channel either way).
     * Never throws; runs on the manager executor like every other
     * provider call.
     */
    fun bindSessionMode(mode: ChatSessionMode?) {
        submit {
            for ((_, provider) in providers) {
                try {
                    (provider as? SessionAwareChatProvider)?.bindSessionMode(mode)
                } catch (_: Exception) {
                }
            }
        }
    }

    private val host = object : ChatSessionHost {
        override fun wallMs(): Long = System.currentTimeMillis()

        // Monotonic per the ChatSessionHost contract (wall clock
        // would jump on timezone/NTP changes and corrupt backoff +
        // rate-limit intervals). nanoTime is JVM-safe (no Android).
        override fun elapsedMs(): Long = System.nanoTime() / 1_000_000L

        override fun postMessage(message: ChatMessage) {
            // Count only genuinely new bus deliveries: duplicate poll overlap
            // must not inflate the Compose status panel's session counter.
            if (ChatBus.postMessage(message)) {
                try {
                    sessionCounts
                        .computeIfAbsent(message.provider) { java.util.concurrent.atomic.AtomicLong() }
                        .incrementAndGet()
                } catch (_: Exception) {
                }
            }
        }

        override fun postState(
            provider: ChatProviderId,
            state: ChatConnectionState,
            reason: String?
        ) {
            ChatBus.postState(provider, state, reason)
        }

        override fun postSend(send: ChatSend) {
            ChatBus.postSend(send)
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            ChatBus.postNote(provider, key, value)
        }
    }

    // Fence callbacks from a stopped worker even if its network request outlives stop().
    private val callbackLock = Any()
    private val callbackGenerations = mutableMapOf<ChatProviderId, Long>()

    private fun invalidateCallbacks(id: ChatProviderId) = synchronized(callbackLock) {
        callbackGenerations[id] = (callbackGenerations[id] ?: 0L) + 1L
    }

    private fun hostFor(id: ChatProviderId): ChatSessionHost {
        val generation = synchronized(callbackLock) { callbackGenerations[id] ?: 0L }
        return object : ChatSessionHost {
            private fun deliver(block: () -> Unit) = synchronized(callbackLock) {
                if ((callbackGenerations[id] ?: 0L) == generation) block()
            }
            override fun wallMs() = host.wallMs()
            override fun elapsedMs() = host.elapsedMs()
            override fun postMessage(message: ChatMessage) = deliver {
                if (message.provider == id) host.postMessage(message)
            }
            override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) = deliver {
                if (provider == id) host.postState(provider, state, reason)
            }
            override fun postSend(send: ChatSend) = deliver {
                if (send.provider == id) host.postSend(send)
            }
            override fun postNote(provider: ChatProviderId, key: String, value: String) = deliver {
                if (provider == id) host.postNote(provider, key, value)
            }
        }
    }

    /** Exposed for tests (a fake provider drives callbacks through it). */
    fun testHost(): ChatSessionHost = host

    /** Start every enabled provider (idempotent per provider). */
    fun startAll() {
        submit {
            for ((id, provider) in providers) {
                if (!prefs.isEnabled(id)) continue
                provider.start(hostFor(id))
            }
        }
    }

    /** Stop every provider (started or not — safe to call blind). */
    fun stopAll() {
        submit {
            for ((id, provider) in providers) {
                invalidateCallbacks(id)
                provider.stop()
                ChatBus.postState(id, ChatConnectionState.DISCONNECTED)
            }
        }
    }

    /** Enable/disable one provider (persisted; stopping wins immediately). */
    fun setEnabled(id: ChatProviderId, enabled: Boolean) {
        submit {
            prefs.setEnabled(id, enabled)
            val provider = providers[id] ?: return@submit
            if (enabled) provider.start(hostFor(id)) else {
                invalidateCallbacks(id)
                provider.stop()
                ChatBus.postState(id, ChatConnectionState.DISCONNECTED)
            }
        }
    }

    fun isEnabled(id: ChatProviderId): Boolean {
        return try {
            prefs.isEnabled(id)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Queue one message; returns the provider-local id. Runs inline:
     * [ChatProvider.queueSend] never blocks by contract, and the id
     * must be the provider's own — its SENDING/SENT/FAILED updates
     * overwrite this QUEUED placeholder by local id.
     */
    fun send(id: ChatProviderId, text: String): String {
        val provider = providers[id]
        if (provider == null) {
            ChatBus.postSend(
                ChatSend("mgr-missing", id, "", ChatSendState.FAILED, error = "No provider.")
            )
            return "mgr-missing"
        }
        return try {
            val queued = provider.queueSend(text)
            ChatBus.postSend(
                ChatSend(
                    queued, id,
                    text.trim().take(provider.maxTextChars),
                    ChatSendState.QUEUED
                )
            )
            queued
        } catch (_: Exception) {
            ChatBus.postSend(
                ChatSend("mgr-failed", id, "", ChatSendState.FAILED, error = "Couldn't queue.")
            )
            "mgr-failed"
        }
    }

    /** Retry a failed send (provider-local id). */
    fun retry(id: ChatProviderId, localId: String) {
        submit {
            try {
                providers[id]?.retrySend(localId)
            } catch (_: Exception) {
            }
        }
    }

    /** Begin device-link for one provider (no-op unless linkable). */
    fun beginLink(id: ChatProviderId) {
        submit {
            try {
                (providers[id] as? LinkableChatProvider)?.beginLink()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Complete an interactive YouTube grant (the
     * [YouTubeAuthActivity] success path): forwards the token to the
     * provider, then revives it when enabled — a stop that raced the
     * Google UI (or a link armed while stopped) must not strand an
     * Authorized grant with no worker (that pair renders as a stuck
     * CONNECTING on every surface).
     */
    fun interactiveGrant(id: ChatProviderId, accessToken: String, expectedGeneration: Long? = null) {
        submit {
            try {
                (providers[id] as? YouTubeChatProvider)?.onInteractiveGrant(accessToken, expectedGeneration)
                reviveIfEnabled(id)
            } catch (_: Exception) {
            }
        }
    }

    /** Complete an interactive YouTube denial (revives when enabled, same as [interactiveGrant]). */
    fun interactiveDenied(id: ChatProviderId, reason: String, expectedGeneration: Long? = null) {
        submit {
            try {
                (providers[id] as? YouTubeChatProvider)?.onInteractiveDenied(reason, expectedGeneration)
                reviveIfEnabled(id)
            } catch (_: Exception) {
            }
        }
    }

    /** Complete an interactive YouTube failure (revives when enabled, same as [interactiveGrant]). */
    fun interactiveFailed(id: ChatProviderId, reason: String, expectedGeneration: Long? = null) {
        submit {
            try {
                (providers[id] as? YouTubeChatProvider)?.onInteractiveFailed(reason, expectedGeneration)
                reviveIfEnabled(id)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Start an enabled provider (idempotent: a live worker is kept,
     * a halted one resurrected, a stopped one started). Disabled
     * providers stay stopped — the recorded grant waits for enable.
     */
    private fun reviveIfEnabled(id: ChatProviderId) {
        try {
            if (!prefs.isEnabled(id)) return
            providers[id]?.start(hostFor(id))
        } catch (_: Exception) {
        }
    }

    /** Forget one provider's grant (tokens wiped, state idle). */
    fun unlink(id: ChatProviderId) {
        submit {
            try {
                invalidateCallbacks(id)
                // Unlink invalidates authorization before waiting for worker shutdown.
                (providers[id] as? LinkableChatProvider)?.unlink()
                providers[id]?.stop()
                sessionCounts.remove(id)
                ChatBus.clearProvider(id)
                ChatBus.postState(id, ChatConnectionState.DISCONNECTED)
            } catch (_: Exception) {
            }
        }
    }

    /** Current device code for the link UI (Twitch only; null unless one pends). */
    fun linkCode(id: ChatProviderId): ChatDeviceAuth.IssuedCode? {
        return try {
            ((providers[id] as? LinkableChatProvider)?.authState
                as? ChatDeviceAuth.State.CodeIssued)?.code
        } catch (_: Exception) {
            null
        }
    }

    /** Current auth state for the status panel (null unless linkable). */
    fun authState(id: ChatProviderId): ChatDeviceAuth.State? {
        return try {
            (providers[id] as? LinkableChatProvider)?.authState
        } catch (_: Exception) {
            null
        }
    }

    /** Raw provider access (the OAuth activity completes grants here). */
    fun provider(id: ChatProviderId): ChatProvider? {
        return try {
            providers[id]
        } catch (_: Exception) {
            null
        }
    }

    private fun submit(block: () -> Unit) {
        try {
            run.execute { try {
                block()
            } catch (_: Exception) {
            } }
        } catch (_: Exception) {
        }
    }
}

/** A provider with a user-linkable OAuth grant (YouTube, Twitch). */
interface LinkableChatProvider : ChatProvider {
    val authState: ChatDeviceAuth.State
    fun beginLink()
    fun unlink()
}

/**
 * Batch 2d: a provider that gates on the RTMP session window
 * (YouTube only — Twitch implements [LinkableChatProvider] alone
 * and resolves its own channel in every session shape).
 */
interface SessionAwareChatProvider : ChatProvider {
    /** Bind the live session window (null = no session info). */
    fun bindSessionMode(mode: ChatSessionMode?)
}

/** Persisted chat prefs (enablement; client IDs live here too). */
interface ChatManagerPrefs {
    fun isEnabled(id: ChatProviderId): Boolean
    fun setEnabled(id: ChatProviderId, enabled: Boolean)
    fun clientId(id: ChatProviderId): String
    fun setClientId(id: ChatProviderId, value: String)
}

/** In-memory prefs (tests + previews). */
class MapChatManagerPrefs : ChatManagerPrefs {
    private val enabled = mutableMapOf<ChatProviderId, Boolean>()
    private val clients = mutableMapOf<ChatProviderId, String>()

    override fun isEnabled(id: ChatProviderId): Boolean = enabled[id] ?: false

    override fun setEnabled(id: ChatProviderId, enabled: Boolean) {
        this.enabled[id] = enabled
    }

    override fun clientId(id: ChatProviderId): String = clients[id] ?: ""

    override fun setClientId(id: ChatProviderId, value: String) {
        clients[id] = value
    }
}
