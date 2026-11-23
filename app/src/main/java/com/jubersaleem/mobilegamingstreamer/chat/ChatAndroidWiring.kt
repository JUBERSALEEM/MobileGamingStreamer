package com.jubersaleem.mobilegamingstreamer.chat

import android.content.Context
import com.jubersaleem.mobilegamingstreamer.StreamKeyVault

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
    override fun load(slot: String): String? =
        StreamKeyVault.loadSecret(appContext, vaultSlot(slot) ?: return null)

    override fun save(slot: String, raw: String) {
        StreamKeyVault.saveSecret(appContext, vaultSlot(slot) ?: return, raw)
    }

    override fun clear(slot: String) {
        StreamKeyVault.clearSecret(appContext, vaultSlot(slot) ?: return)
    }

    private fun vaultSlot(slot: String): String? = when (slot) {
        YouTubeChatProvider.TOKEN_SLOT -> StreamKeyVault.SECRET_YOUTUBE_TOKENS
        TwitchChatProvider.TOKEN_SLOT -> StreamKeyVault.SECRET_TWITCH_TOKENS
        else -> null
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
                        tokenStore = tokens,
                        clientId = { chatPrefs.clientId(ChatProviderId.YOUTUBE) },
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
