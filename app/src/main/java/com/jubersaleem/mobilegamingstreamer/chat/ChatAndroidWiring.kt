package com.jubersaleem.mobilegamingstreamer.chat

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.jubersaleem.mobilegamingstreamer.StreamKeyVault
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Android default-network change source. It reports only identity changes of the active
 * network, so the old-network onLost callback following a handoff cannot cause a second
 * reconnect. The provider owns the listener lifetime and reconnects its chat RPC only.
 */
private class AndroidChatNetworkChangeSource(context: Context) : ChatNetworkChangeSource {
    private val connectivity = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    override fun register(listener: () -> Unit): AutoCloseable {
        val manager = connectivity ?: return AutoCloseable {}
        val lastHandle = AtomicLong(networkHandle(manager.activeNetwork))
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun activeNetworkChanged() {
                val current = networkHandle(manager.activeNetwork)
                if (lastHandle.getAndSet(current) != current) {
                    try { listener() } catch (_: Exception) { }
                }
            }
            override fun onAvailable(network: Network) = activeNetworkChanged()
            override fun onLost(network: Network) = activeNetworkChanged()
            override fun onUnavailable() = activeNetworkChanged()
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: android.net.NetworkCapabilities) =
                activeNetworkChanged()
        }
        return try {
            manager.registerDefaultNetworkCallback(callback)
            AutoCloseable {
                try { manager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            }
        } catch (_: Exception) {
            AutoCloseable { }
        }
    }

    private fun networkHandle(network: Network?): Long = try {
        network?.networkHandle ?: 0L
    } catch (_: Exception) {
        0L
    }
}

/**
 * L4b Android wiring: SharedPreferences prefs/quota, vault-backed
 * token storage, and the process-wide [ChatSessionManager] holder.
 *
 * One manager per process ([ChatManagerHolder]): the floating overlay
 * and the in-app status panel share it, so YouTube and Twitch each
 * hold exactly one connection no matter which surface is showing.
 * The overlay service owns the lifecycle (start on show, stop on
 * destroy); the activity only starts (idempotent) and displays.
 */
class PrefsChatManagerPrefs(context: Context) : ChatManagerPrefs {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun isEnabled(id: ChatProviderId): Boolean =
        prefs.getBoolean(KEY_ENABLED + id.name.lowercase(), false)

    override fun setEnabled(id: ChatProviderId, enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED + id.name.lowercase(), enabled).apply()
    }

    override fun clientId(id: ChatProviderId): String =
        prefs.getString(KEY_CLIENT + id.name.lowercase(), "") ?: ""

    override fun setClientId(id: ChatProviderId, value: String) {
        prefs.edit().putString(KEY_CLIENT + id.name.lowercase(), value.trim()).apply()
    }

    companion object {
        const val PREFS = "mgs_chat_prefs"
        private const val KEY_ENABLED = "chat_enabled_"
        private const val KEY_CLIENT = "chat_client_"
    }
}

/** Quota estimate ledger persisted per Pacific calendar day (survives process death). */
class PrefsChatQuotaStore(context: Context) : ChatQuotaStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): ChatQuotaLedger? =
        ChatQuotaLedger.decode(prefs.getString(KEY_LEDGER, null))

    override fun save(ledger: ChatQuotaLedger) {
        prefs.edit().putString(KEY_LEDGER, ledger.encode()).apply()
    }

    override fun reserve(wallMs: Long, cost: Int, dayCap: Int): ChatQuotaLedger? =
        synchronized(RESERVATION_LOCK) {
            val raw = prefs.getString(KEY_LEDGER, null)
            val decoded = ChatQuotaLedger.decode(raw)
            // A corrupt stored value must not silently grant a fresh daily allowance.
            if (raw != null && decoded == null) return@synchronized null
            val next = (decoded ?: ChatQuotaLedger()).trySpend(wallMs, cost, dayCap)
                ?: return@synchronized null
            // Synchronous persistence is part of the pre-request reservation. A failed
            // write refuses the API call rather than allowing an unrecorded attempt.
            if (!prefs.edit().putString(KEY_LEDGER, next.encode()).commit()) return@synchronized null
            next
        }

    companion object {
        const val PREFS = "mgs_chat_prefs"
        private val RESERVATION_LOCK = Any()

        /** Read by the service's daily device-estimate (coordinated ledgers). */
        const val KEY_LEDGER = "youtube_quota_ledger_v1"
    }
}

/** OAuth token bundles in the Keystore vault (never plain prefs). */
class VaultChatTokenStore(private val appContext: Context) : ChatTokenStore {
    override fun load(slot: String): String? {
        return StreamKeyVault.loadSecret(appContext, vaultSlot(slot) ?: return null)
    }

    override fun save(slot: String, raw: String) {
        StreamKeyVault.saveSecret(appContext, vaultSlot(slot) ?: return, raw)
    }

    override fun clear(slot: String) {
        StreamKeyVault.clearSecret(appContext, vaultSlot(slot) ?: return)
    }

    private fun vaultSlot(slot: String): String? = when (slot) {
        // YouTube holds no tokens (Play services mints access
        // tokens silently); only Twitch persists a bundle here.
        TwitchChatProvider.TOKEN_SLOT -> StreamKeyVault.SECRET_TWITCH_TOKENS
        else -> null
    }
}

/**
 * YouTube tokens via Play services (`AuthorizationClient`): silent
 * after the first grant, blocking with timeouts, never throws.
 * Runs on the provider's worker thread only. No client ID or
 * secret anywhere — the app's package + SHA-1 identify the
 * registered Android OAuth client to Play services.
 */
class PlayServicesYouTubeTokens(appContext: Context) : YouTubeTokenSupplier {
    private val app = appContext.applicationContext

    /** Last minted access token (memory only) — what revoke acts on. */
    private var lastAccessToken: String? = null
    private val cacheLock = Any()
    private val authorizeLock = Any()
    private var tokenRememberedAt = 0L
    private var cacheGeneration = 0L

    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(
            listOf(
                Scope(YouTubeChatApi.SCOPE_READ),
                Scope(YouTubeChatApi.SCOPE_SEND)
            )
        )
        .build()

    override fun authorizeSilently(): SilentAuth = synchronized(authorizeLock) auth@{
        val generation = synchronized(cacheLock) { cacheGeneration }
        val cached = synchronized(cacheLock) {
            val age = android.os.SystemClock.elapsedRealtime() - tokenRememberedAt
            lastAccessToken?.takeIf { age in 0 until 300_000L }
        }
        if (cached != null) return@auth SilentAuth.Granted(cached)
        try {
            breadcrumbOAuthIdentity()
            val result = Tasks.await(
                Identity.getAuthorizationClient(app).authorize(request),
                AUTHORIZE_TIMEOUT_MS, TimeUnit.MILLISECONDS
            )
            if (result.hasResolution()) {
                SilentAuth.NeedsInteraction
            } else {
                val token = result.accessToken
                if (token.isNullOrBlank()) {
                    SilentAuth.Failed("Google sign-in returned no token.")
                } else {
                    synchronized(cacheLock) {
                        if (generation != cacheGeneration) return@auth SilentAuth.NeedsInteraction
                        rememberToken(token)
                        SilentAuth.Granted(token)
                    }
                }
            }
        } catch (e: Exception) {
            SilentAuth.Failed(friendly(e))
        }
    }

    /**
     * Remember the latest token so a disconnect can revoke exactly
     * that grant (a new PlayServicesYouTubeTokens instance would
     * otherwise have nothing to revoke). Memory only.
     */
    override fun rememberToken(accessToken: String) {
        try {
            synchronized(cacheLock) {
                if (accessToken.isNotBlank()) {
                    lastAccessToken = accessToken
                    tokenRememberedAt = android.os.SystemClock.elapsedRealtime()
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun dropCached(accessToken: String) {
        try {
            if (accessToken.isBlank()) return
            // Classic GMS cache invalidation (AuthorizationClient
            // exposes no token-clear API): the next authorize()
            // re-mints. Blocking — worker thread only.
            GoogleAuthUtil.clearToken(app, accessToken)
        } catch (_: Exception) {
        }
        try {
            synchronized(cacheLock) {
                if (lastAccessToken == accessToken) lastAccessToken = null
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Real disconnect: revoke the app's token server-side (and drop
     * the local cache). Without the revoke, the grant lives on in the
     * user's Google account and the very next silent authorize()
     * hands out a fresh token — the app reconnected itself after
     * "disconnect". Uses GoogleAuthUtil's blocking contract on a
     * worker thread; any failure keeps the plain cache drop so the
     * flow never regresses to worse than before.
     */
    override fun revokeGrant() {
        revokeGrant(synchronized(cacheLock) { lastAccessToken })
    }

    override fun revokeGrant(accessToken: String?) {
        if (accessToken.isNullOrBlank()) return
        // Claim only the token captured by disconnect. Never take a new
        // account's remembered token from a delayed unlink thread.
        val token = synchronized(cacheLock) {
            val held = accessToken
            if (lastAccessToken == accessToken) {
                cacheGeneration += 1
                lastAccessToken = null
            }
            held
        }
        if (token.isNullOrBlank()) return
        try {
            Thread({
                try {
                    revokeAtGoogle(token)
                } finally {
                    // Best effort only. Never silently mint another token merely
                    // to revoke it: a rapid re-link may now belong to another account.
                    try { GoogleAuthUtil.clearToken(app, token) } catch (_: Exception) { }
                }
            }, "mgs-yt-revoke").apply { isDaemon = true; start() }
        } catch (_: Exception) {
        }
    }

    /**
     * RFC 7009 revocation (`auth/revoke?token=…`). Google accepts an
     * access or refresh token; no client secret is needed for a
     * public client. Blocking, bounded, never throws.
     */
    private fun revokeAtGoogle(token: String): Boolean {
        return try {
            val url = java.net.URL("https://oauth2.googleapis.com/revoke")
            val connection = url.openConnection() as? java.net.HttpURLConnection
                ?: return false
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.requestMethod = "POST"
                // Never forward a credential-bearing revoke POST to a redirected host.
                connection.instanceFollowRedirects = false
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type", "application/x-www-form-urlencoded"
                )
                val body = "token=" + YouTubeChatApi.urlEncode(token)
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun friendly(e: Exception): String = when (e) {
        is ApiException -> when (e.statusCode) {
            7 -> "Network error reaching Google — retrying."
            // S1 discriminator (silent path — provisioning and the
            // chat worker surface this): error 10 means the OAuth
            // registration doesn't match this build. The identity
            // line makes the console fix copy-pasteable.
            10 -> "Google sign-in misconfigured for this build (error 10): " +
                SigningIdentity.oauthClientLine(app) + " must be registered."
            else -> "Google Play services error (${e.statusCode})."
        }
        is java.util.concurrent.TimeoutException -> "Timed out talking to Google Play services."
        else -> "Couldn't reach Google Play services."
    }

    /**
     * One breadcrumb per authorize attempt with the exact package +
     * signing SHA-1 Play services matches. Cheap (one Binder read),
     * never throws, and is the phone-only record of the OAuth
     * client registration a failing sign-in has to match.
     */
    private fun breadcrumbOAuthIdentity() {
        try {
            com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture.crumb(
                app, "youtube silent " + SigningIdentity.oauthClientLine(app)
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val AUTHORIZE_TIMEOUT_MS = 30_000L
    }
}

object ChatManagerHolder {
    @Volatile
    private var manager: ChatSessionManager? = null

    @Volatile
    private var prefs: PrefsChatManagerPrefs? = null

    fun prefs(context: Context): PrefsChatManagerPrefs {
        prefs?.let { return it }
        synchronized(this) {
            prefs?.let { return it }
            val created = PrefsChatManagerPrefs(context.applicationContext)
            prefs = created
            return created
        }
    }

    /** Stop providers without building the manager (service teardown). */
    fun stopAllIfPresent() {
        try {
            manager?.stopAll()
        } catch (_: Exception) {
        }
    }

    /**
     * N3 shared YouTube token supplier for the Direct control plane.
     * The SAME Play-services grant and scopes as the chat provider
     * (one OAuth flow, one `authorize()` source of truth — this only
     * hands out the stateless minting wrapper the provider already
     * uses). Worker threads only; never throws.
     */
    @Volatile
    private var directTokens: PlayServicesYouTubeTokens? = null

    fun directTokens(context: Context): YouTubeTokenSupplier {
        directTokens?.let { return it }
        synchronized(this) {
            directTokens?.let { return it }
            val created = PlayServicesYouTubeTokens(context.applicationContext)
            directTokens = created
            return created
        }
    }

    /** Zero chat session counts without building the manager. */
    fun resetChatCountsIfPresent() {
        try {
            manager?.resetSessionMessageCounts()
        } catch (_: Exception) {
        }
    }

    /**
     * The newest session binding, kept even when no manager exists yet.
     * Previously a binding made before the manager was built was dropped, so
     * the YouTube worker could later resolve an unrelated broadcast.
     */
    private val binding = ChatBindingLatch()

    /**
     * Batch 2d: bind the chat session window. The binding is always recorded;
     * if the manager is built later, it receives the recorded binding then.
     * Record and apply run under the same lock as manager construction.
     */
    fun bindChatSessionIfPresent(mode: ChatSessionMode?) {
        synchronized(this) {
            binding.record(mode)
            try {
                manager?.bindSessionMode(mode)
            } catch (_: Exception) {
            }
        }
    }

    /** Process-wide manager (built once; providers constructed once). */
    fun get(context: Context): ChatSessionManager {
        manager?.let { return it }
        synchronized(this) {
            manager?.let { return it }
            val app = context.applicationContext
            val chatPrefs = prefs(app)
            val tokens = VaultChatTokenStore(app)
            // Keep the transports provider-scoped: cancelling a stale YouTube REST
            // fallback must never tear down an unrelated Twitch connection.
            val youtubeTransport = UrlConnectionTransport()
            val twitchTransport = UrlConnectionTransport()
            val created = ChatSessionManager(
                mapOf(
                    ChatProviderId.YOUTUBE to YouTubeChatProvider(
                        transport = youtubeTransport,
                        tokens = directTokens(app),
                        quotaStore = PrefsChatQuotaStore(app),
                        stream = GrpcYouTubeChatStream(),
                        networkChanges = AndroidChatNetworkChangeSource(app),
                        chatFreshnessMs = YouTubeChatApi.decodeFreshnessMs(
                            try {
                                app.getSharedPreferences("mgs_preferences", Context.MODE_PRIVATE)
                                    .getString("yt_chat_freshness", null)
                            } catch (_: Exception) {
                                null
                            }
                        )
                    ),
                    ChatProviderId.TWITCH to TwitchChatProvider(
                        transport = twitchTransport,
                        sockets = TlsTwitchSocketFactory(),
                        tokenStore = tokens,
                        clientId = { chatPrefs.clientId(ChatProviderId.TWITCH) }
                    )
                ),
                chatPrefs
            )
            // Replay the newest binding before publishing the manager, so a
            // binding recorded before construction is never lost.
            binding.replay { created.bindSessionMode(it) }
            manager = created
            return created
        }
    }
}
