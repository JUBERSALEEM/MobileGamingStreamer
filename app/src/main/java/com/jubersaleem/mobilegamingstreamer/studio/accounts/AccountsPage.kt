package com.jubersaleem.mobilegamingstreamer.studio.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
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
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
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
fun AccountsPage(
    onBack: () -> Unit,
    customDestinations: List<com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination> = emptyList(),
    liveSelection: com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection = com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection(),
    customDestinationKeys: Map<String, Boolean> = emptyMap(),
    onAddCustomDestination: (String, String, String) -> Unit = { _, _, _ -> },
    onUpdateCustomDestination: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    onDeleteCustomDestination: (String) -> Unit = {},
    onToggleCustomDestination: (String, Boolean) -> Unit = { _, _ -> },
    onToggleYouTubeSelection: (Boolean) -> Unit = {},
    youTubeDualVertical: com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot =
        com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot(
            enabled = false,
            serverUrl = "",
            keySaved = false
        ),
    onToggleYouTubeDualVertical: (Boolean) -> Unit = {},
    onSaveYouTubeDualVertical: (String, String) -> String? = { _, _ -> null },
    onClearYouTubeDualKey: () -> Unit = {}
) {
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
    var showAddDestination by remember { mutableStateOf(false) }
    var editDestinationId by remember { mutableStateOf<String?>(null) }
    var destName by remember { mutableStateOf("") }
    var destServer by remember { mutableStateOf("") }
    var destKey by remember { mutableStateOf("") }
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
        CustomRtmpDestinationsSection(
            destinations = customDestinations,
            liveSelection = liveSelection,
            keyPresence = customDestinationKeys,
            onAdd = {
                editDestinationId = null
                destName = ""
                destServer = ""
                destKey = ""
                showAddDestination = true
            },
            onEdit = { destination ->
                editDestinationId = destination.id
                destName = destination.name
                destServer = destination.serverUrl
                destKey = ""
                showAddDestination = true
            },
            onDelete = onDeleteCustomDestination,
            onToggle = onToggleCustomDestination
        )

        if (showAddDestination) {
            val editing = editDestinationId?.let { id -> customDestinations.firstOrNull { it.id == id } }
            com.jubersaleem.mobilegamingstreamer.ClayDialog(
                title = if (editing != null) "Edit destination" else "Add custom RTMP destination",
                onDismiss = { showAddDestination = false },
                confirmLabel = if (editing != null) "SAVE" else "ADD",
                onConfirm = {
                    val id = editDestinationId
                    if (id == null) {
                        onAddCustomDestination(destName, destServer, destKey)
                    } else {
                        onUpdateCustomDestination(id, destName, destServer, destKey.ifBlank { null })
                    }
                    showAddDestination = false
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayTextField(
                        value = destName,
                        onValueChange = { destName = it },
                        label = "Platform name"
                    )
                    ClayTextField(
                        value = destServer,
                        onValueChange = { destServer = it },
                        label = "Server URL (rtmp:// or rtmps://)",
                        mono = true
                    )
                    ClayTextField(
                        value = destKey,
                        onValueChange = { destKey = it },
                        label = if (editing != null) "Stream key (leave blank to keep current)" else "Stream key",
                        mono = true
                    )
                    Text(
                        text = "Stream keys are stored encrypted on this device and never shown after saving.",
                        color = LocalMgsPalette.current.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
        }

        YouTubeDualVerticalSection(
            snapshot = youTubeDualVertical,
            onToggle = onToggleYouTubeDualVertical,
            onSave = onSaveYouTubeDualVertical,
            onClearKey = onClearYouTubeDualKey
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
    val context = LocalContext.current
    val conn = snap.providers[ChatProviderId.YOUTUBE]?.state
        ?: ChatConnectionState.DISCONNECTED
    val reason = snap.providers[ChatProviderId.YOUTUBE]?.reason
    val channelMissing = snap.notes["YOUTUBE:channel_missing"] == "1"
    val status = accountLinkStatus(
        id = ChatProviderId.YOUTUBE,
        enabled = enabled,
        clientIdBlank = false,
        auth = auth,
        conn = conn,
        channelMissing = channelMissing
    )
    AccountCardShell(
        cardTag = AccountsHub.TAG_YOUTUBE_CARD,
        statusTag = AccountsHub.TAG_YOUTUBE_STATUS,
        name = "YouTube",
        subtitle = "Account link for Direct streaming and live chat",
        explainer = "Connect the Google account used for YouTube. This same on-device grant is used " +
            "for YouTube Direct broadcast provisioning/control and for live chat. " +
            "Account authorization alone does not mean a broadcast is live. " +
            "Access stays on this device — no password is ever stored.",
        status = status,
        reason = if (status == AccountLinkStatus.NO_CHANNEL) {
            "sign-in worked, but this Google account has no YouTube channel yet. "
                .plus(CHANNEL_FIX_LINE)
        } else {
            reason
        },
        action = primaryAccountAction(status),
        connectLabel = when (status) {
            AccountLinkStatus.CONNECTION_ERROR -> "TRY AGAIN"
            AccountLinkStatus.NO_CHANNEL -> "RETRY AFTER CREATING"
            else -> "CONNECT YOUTUBE"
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
        if (status == AccountLinkStatus.NO_CHANNEL) {
            // The one action that actually fixes it (no API can
            // create a channel). Opens the official create page.
            ClayButton(
                label = "CREATE YOUTUBE CHANNEL",
                onClick = {
                    try {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(YouTubeChatApi.CREATE_CHANNEL_URL)
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                    }
                },
                style = ClayButtonStyle.Raised,
                modifier = Modifier.fillMaxWidth()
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

/** Actionable one-liner for the no-channel state (pure, pinned by tests). */
internal const val CHANNEL_FIX_LINE =
    "Create one at youtube.com/create_channel (free), then come back and retry."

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
        AccountLinkStatus.NO_CHANNEL -> "NO CHANNEL"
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
        AccountLinkStatus.CONFIG_REQUIRED,
        AccountLinkStatus.NO_CHANNEL -> ClayTone.Accent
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

@Composable
private fun CustomRtmpDestinationsSection(
    destinations: List<com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination>,
    liveSelection: com.jubersaleem.mobilegamingstreamer.destinations.LiveSelection,
    keyPresence: Map<String, Boolean>,
    onAdd: () -> Unit,
    onEdit: (com.jubersaleem.mobilegamingstreamer.destinations.CustomRtmpDestination) -> Unit,
    onDelete: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit
) {
    val p = LocalMgsPalette.current
    ClaySurface(shape = RoundedCornerShape(28.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    ClaySectionLabel("Custom RTMP destinations")
                    Text(
                        text = "Add multiple platforms or servers. Select which destinations go live.",
                        color = p.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                ClayButton(
                    label = "ADD",
                    onClick = onAdd,
                    style = ClayButtonStyle.Raised,
                    icon = Icons.Rounded.Add
                )
            }

            if (destinations.isEmpty()) {
                Text(
                    text = "No custom RTMP destinations yet. Add Twitch, Kick, a custom server, or another RTMP endpoint.",
                    color = p.muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }

            destinations.forEach { destination ->
                val hasKey = keyPresence[destination.id] == true
                val ready = com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy
                    .isReady(destination, hasKey)
                val selected = destination.id in liveSelection.customIds
                ClaySurface(shape = RoundedCornerShape(20.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = destination.displayName(),
                                    color = p.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Text(
                                    text = destination.serverUrl,
                                    color = p.muted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            ClayStatusPill(
                                label = if (ready) "READY" else "NEEDS SETUP",
                                tone = if (ready) ClayTone.Active else ClayTone.Warning
                            )
                        }
                        Text(
                            text = if (hasKey) "Stream key: saved securely on this device" else "Stream key: missing",
                            color = if (hasKey) p.muted else p.danger,
                            fontSize = 11.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClayButton(
                                label = if (selected) "SELECTED" else "SELECT",
                                onClick = { onToggle(destination.id, !selected) },
                                enabled = ready || selected,
                                style = if (selected) ClayButtonStyle.Filled else ClayButtonStyle.Raised,
                                modifier = Modifier.weight(1f)
                            )
                            ClayButton(
                                label = "EDIT",
                                onClick = { onEdit(destination) },
                                style = ClayButtonStyle.Raised,
                                icon = Icons.Rounded.Edit
                            )
                            ClayButton(
                                label = "DELETE",
                                onClick = { onDelete(destination.id) },
                                style = ClayButtonStyle.Raised,
                                icon = Icons.Rounded.Delete
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * YouTube Dual-stream: the 9:16 vertical feed on the same broadcast. The
 * second stream key is entered here by hand because the Data API does not
 * expose it. The key is written only to encrypted storage and never shown.
 */
@Composable
private fun YouTubeDualVerticalSection(
    snapshot: com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualVerticalSettings.Snapshot,
    onToggle: (Boolean) -> Unit,
    onSave: (String, String) -> String?,
    onClearKey: () -> Unit
) {
    val p = LocalMgsPalette.current
    var serverText by remember(snapshot.serverUrl) { mutableStateOf(snapshot.serverUrl) }
    var keyText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = snapshot.enabled && snapshot.keySaved && snapshot.serverUrl.isNotBlank()
    ClaySurface(shape = RoundedCornerShape(28.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    ClaySectionLabel("YouTube Dual-stream (vertical)")
                    Text(
                        text = "Adds a 9:16 vertical feed to the same YouTube broadcast. The horizontal " +
                            "feed keeps the primary key. The vertical feed uses YouTube's second stream key.",
                        color = p.muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                ClayStatusPill(
                    label = if (ready) "READY" else "NEEDS SETUP",
                    tone = if (ready) ClayTone.Active else ClayTone.Warning
                )
            }

            ClayButton(
                label = if (snapshot.enabled) "VERTICAL FEED: ON" else "VERTICAL FEED: OFF",
                onClick = {
                    error = null
                    onToggle(!snapshot.enabled)
                },
                style = if (snapshot.enabled) ClayButtonStyle.Filled else ClayButtonStyle.Raised,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Setup in YouTube Studio (required; the second key cannot be created by the app):",
                color = p.text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 18.sp
            )
            com.jubersaleem.mobilegamingstreamer.destinations.YouTubeDualStreamPolicy
                .STUDIO_SETUP_STEPS.forEachIndexed { index, step ->
                    Text(
                        text = "${index + 1}. $step",
                        color = p.muted,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }

            ClayTextField(
                value = serverText,
                onValueChange = { serverText = it; error = null },
                label = "Vertical RTMPS Stream URL (rtmps://)",
                mono = true
            )
            ClayTextField(
                value = keyText,
                onValueChange = { keyText = it; error = null },
                label = if (snapshot.keySaved) {
                    "Second stream key (leave blank to keep the saved key)"
                } else {
                    "Second stream key"
                },
                password = true,
                mono = true
            )
            error?.let {
                Text(text = it, color = p.danger, fontSize = 12.sp, lineHeight = 18.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClayButton(
                    label = "SAVE",
                    onClick = {
                        val result = onSave(serverText, keyText)
                        error = result
                        if (result == null) keyText = ""
                    },
                    style = ClayButtonStyle.Raised,
                    modifier = Modifier.weight(1f)
                )
                if (snapshot.keySaved) {
                    ClayButton(
                        label = "REMOVE KEY",
                        onClick = {
                            onClearKey()
                            keyText = ""
                        },
                        style = ClayButtonStyle.Raised,
                        icon = Icons.Rounded.Delete
                    )
                }
            }
            Text(
                text = "Stream keys are stored encrypted on this device and never shown after saving. " +
                    "A vertical feed cannot be added after the broadcast has started.",
                color = p.muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}
