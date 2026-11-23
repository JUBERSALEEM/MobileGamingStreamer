package com.jubersaleem.mobilegamingstreamer.studio.accounts

import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId

/**
 * Accounts & Integrations hub: route, test tags, and the pure
 * status/action model behind [AccountsPage]. Pure JVM (no Android,
 * no Compose) so the JVM harness pins every mapping.
 *
 * The page itself is a thin renderer over the process-wide
 * [com.jubersaleem.mobilegamingstreamer.chat.ChatSessionManager]:
 * it starts no second provider, mints no token, and duplicates no
 * OAuth flow — connect/disconnect delegate to the same manager
 * calls the Scenes panel and the floating overlay use.
 */
object AccountsHub {
    /** AppShell page route (Settings → this page → back to Settings). */
    const val ROUTE = "ACCOUNTS"

    const val TAG_PAGE = "accounts_page"
    const val TAG_YOUTUBE_CARD = "accounts_youtube_card"
    const val TAG_YOUTUBE_STATUS = "accounts_youtube_status"
    const val TAG_YOUTUBE_CONNECT = "accounts_youtube_connect"
    const val TAG_YOUTUBE_DISCONNECT = "accounts_youtube_disconnect"
    const val TAG_TWITCH_CARD = "accounts_twitch_card"
    const val TAG_TWITCH_STATUS = "accounts_twitch_status"
    const val TAG_TWITCH_CONNECT = "accounts_twitch_connect"
    const val TAG_TWITCH_DISCONNECT = "accounts_twitch_disconnect"
    const val TAG_TWITCH_CLIENT = "accounts_twitch_client"
    const val TAG_COMING_SOON = "accounts_coming_soon"
}

/**
 * One account's link status. CONNECTED is only ever derived from
 * an actual provider authorization ([ChatDeviceAuth.State.Authorized]
 * with a LIVE connection) — never from prefs, config presence, or
 * a past grant.
 */
enum class AccountLinkStatus {
    NOT_CONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    AUTH_REQUIRED,
    CONFIG_REQUIRED,
    CONNECTION_ERROR,
    COMING_SOON
}

/** The page's single primary button per account card. */
enum class AccountAction {
    CONNECT,
    DISCONNECT
}

/**
 * Derive the display status from the shared provider state.
 *
 * @param enabled provider enablement (prefs).
 * @param clientIdBlank Twitch client-ID field empty (YouTube ignores it).
 * @param auth provider auth state (null = unknown, treated as Idle).
 * @param conn last connection state from [ChatBus][com.jubersaleem.mobilegamingstreamer.chat.ChatBus].
 */
fun accountLinkStatus(
    id: ChatProviderId,
    enabled: Boolean,
    clientIdBlank: Boolean,
    auth: ChatDeviceAuth.State?,
    conn: ChatConnectionState
): AccountLinkStatus {
    if (!enabled) return AccountLinkStatus.NOT_CONNECTED
    // Twitch cannot even request a device code without a client
    // ID (the API call is skipped); YouTube needs none — Play
    // services binds the registered Android client by package.
    if (id == ChatProviderId.TWITCH && clientIdBlank) {
        return AccountLinkStatus.CONFIG_REQUIRED
    }
    return when (auth) {
        is ChatDeviceAuth.State.Authorized -> when (conn) {
            ChatConnectionState.LIVE -> AccountLinkStatus.CONNECTED
            ChatConnectionState.ERROR -> AccountLinkStatus.CONNECTION_ERROR
            ChatConnectionState.RECONNECTING -> AccountLinkStatus.RECONNECTING
            // CONNECTING, or a transient DISCONNECTED while the
            // worker restarts around a live grant.
            else -> AccountLinkStatus.CONNECTING
        }
        // Device code issued, awaiting the user's browser approval.
        is ChatDeviceAuth.State.CodeIssued -> AccountLinkStatus.CONNECTING
        is ChatDeviceAuth.State.Denied,
        is ChatDeviceAuth.State.Expired -> AccountLinkStatus.AUTH_REQUIRED
        is ChatDeviceAuth.State.Failed -> failedStatus(id, conn)
        // Idle (or unknown): enabled but nothing granted yet. A
        // worker already polling toward a grant reads as its own
        // motion; a parked worker means the user must connect.
        else -> when (conn) {
            ChatConnectionState.CONNECTING -> AccountLinkStatus.CONNECTING
            ChatConnectionState.RECONNECTING -> AccountLinkStatus.RECONNECTING
            else -> AccountLinkStatus.AUTH_REQUIRED
        }
    }
}

/**
 * Failed-auth mapping is provider-aware because the two providers
 * fail differently: every YouTube Failed reason is link-oriented
 * ("tap LINK", "relink", "sign-in"), while Twitch Failed reasons
 * are network-oriented ("Couldn't reach Twitch").
 */
private fun failedStatus(id: ChatProviderId, conn: ChatConnectionState): AccountLinkStatus {
    if (id == ChatProviderId.YOUTUBE) return AccountLinkStatus.AUTH_REQUIRED
    return when (conn) {
        ChatConnectionState.RECONNECTING -> AccountLinkStatus.RECONNECTING
        else -> AccountLinkStatus.CONNECTION_ERROR
    }
}

/** Primary button for a status (the page renders exactly one). */
fun primaryAccountAction(status: AccountLinkStatus): AccountAction {
    return when (status) {
        AccountLinkStatus.CONNECTED,
        AccountLinkStatus.CONNECTING,
        AccountLinkStatus.RECONNECTING -> AccountAction.DISCONNECT
        AccountLinkStatus.NOT_CONNECTED,
        AccountLinkStatus.AUTH_REQUIRED,
        AccountLinkStatus.CONFIG_REQUIRED,
        AccountLinkStatus.CONNECTION_ERROR,
        AccountLinkStatus.COMING_SOON -> AccountAction.CONNECT
    }
}

/** What tapping CONNECT must do (the page executes the plan). */
sealed interface ConnectPlan {
    /** YouTube: arm the link, then open the existing Google sign-in UI. */
    data object OpenGoogleSignIn : ConnectPlan
    /** Twitch: arm the link; the provider issues a device code. */
    data object BeginDeviceLink : ConnectPlan
    /** Twitch with no client ID: show config help, start nothing. */
    data object NeedClientId : ConnectPlan
    /** Already authorized: CONNECT is not offered (UNLINK instead). */
    data object AlreadyConnected : ConnectPlan
}

/**
 * Pure connect decision (no side effects). Never returns a link
 * plan for an authorized provider, and never a device-link plan
 * without a Twitch client ID.
 */
fun connectPlan(
    id: ChatProviderId,
    auth: ChatDeviceAuth.State?,
    clientIdBlank: Boolean
): ConnectPlan {
    if (auth is ChatDeviceAuth.State.Authorized) return ConnectPlan.AlreadyConnected
    if (id == ChatProviderId.YOUTUBE) return ConnectPlan.OpenGoogleSignIn
    if (clientIdBlank) return ConnectPlan.NeedClientId
    return ConnectPlan.BeginDeviceLink
}

/**
 * A researched future integration. Cards render from this catalog
 * alone: there is no per-platform action, token, or OAuth entry —
 * [CAN_START_OAUTH] pins that at the type level (a Boolean const
 * the page checks before rendering any button, so a Coming Soon
 * card can never start an OAuth flow by construction).
 */
data class ComingSoonPlatform(
    val name: String,
    /** Official developer documentation (display text, not a deep link). */
    val docs: String,
    /** Short, honest capability summary (never a promise). */
    val summary: String,
    val chatRead: Boolean,
    val chatSend: Boolean,
    val viewers: Boolean,
    val streamMgmt: Boolean
)

object ComingSoonCatalog {
    /** Coming Soon cards must never start OAuth. Pinned false. */
    const val CAN_START_OAUTH = false

    /**
     * Researched against the official docs (see
     * docs/INTEGRATIONS.md): Kick's public API sends chat but only
     * delivers received chat over server webhooks (no backendless
     * read); Facebook's Live Video API reads live comments but
     * needs an reviewed Facebook app plus Page tokens.
     */
    val platforms = listOf(
        ComingSoonPlatform(
            name = "Kick",
            docs = "docs.kick.com — Public API",
            summary = "Official API with chat send; received chat needs server webhooks, under evaluation.",
            chatRead = false,
            chatSend = true,
            viewers = true,
            streamMgmt = true
        ),
        ComingSoonPlatform(
            name = "Facebook Live",
            docs = "developers.facebook.com — Live Video API",
            summary = "Live comments API exists; needs a reviewed Facebook app, under evaluation.",
            chatRead = true,
            chatSend = true,
            viewers = true,
            streamMgmt = true
        )
    )
}
