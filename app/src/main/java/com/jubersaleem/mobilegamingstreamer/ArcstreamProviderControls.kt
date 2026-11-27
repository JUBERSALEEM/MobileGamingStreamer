package com.jubersaleem.mobilegamingstreamer

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.jubersaleem.mobilegamingstreamer.chat.*
import com.jubersaleem.mobilegamingstreamer.studio.accounts.*
import kotlinx.coroutines.delay

/** Poll only public connection/auth status. Never place tokens in Compose state. */
@Composable
fun ArcstreamProviderControls(manager: ChatSessionManager, onYouTubeSignIn: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { PrefsChatManagerPrefs(context) }
    var client by remember { mutableStateOf(prefs.clientId(ChatProviderId.TWITCH)) }
    var tick by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(manager) { while(true) { delay(1000); tick++ } }
    // tick drives fresh reads; auth tokens are deliberately not retained or printed.
    @Suppress("UNUSED_VARIABLE") val refresh = tick
    ChatProviderId.entries.forEach { id ->
        val auth = manager.authState(id)
        val linked = auth is ChatDeviceAuth.State.Authorized
        val code = manager.linkCode(id)
        val connection = ChatBus.current.providers[id]
        ArcstreamCard {
            Text(id.name, color = ArcstreamDesign.text)
            ArcstreamProviderStatus(id, manager.isEnabled(id), client.isBlank(), auth, ChatBus.current)
            Text("Chat transport: ${connection?.state?.name ?: "DISCONNECTED"}", color = ArcstreamDesign.muted)
            connection?.reason?.let { Text(it, color = ArcstreamDesign.muted) }
            Text("Chat enabled", color = ArcstreamDesign.text)
            ArcstreamSwitch(manager.isEnabled(id), true, "${id.name} chat enabled") { manager.setEnabled(id, !manager.isEnabled(id)); tick++ }
            if(id == ChatProviderId.TWITCH) {
                ArcstreamField("Twitch application client ID (not a password)", client, { client = it; prefs.setClientId(id, it) })
                Text("Use a Twitch developer application client ID to request a device authorization code. Authorize only on Twitch's website.", color = ArcstreamDesign.muted)
            }
            ArcstreamAction(if(linked) "Reconnect ${id.name}" else "Sign in ${id.name}", enabled = id != ChatProviderId.TWITCH || client.isNotBlank(), onClick = {
                error = null
                if(id == ChatProviderId.YOUTUBE) onYouTubeSignIn() else { manager.setEnabled(id, true); manager.beginLink(id) }
            })
            if(id == ChatProviderId.YOUTUBE && ChatBus.current.notes["YOUTUBE:channel_missing"] == "1") ArcstreamAction("Create YouTube channel", onClick = {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(YouTubeChatApi.CREATE_CHANNEL_URL))) }
                catch (_: Exception) { error = "Open youtube.com/create_channel in a browser, then return and retry." }
            })
            if(code != null) {
                Text("Authorization code: ${code.userCode}\nOpen: ${code.verificationUri}", color = ArcstreamDesign.text)
                ArcstreamAction("Open Twitch authorization", onClick = {
                    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUri))) }
                    catch (_: Exception) { error = "No browser available. Open the address above on another device." }
                })
            }
            ArcstreamAction("Disconnect ${id.name}", onClick = { manager.unlink(id); manager.setEnabled(id, false); tick++ })
        }
    }
    ArcstreamChatHistory(ChatBus.current)
    Text("Disconnect clears this provider's grant on this device; it does not delete the provider account. Credentials stay in encrypted storage.", color = ArcstreamDesign.muted)
    ArcstreamDisclosure("Coming soon integrations — not connectable") {
        ComingSoonCatalog.platforms.forEach { platform -> ArcstreamCard {
            Text(platform.name + " · Under evaluation", color = ArcstreamDesign.text)
            Text(platform.summary, color = ArcstreamDesign.muted)
            Text("API capabilities, not enabled app features: read chat ${platform.chatRead}, send chat ${platform.chatSend}, viewers ${platform.viewers}, stream management ${platform.streamMgmt}", color = ArcstreamDesign.muted)
            Text(platform.docs, color = ArcstreamDesign.muted)
        } }
    }
    error?.let { Text(it, color = ArcstreamDesign.text) }
}


@Composable
fun ArcstreamProviderStatus(id: ChatProviderId, enabled: Boolean, clientIdBlank: Boolean,
    auth: ChatDeviceAuth.State?, snapshot: ChatBus.Snapshot) {
    val status = accountLinkStatus(id, enabled, id == ChatProviderId.TWITCH && clientIdBlank,
        auth, snapshot.providers[id]?.state ?: ChatConnectionState.DISCONNECTED,
        snapshot.notes["YOUTUBE:channel_missing"] == "1" && id == ChatProviderId.YOUTUBE)
    Text("Account: ${status.name.replace('_', ' ')}", color = ArcstreamDesign.text)
    val reason = when(auth) {
        is ChatDeviceAuth.State.Denied -> auth.reason
        is ChatDeviceAuth.State.Expired -> auth.reason
        is ChatDeviceAuth.State.Failed -> auth.reason
        else -> null
    }
    reason?.let { Text(it + " — retry sign-in above.", color = ArcstreamDesign.text) }
    if(id == ChatProviderId.YOUTUBE) snapshot.notes["YOUTUBE:quota_spent"]?.let { Text("YouTube API quota spent today: $it / 10,000 units", color = ArcstreamDesign.muted) }
    if(id == ChatProviderId.TWITCH) snapshot.notes["TWITCH:viewer_count"]?.let { Text("Twitch viewers: $it", color = ArcstreamDesign.muted) }
}

@Composable
fun ArcstreamChatHistory(snapshot: ChatBus.Snapshot) {
    ArcstreamCard {
        Text("Latest chat messages", color = ArcstreamDesign.text)
        Text("Read and reply from the floating chat controls. This is the shared session's received history.", color = ArcstreamDesign.muted)
        if(snapshot.messages.isEmpty()) Text("No chat messages received in this session.", color = ArcstreamDesign.muted)
        snapshot.messages.takeLast(3).forEach { message -> Text("[${message.provider.name}] ${message.author}: ${message.text}", color = ArcstreamDesign.text) }
    }
}
