package com.jubersaleem.mobilegamingstreamer.chat

import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import com.jubersaleem.mobilegamingstreamer.StreamKeyVault
import java.util.concurrent.TimeUnit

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

/** Quota ledger persisted per UTC-day (survives process death). */
class PrefsChatQuotaStore(context: Context) : ChatQuotaStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): ChatQuotaLedger? =
        ChatQuotaLedger.decode(prefs.getString(KEY_LEDGER, null))

    override fun save(ledger: ChatQuotaLedger) {
        prefs.edit().putString(KEY_LEDGER, ledger.encode()).apply()
    }

    companion object {
        const val PREFS = "mgs_chat_prefs"
        private const val KEY_LEDGER = "youtube_quota_ledger_v1"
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
    private val request = AuthorizationRequest.builder()
        .setRequestedScopes(
            listOf(
                Scope(YouTubeChatApi.SCOPE_READ),
                Scope(YouTubeChatApi.SCOPE_SEND)
            )
        )
        .build()

    override fun authorizeSilently(): SilentAuth {
        return try {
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
                    SilentAuth.Granted(token)
                }
            }
        } catch (e: Exception) {
            SilentAuth.Failed(friendly(e))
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
    }

    private fun friendly(e: Exception): String = when (e) {
        is ApiException -> when (e.statusCode) {
            7 -> "Network error reaching Google — retrying."
            // S1 discriminator (silent path — provisioning and the
            // chat worker surface this): error 10 means the OAuth
            // registration doesn't match this build.
            10 -> "Google sign-in misconfigured for this build (error 10) — report it."
            else -> "Google Play services error (${e.statusCode})."
        }
        is java.util.concurrent.TimeoutException -> "Timed out talking to Google Play services."
        else -> "Couldn't reach Google Play services."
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

    /** Batch 2d: bind the chat session window without building the manager. */
    fun bindChatSessionIfPresent(mode: ChatSessionMode?) {
        try {
            manager?.bindSessionMode(mode)
        } catch (_: Exception) {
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
            val transport = UrlConnectionTransport()
            val created = ChatSessionManager(
                mapOf(
                    ChatProviderId.YOUTUBE to YouTubeChatProvider(
                        transport = transport,
                        tokens = PlayServicesYouTubeTokens(app),
                        quotaStore = PrefsChatQuotaStore(app)
                    ),
                    ChatProviderId.TWITCH to TwitchChatProvider(
                        transport = transport,
                        sockets = TlsTwitchSocketFactory(),
                        tokenStore = tokens,
                        clientId = { chatPrefs.clientId(ChatProviderId.TWITCH) }
                    )
                ),
                chatPrefs
            )
            manager = created
            return created
        }
    }
}
