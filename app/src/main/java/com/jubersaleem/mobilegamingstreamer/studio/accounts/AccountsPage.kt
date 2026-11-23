package com.jubersaleem.mobilegamingstreamer.studio.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jubersaleem.mobilegamingstreamer.ClayButton
import com.jubersaleem.mobilegamingstreamer.ClayButtonStyle
import com.jubersaleem.mobilegamingstreamer.ClayPageHeader
import com.jubersaleem.mobilegamingstreamer.ClaySectionLabel
import com.jubersaleem.mobilegamingstreamer.ClayStatusPill
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.ClayTone
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeAuthActivity
import kotlinx.coroutines.delay

/**
 * Accounts & Integrations hub (Settings → Accounts & Integrations).
 * The user-facing account manager for the chat integrations: one
 * card per live platform (YouTube, Twitch) plus a non-functional
 * Coming Soon section for researched future platforms.
 *
 * State comes from the process-wide [ChatManagerHolder] manager and
 * [ChatBus] snapshots — the exact shared instances the Scenes live-chat
 * panel and the floating overlay drive — so all three surfaces always
 * agree. Connect/disconnect reuse the existing manager calls and the
 * existing [YouTubeAuthActivity] grant UI: no duplicate OAuth flow, no
 * duplicate token store, no second provider instance. Nothing
 * token-shaped is ever rendered (see the hub structure test).
 */
@Composable
fun AccountsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val manager = remember { ChatManagerHolder.get(context) }
    val prefs = remember { ChatManagerHolder.prefs(context) }
    var snap by remember { mutableStateOf(ChatBus.current) }
    var ytAuth by remember { mutableStateOf(manager.authState(ChatProviderId.YOUTUBE)) }
    var twAuth by remember { mutableStateOf(manager.authState(ChatProviderId.TWITCH)) }
    var ytEnabled by remember { mutableStateOf(manager.isEnabled(ChatProviderId.YOUTUBE)) }
    var twEnabled by remember { mutableStateOf(manager.isEnabled(ChatProviderId.TWITCH)) }
    var twClient by remember { mutableStateOf(prefs.clientId(ChatProviderId.TWITCH)) }
    var ytError by remember { mutableStateOf<String?>(null) }
    var twHelp by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            manager.startAll()
        } catch (_: Exception) {
        }
        while (true) {
            delay(1_500L)
            try {
                snap = ChatBus.current
                ytAuth = manager.authState(ChatProviderId.YOUTUBE)
                twAuth = manager.authState(ChatProviderId.TWITCH)
                ytEnabled = manager.isEnabled(ChatProviderId.YOUTUBE)
                twEnabled = manager.isEnabled(ChatProviderId.TWITCH)
            } catch (_: Exception) {
            }
        }
    }
    Column(
        modifier = Modifier.testTag(AccountsHub.TAG_PAGE),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ClayButton(
            label = "BACK TO SETTINGS",
            onClick = onBack,
            style = ClayButtonStyle.Raised,
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            modifier = Modifier.fillMaxWidth()
        )
        ClayPageHeader(
            eyebrow = "Settings",
            title = "Accounts & Integrations",
            subtitle = "Link streaming accounts to read and answer live chat."
        )
        YouTubeAccountCard(
            snap = snap,
            auth = ytAuth,
            enabled = ytEnabled,
            error = ytError,
            onConnect = {
                ytError = null
                try {
                    manager.setEnabled(ChatProviderId.YOUTUBE, true)
                    ytEnabled = true
                    manager.beginLink(ChatProviderId.YOUTUBE)
                    if (!YouTubeAuthActivity.open(context)) {
                        // No sign-in UI, no pending attempt: disarm
                        // so the card falls back to AUTH REQUIRED
                        // instead of CONNECTING with nothing to wait
                        // for (a retry re-arms cleanly).
                        manager.unlink(ChatProviderId.YOUTUBE)
                        ytError = "Couldn't open Google sign-in — try again."
                    }
                } catch (_: Exception) {
                    ytError = "Couldn't start Google sign-in — try again."
                }
            },
            onDisconnect = {
                ytError = null
                try {
                    manager.unlink(ChatProviderId.YOUTUBE)
                    manager.setEnabled(ChatProviderId.YOUTUBE, false)
                    ytEnabled = false
                } catch (_: Exception) {
                }
            }
        )
        TwitchAccountCard(
            snap = snap,
            auth = twAuth,
            enabled = twEnabled,
            clientId = twClient,
            showHelp = twHelp,
            onClientId = {
                twClient = it
                try {
                    prefs.setClientId(ChatProviderId.TWITCH, it)
                } catch (_: Exception) {
                }
            },
            onConnect = {
                if (twClient.isBlank()) {
                    twHelp = true
                    return@TwitchAccountCard
                }
                twHelp = false
                try {
                    manager.setEnabled(ChatProviderId.TWITCH, true)
                    twEnabled = true
                    manager.beginLink(ChatProviderId.TWITCH)
                } catch (_: Exception) {
                }
            },
            onDisconnect = {
                try {
                    manager.unlink(ChatProviderId.TWITCH)
                    manager.setEnabled(ChatProviderId.TWITCH, false)
                    twEnabled = false
                } catch (_: Exception) {
                }
            }
        )
        ComingSoonSection()
        Text(
            text = "Authorization lives with each provider. Disconnect clears it on this device " +
                "and stops the chat connection everywhere: here, the Scenes panel, and the " +
                "floating controls. Tokens and secrets are never shown.",
            color = LocalMgsPalette.current.muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun YouTubeAccountCard(
    snap: ChatBus.Snapshot,
    auth: ChatDeviceAuth.State?,
    enabled: Boolean,
    error: String?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val conn = snap.providers[ChatProviderId.YOUTUBE]?.state
        ?: ChatConnectionState.DISCONNECTED
    val reason = snap.providers[ChatProviderId.YOUTUBE]?.reason
    val status = accountLinkStatus(
        id = ChatProviderId.YOUTUBE,
        enabled = enabled,
        clientIdBlank = false,
        auth = auth,
        conn = conn
    )
    AccountCardShell(
        cardTag = AccountsHub.TAG_YOUTUBE_CARD,
        statusTag = AccountsHub.TAG_YOUTUBE_STATUS,
        name = "YouTube",
        subtitle = "Live chat only — broadcasts use Manual RTMP",
        explainer = "Connect with your device's Google accounts to read and answer YouTube " +
            "live chat from the floating controls. This link is chat-only: broadcasting " +
            "to YouTube from this app is not supported yet. Access stays on this device — " +
            "no password is ever stored.",
        status = status,
        reason = reason,
        action = primaryAccountAction(status),
        connectLabel = if (status == AccountLinkStatus.CONNECTION_ERROR) {
            "TRY AGAIN"
        } else {
            "CONNECT YOUTUBE"
        },
        connectTag = AccountsHub.TAG_YOUTUBE_CONNECT,
        disconnectTag = AccountsHub.TAG_YOUTUBE_DISCONNECT,
        onConnect = onConnect,
        onDisconnect = onDisconnect
    ) {
        AuthDetailLine(auth = auth, codeHint = null)
        error?.let {
            Text(
                text = it,
                color = LocalMgsPalette.current.danger,
                fontSize = 12.sp
            )
        }
        snap.notes["YOUTUBE:quota_spent"]?.let {
            Text(
                text = "YouTube API quota spent today: $it / 10,000 units",
                color = LocalMgsPalette.current.muted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun TwitchAccountCard(
    snap: ChatBus.Snapshot,
    auth: ChatDeviceAuth.State?,
    enabled: Boolean,
    clientId: String,
    showHelp: Boolean,
    onClientId: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val conn = snap.providers[ChatProviderId.TWITCH]?.state
        ?: ChatConnectionState.DISCONNECTED
    val reason = snap.providers[ChatProviderId.TWITCH]?.reason
    val status = accountLinkStatus(
        id = ChatProviderId.TWITCH,
        enabled = enabled,
        clientIdBlank = clientId.isBlank(),
        auth = auth,
        conn = conn
    )
    AccountCardShell(
        cardTag = AccountsHub.TAG_TWITCH_CARD,
        statusTag = AccountsHub.TAG_TWITCH_STATUS,
        name = "Twitch",
        subtitle = "Live chat + viewer count",
        explainer = "Uses the Twitch device-code flow: connect, then approve the code in your " +
            "browser. Tokens stay encrypted on this device.",
        status = status,
        reason = reason,
        action = primaryAccountAction(status),
        connectLabel = if (status == AccountLinkStatus.CONNECTION_ERROR) {
            "TRY AGAIN"
        } else {
            "CONNECT TWITCH"
        },
        connectTag = AccountsHub.TAG_TWITCH_CONNECT,
        disconnectTag = AccountsHub.TAG_TWITCH_DISCONNECT,
        onConnect = onConnect,
        onDisconnect = onDisconnect
    ) {
        AuthDetailLine(
            auth = auth,
            codeHint = "Approve it in your browser — this screen updates itself."
        )
        ClayTextField(
            value = clientId,
            onValueChange = onClientId,
            label = "Twitch OAuth client ID",
            mono = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(AccountsHub.TAG_TWITCH_CLIENT)
        )
        if (showHelp || status == AccountLinkStatus.CONFIG_REQUIRED) {
            Text(
                text = "Create an app at dev.twitch.tv/console → Applications → Register Your " +
                    "Application, then paste its Client ID here. Client IDs are public; never " +
                    "paste a client secret — this app uses the device-code flow and needs none.",
                color = LocalMgsPalette.current.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        snap.notes["TWITCH:viewer_count"]?.let {
            Text(
                text = "Viewers: $it",
                color = LocalMgsPalette.current.muted,
                fontSize = 12.sp
            )
        }
    }
}

/** Shared card chrome: title, status pill, reason, one primary button, extras. */
@Composable
private fun AccountCardShell(
    cardTag: String,
    statusTag: String,
    name: String,
    subtitle: String,
    explainer: String,
    status: AccountLinkStatus,
    reason: String?,
    action: AccountAction,
    connectLabel: String,
    connectTag: String,
    disconnectTag: String,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    extras: @Composable () -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.testTag(cardTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ClaySectionLabel(name)
                    Text(
                        text = subtitle,
                        color = p.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black
                    )
                }
                ClayStatusPill(
                    label = statusLabel(status),
                    tone = statusTone(status),
                    modifier = Modifier.testTag(statusTag)
                )
            }
            Text(
                text = explainer,
                color = p.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            if (status != AccountLinkStatus.CONNECTED && reason != null) {
                Text(
                    text = reason,
                    color = p.muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
            extras()
            if (action == AccountAction.DISCONNECT) {
                ClayButton(
                    label = "DISCONNECT",
                    onClick = onDisconnect,
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(disconnectTag)
                )
            } else {
                ClayButton(
                    label = connectLabel,
                    onClick = onConnect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(connectTag)
                )
            }
        }
    }
}

/** Auth-state detail line (device code, denial/expiry/failure reason). */
@Composable
private fun AuthDetailLine(auth: ChatDeviceAuth.State?, codeHint: String?) {
    val p = LocalMgsPalette.current
    when (auth) {
        is ChatDeviceAuth.State.CodeIssued -> {
            Text(
                text = "Enter ${auth.code.userCode} at ${auth.code.verificationUri}",
                color = p.warning,
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace
            )
            codeHint?.let {
                Text(text = it, color = p.muted, fontSize = 12.sp)
            }
        }
        is ChatDeviceAuth.State.Denied -> {
            Text(text = auth.reason, color = p.danger, fontSize = 12.sp)
        }
        is ChatDeviceAuth.State.Expired -> {
            Text(text = auth.reason, color = p.danger, fontSize = 12.sp)
        }
        is ChatDeviceAuth.State.Failed -> {
            Text(text = auth.reason, color = p.danger, fontSize = 12.sp)
        }
        else -> {
            // Idle or authorized: the status pill says it all.
        }
    }
}

/**
 * Pill text for a link status. Public so the Stream page's
 * destination card renders the identical status wording.
 */
fun statusLabel(status: AccountLinkStatus): String {
    return when (status) {
        AccountLinkStatus.NOT_CONNECTED -> "NOT CONNECTED"
        AccountLinkStatus.CONNECTING -> "CONNECTING"
        AccountLinkStatus.CONNECTED -> "CONNECTED"
        AccountLinkStatus.RECONNECTING -> "RECONNECTING"
        AccountLinkStatus.AUTH_REQUIRED -> "AUTH REQUIRED"
        AccountLinkStatus.CONFIG_REQUIRED -> "SETUP NEEDED"
        AccountLinkStatus.CONNECTION_ERROR -> "CONNECTION ERROR"
        AccountLinkStatus.COMING_SOON -> "COMING SOON"
    }
}

/**
 * Pill tone for a link status. Public so the Stream page's
 * destination card renders the identical status tone.
 */
fun statusTone(status: AccountLinkStatus): ClayTone {
    return when (status) {
        AccountLinkStatus.CONNECTED -> ClayTone.Active
        AccountLinkStatus.CONNECTING,
        AccountLinkStatus.RECONNECTING -> ClayTone.Warning
        AccountLinkStatus.AUTH_REQUIRED,
        AccountLinkStatus.CONFIG_REQUIRED -> ClayTone.Accent
        AccountLinkStatus.CONNECTION_ERROR -> ClayTone.Alert
        AccountLinkStatus.NOT_CONNECTED,
        AccountLinkStatus.COMING_SOON -> ClayTone.Idle
    }
}

/**
 * Researched future integrations. Rendered from [ComingSoonCatalog]
 * with no buttons and no click handlers anywhere in this section:
 * the [ComingSoonCatalog.CAN_START_OAUTH] pin plus the hub structure
 * test keep these cards from ever starting an OAuth flow.
 */
@Composable
private fun ComingSoonSection() {
    val p = LocalMgsPalette.current
    Column(
        modifier = Modifier.testTag(AccountsHub.TAG_COMING_SOON),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ClaySectionLabel("Coming soon")
        Text(
            text = "Under evaluation — listed only where the official developer API genuinely " +
                "supports the feature. Nothing here connects yet.",
            color = p.muted,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
        for (platform in ComingSoonCatalog.platforms) {
            ClaySurface(shape = RoundedCornerShape(24.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = platform.name,
                            color = p.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.weight(1f)
                        )
                        ClayStatusPill(label = "COMING SOON", tone = ClayTone.Idle)
                    }
                    Text(
                        text = platform.summary,
                        color = p.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    Text(
                        text = capabilityLine(platform),
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 17.sp
                    )
                    Text(
                        text = platform.docs,
                        color = p.muted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

private fun capabilityLine(platform: ComingSoonPlatform): String {
    fun mark(ok: Boolean) = if (ok) "yes" else "no"
    return "Reads chat: ${mark(platform.chatRead)} • Sends chat: ${mark(platform.chatSend)} • " +
        "Viewers: ${mark(platform.viewers)} • Stream tools: ${mark(platform.streamMgmt)}"
}
