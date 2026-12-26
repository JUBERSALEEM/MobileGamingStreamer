package com.jubersaleem.mobilegamingstreamer.studio.chat

import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSpace
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactCorner
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactSp
import com.jubersaleem.mobilegamingstreamer.sceneengine.compactLineSp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.jubersaleem.mobilegamingstreamer.ClayPigment
import com.jubersaleem.mobilegamingstreamer.ClaySectionLabel
import com.jubersaleem.mobilegamingstreamer.ClaySurface
import com.jubersaleem.mobilegamingstreamer.ClayTextField
import com.jubersaleem.mobilegamingstreamer.ClayToggleRow
import com.jubersaleem.mobilegamingstreamer.LocalMgsPalette
import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatManagerHolder
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeAuthActivity
import kotlinx.coroutines.delay

/**
 * L4b in-app live-chat status panel (mounted on the Scenes home
 * screen). One card per provider: enable switch, connection state,
 * device-code linking, client-ID field, quota/viewer notes, and the
 * freshest messages. Polls the process-wide [ChatBus] every 1.5s —
 * the same manager the floating overlay drives, so both surfaces
 * always agree.
 */
@Composable
fun ChatStatusPanel() {
    val context = LocalContext.current
    val manager = remember { ChatManagerHolder.get(context) }
    val prefs = remember { ChatManagerHolder.prefs(context) }
    var snap by remember { mutableStateOf(ChatBus.current) }
    var ytAuth by remember { mutableStateOf(manager.authState(ChatProviderId.YOUTUBE)) }
    var twAuth by remember { mutableStateOf(manager.authState(ChatProviderId.TWITCH)) }
    var ytEnabled by remember { mutableStateOf(manager.isEnabled(ChatProviderId.YOUTUBE)) }
    var twEnabled by remember { mutableStateOf(manager.isEnabled(ChatProviderId.TWITCH)) }
    var twClient by remember { mutableStateOf(prefs.clientId(ChatProviderId.TWITCH)) }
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
            } catch (_: Exception) {
            }
        }
    }
    ClaySurface(
        shape = RoundedCornerShape(32.compactCorner),
        modifier = Modifier.testTag("chat_status_panel"),
        pigment = ClayPigment.Mint
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.compactSpace),
            verticalArrangement = Arrangement.spacedBy(12.compactSpace)
        ) {
            ClaySectionLabel("Live chat")
            Text(
                text = "Link a channel to read and answer live chat from the floating controls.",
                color = LocalMgsPalette.current.muted,
                fontSize = 12.compactSp,
                lineHeight = 18.compactLineSp
            )
            ProviderCard(
                pigment = ClayPigment.forCard(1),
                id = ChatProviderId.YOUTUBE,
                snap = snap,
                auth = ytAuth,
                enabled = ytEnabled,
                // YouTube needs no pasted secret: Play services
                // binds the registered Android client by package.
                clientId = null,
                onEnabled = {
                    ytEnabled = it
                    manager.setEnabled(ChatProviderId.YOUTUBE, it)
                },
                onClientId = null,
                onLink = {
                    manager.beginLink(ChatProviderId.YOUTUBE)
                    if (!YouTubeAuthActivity.open(context)) {
                        // No sign-in UI, no pending attempt: disarm
                        // so the row falls back instead of idling on
                        // CONNECTING with nothing to wait for.
                        manager.unlink(ChatProviderId.YOUTUBE)
                    }
                },
                onUnlink = { manager.unlink(ChatProviderId.YOUTUBE) }
            )
            ProviderCard(
                pigment = ClayPigment.forCard(2),
                id = ChatProviderId.TWITCH,
                snap = snap,
                auth = twAuth,
                enabled = twEnabled,
                clientId = twClient,
                onEnabled = {
                    twEnabled = it
                    manager.setEnabled(ChatProviderId.TWITCH, it)
                },
                onClientId = {
                    twClient = it
                    prefs.setClientId(ChatProviderId.TWITCH, it)
                },
                onLink = { manager.beginLink(ChatProviderId.TWITCH) },
                onUnlink = { manager.unlink(ChatProviderId.TWITCH) }
            )
            val recent = snap.messages.takeLast(3)
            if (recent.isNotEmpty()) {
                ClaySectionLabel("Freshest messages")
                recent.forEach { message ->
                    Text(
                        text = "[${if (message.provider == ChatProviderId.YOUTUBE) "YT" else "TW"}] " +
                            "${message.author}: ${message.text}",
                        color = LocalMgsPalette.current.text,
                        fontSize = 12.compactSp,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderCard(
    pigment: ClayPigment,
    id: ChatProviderId,
    snap: ChatBus.Snapshot,
    auth: ChatDeviceAuth.State?,
    enabled: Boolean,
    clientId: String?,
    onEnabled: (Boolean) -> Unit,
    onClientId: ((String) -> Unit)?,
    onLink: () -> Unit,
    onUnlink: () -> Unit
) {
    val p = LocalMgsPalette.current
    val name = if (id == ChatProviderId.YOUTUBE) "YouTube" else "Twitch"
    val provider = snap.providers[id]
    val state = provider?.state ?: ChatConnectionState.DISCONNECTED
    val stateColor = when (state) {
        ChatConnectionState.LIVE -> p.success
        ChatConnectionState.ERROR -> p.danger
        ChatConnectionState.CONNECTING, ChatConnectionState.RECONNECTING -> p.warning
        ChatConnectionState.DISCONNECTED -> p.muted
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.compactSpace)) {
        ClayToggleRow(
            title = "$name live chat",
            description = if (enabled) {
                "${state.name}" + (provider?.reason?.let { " • $it" } ?: "")
            } else {
                "Off — chats stay disconnected and cost nothing."
            },
            checked = enabled,
            onCheckedChange = onEnabled,
            pigment = pigment
        )
        if (enabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.compactSpace)
            ) {
                Text(
                    text = "● ${state.name}",
                    color = stateColor,
                    fontSize = 12.compactSp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (auth is ChatDeviceAuth.State.Authorized) {
                    ClayButton(
                        label = "UNLINK",
                        onClick = onUnlink,
                        style = ClayButtonStyle.Raised
                    )
                } else {
                    ClayButton(
                        label = "LINK",
                        onClick = onLink,
                        style = ClayButtonStyle.Raised
                    )
                }
            }
            when (auth) {
                is ChatDeviceAuth.State.CodeIssued -> {
                    Text(
                        text = "Enter ${auth.code.userCode} at ${auth.code.verificationUri}",
                        color = p.warning,
                        fontSize = 12.compactSp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                is ChatDeviceAuth.State.Denied -> {
                    Text(
                        // YouTube has no device code (Play-services
                        // sign-in); only Twitch offers a fresh one.
                        text = if (id == ChatProviderId.YOUTUBE) {
                            "${auth.reason} Tap LINK to sign in again."
                        } else {
                            "${auth.reason} Tap LINK for a fresh code."
                        },
                        color = p.danger,
                        fontSize = 12.compactSp
                    )
                }
                is ChatDeviceAuth.State.Expired -> {
                    Text(
                        text = if (id == ChatProviderId.YOUTUBE) {
                            "${auth.reason} Tap LINK to sign in again."
                        } else {
                            "${auth.reason} Tap LINK for a fresh code."
                        },
                        color = p.danger,
                        fontSize = 12.compactSp
                    )
                }
                is ChatDeviceAuth.State.Failed -> {
                    Text(
                        text = "${auth.reason} Tap LINK to retry.",
                        color = p.danger,
                        fontSize = 12.compactSp
                    )
                }
                else -> {
                    // Idle or authorized: nothing extra to say.
                }
            }
            val note = if (id == ChatProviderId.YOUTUBE) {
                snap.notes["YOUTUBE:quota_spent"]?.let { "Quota spent today: $it / 10,000 units" }
            } else {
                snap.notes["TWITCH:viewer_count"]?.let { "Viewers: $it" }
            }
            note?.let {
                Text(text = it, color = p.muted, fontSize = 12.compactSp)
            }
            if (id == ChatProviderId.YOUTUBE &&
                (auth == null || auth is ChatDeviceAuth.State.Idle)
            ) {
                Text(
                    text = "Uses your device's Google accounts — tap LINK, pick one, grant access.",
                    color = p.muted,
                    fontSize = 12.compactSp,
                    lineHeight = 18.compactLineSp
                )
            }
            if (id == ChatProviderId.YOUTUBE && auth is ChatDeviceAuth.State.Authorized &&
                snap.notes["YOUTUBE:channel_missing"] == "1"
            ) {
                // Signed in, but no channel behind the Google
                // account: live chat can never attach, and tapping
                // LINK again would grant the same channel-less
                // account. Point at the real fix instead.
                Text(
                    text = "This Google account has no YouTube channel. Create one at " +
                        "youtube.com/create_channel, then tap LINK again.",
                    color = p.warning,
                    fontSize = 12.compactSp,
                    lineHeight = 18.compactLineSp
                )
            }
            if (clientId != null && onClientId != null) {
                ClayTextField(
                    value = clientId,
                    onValueChange = onClientId,
                    label = "$name OAuth client ID",
                    mono = true
                )
            }
        }
    }
}
